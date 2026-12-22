package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockSlice;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Agility, first ability: Free Climb hangs you from your own older blocks. */
class FreeClimbTest {
  private static final Id LEVITATION = Id.minecraft("levitation");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private FakePlacements placements;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "agility", SkillAgility.class);
    placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    AdaptPorts.install(BlockStorePort.class, new Store());
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  /** A stone beside the player at x 1, placed {@code ageMillis} ago by {@code owner}. */
  private BlockRef wall(int y, long ageMillis, UUID owner) {
    BlockRef block = rig.block(1, y, 0, "stone");
    placements.setLedger(block, new WorldDataPort.BlockLedger(
        new OwnedPlacements.Mark(owner, System.currentTimeMillis() - ageMillis, block.type(), (short) 0), null, null));
    return block;
  }

  private void airborne() {
    rig.bench.player.setOnGround(false);
    rig.bench.player.setVelocity(new Vec3(0D, -0.4D, 0D));
  }

  private void sneak(boolean down) {
    rig.bench.adapt.post(new PlayerToggleSneakEvent(rig.bench.player, down));
  }

  private boolean hanging() {
    return rig.bench.player.modifiers(Attributes.GRAVITY).stream().anyMatch(mod -> mod.key().toString().contains("free_climb"))
        || rig.bench.player.hasEffect(LEVITATION);
  }

  private void land() {
    rig.bench.player.setOnGround(true);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, rig.bench.player.location(), rig.bench.player.location()));
    rig.bench.player.setOnGround(false);
  }

  @Test
  void aLatchOnABlockPlacedTenSecondsAgoHoldsThePlayer() {
    rig.learn(AbilitySlot.FIRST, 1, FreeClimb.class);
    wall(SignatureBench.Y, 11_000L, rig.bench.player.uuid());
    airborne();

    sneak(true);

    assertThat(hanging()).isTrue();
    assertThat(rig.bench.player.velocity().y()).isZero();
  }

  @Test
  void aLatchOnABlockPlacedTwoSecondsAgoIsRefused() {
    rig.learn(AbilitySlot.FIRST, 3, FreeClimb.class);
    wall(SignatureBench.Y, 2_000L, rig.bench.player.uuid());
    airborne();

    sneak(true);

    assertThat(hanging()).isFalse();
  }

  @Test
  void anotherPlayersBlockIsNoHold() {
    rig.learn(AbilitySlot.FIRST, 3, FreeClimb.class);
    wall(SignatureBench.Y, 60_000L, UUID.randomUUID());
    airborne();

    sneak(true);

    assertThat(hanging()).isFalse();
  }

  @Test
  void theHangBudgetEndsTheClimbAndRefillsOnLanding() {
    rig.learn(AbilitySlot.FIRST, 1, FreeClimb.class);
    wall(SignatureBench.Y, 11_000L, rig.bench.player.uuid());
    airborne();
    sneak(true);
    rig.bench.advance(61);
    assertThat(hanging()).isFalse();
    sneak(true);
    rig.bench.advance(61);
    sneak(true);
    assertThat(hanging()).isTrue();
    rig.bench.advance(41);
    assertThat(hanging()).isFalse();

    sneak(true);
    assertThat(hanging()).isFalse();

    land();
    sneak(true);
    assertThat(hanging()).isTrue();
  }

  @Test
  void aHigherLevelHangsLongerPerLatch() {
    rig.learn(AbilitySlot.FIRST, 3, FreeClimb.class);
    wall(SignatureBench.Y, 11_000L, rig.bench.player.uuid());
    airborne();
    sneak(true);

    rig.bench.advance(100);

    assertThat(hanging()).isTrue();
  }

  @Test
  void theFirstReleasePerAirtimeRefillsSkyrunnerAndTheSecondDoesNot() {
    rig.learn(AbilitySlot.FIRST, 1, FreeClimb.class);
    Skyrunner skyrunner = rig.bench.upgrade("agility", Skyrunner.class, 3);
    int full = skyrunner.getMidAirCharges(3);
    wall(SignatureBench.Y, 11_000L, rig.bench.player.uuid());
    airborne();
    skyrunner.setCharges(rig.bench.player, 0, full);

    sneak(true);
    sneak(false);

    assertThat(skyrunner.charges.get(rig.bench.player.uuid())).isEqualTo(full);
    assertThat(rig.bench.player.velocity().y()).isGreaterThan(0.7D);

    skyrunner.setCharges(rig.bench.player, 0, full);
    rig.bench.player.setVelocity(Vec3.ZERO);
    sneak(true);
    sneak(false);

    assertThat(skyrunner.charges.get(rig.bench.player.uuid())).isZero();
  }

  @Test
  void aChainOfLatchesHoldsSixteenSecondsWithoutFalling() {
    rig.learn(AbilitySlot.FIRST, 3, FreeClimb.class);
    wall(SignatureBench.Y, 11_000L, rig.bench.player.uuid());
    airborne();
    sneak(true);
    rig.bench.advance(160);
    sneak(true);
    rig.bench.advance(159);

    assertThat(hanging()).isTrue();
    assertThat(rig.bench.player.fallDistance()).isZero();
  }

  @Test
  void theHoldIsRemovedOnReleaseDeathAndLogout() {
    rig.learn(AbilitySlot.FIRST, 3, FreeClimb.class);
    wall(SignatureBench.Y, 11_000L, rig.bench.player.uuid());
    airborne();
    sneak(true);
    sneak(false);
    assertThat(hanging()).isFalse();

    sneak(true);
    assertThat(hanging()).isTrue();
    rig.bench.adapt.post(new PlayerDeathEvent(rig.bench.player, null, null, null, DamageCause.CUSTOM, new ArrayList<>(), 0,
        false, false, 0, 0, 0));
    assertThat(hanging()).isFalse();

    sneak(true);
    assertThat(hanging()).isTrue();
    rig.bench.adapt.post(new PlayerQuitEvent(rig.bench.player));
    assertThat(hanging()).isFalse();
  }

  /** Block records kept in memory, as a world's block store keeps them. */
  private static final class Store implements BlockStorePort {
    private final Map<String, Object> values = new ConcurrentHashMap<>();

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      return (T) values.get(key(world, x, y, z, slice));
    }

    @Override
    public <T> void set(WorldRef world, int x, int y, int z, BlockSlice<T> slice, T value) {
      values.put(key(world, x, y, z, slice), value);
    }

    @Override
    public <T> void remove(WorldRef world, int x, int y, int z, BlockSlice<T> slice) {
      values.remove(key(world, x, y, z, slice));
    }

    @Override
    public <T> void iterateChunk(WorldRef world, int chunkX, int chunkZ, BlockSlice<T> slice, Visitor<T> visitor) {
    }

    @Override
    public boolean savePlate(WorldRef world, int x, int z) {
      return true;
    }

    private static String key(WorldRef world, int x, int y, int z, BlockSlice<?> slice) {
      return world.uid() + "/" + x + "/" + y + "/" + z + "/" + slice.id();
    }
  }
}
