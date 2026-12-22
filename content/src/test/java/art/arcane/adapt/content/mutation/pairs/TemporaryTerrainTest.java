package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.player.PlayerBucketFillEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TemporaryTerrainTest {
  static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<EventSubscription> subscriptions = new ArrayList<>();
  private final List<TemporaryTerrain> terrains = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    bench.ability("architect", "chronos", AbilitySlot.FIRST, 1);
    TemporaryTerrain.register(registrar(subscriptions));
  }

  @AfterEach
  void stop() {
    for (TemporaryTerrain terrain : terrains) {
      terrain.stop();
    }
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    bench.close();
  }

  @Test
  void aPlacedBlockGoesBackToItsExactStateWhenTheLeaseExpires() {
    TemporaryTerrain terrain = terrain("place");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    bench.world.set(cell.pos(), FakeBlockState.of("short_grass"));

    TemporaryTerrain.Lease lease = terrain.place(bench.player,
        List.of(new TemporaryTerrain.BlockChange(cell, FakeBlockState.of("stone"))), 20,
        TemporaryTerrain.Rules.standard());

    assertThat(lease).isNotNull();
    assertThat(cell.type()).isEqualTo(STONE);
    assertThat(TemporaryBlocks.isHeld(cell)).isTrue();
    assertThat(terrain.owns(cell)).isTrue();
    assertThat(terrain.live(bench.player)).isEqualTo(1);
    bench.advance(21);
    assertThat(cell.type()).isEqualTo(Id.minecraft("short_grass"));
    assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
    assertThat(lease.live()).isFalse();
    assertThat(terrain.live(bench.player)).isZero();
  }

  @Test
  void extendKeepsTheLeaseAndReleaseRestoresAtOnce() {
    TemporaryTerrain terrain = terrain("extend");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    TemporaryTerrain.Lease lease = terrain.place(bench.player,
        List.of(new TemporaryTerrain.BlockChange(cell, FakeBlockState.of("stone"))), 10,
        TemporaryTerrain.Rules.standard());

    lease.extend(20);
    bench.advance(15);
    assertThat(cell.type()).isEqualTo(STONE);
    lease.release();
    assertThat(cell.isAir()).isTrue();
    assertThat(lease.cells()).isEmpty();
  }

  @Test
  void aDugStairComesBackWithItsFacing() {
    TemporaryTerrain terrain = terrain("dig");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    bench.world.set(cell.pos(), new FakeBlockState(Id.minecraft("oak_stairs"), Map.of("facing", "east", "half", "top")));

    assertThat(terrain.dig(bench.player, List.of(cell), 10, TemporaryTerrain.Rules.standard())).isNotNull();
    assertThat(cell.isAir()).isTrue();
    bench.advance(11);

    assertThat(cell.type()).isEqualTo(Id.minecraft("oak_stairs"));
    assertThat(cell.state().property("facing")).isEqualTo("east");
    assertThat(cell.state().property("half")).isEqualTo("top");
  }

  @Test
  void allOrNothingRefusesTheWholeLeaseOnOneProtectedCell() {
    TemporaryTerrain terrain = terrain("protected");
    BlockRef open = bench.world.blockAt(4, Y, 0);
    BlockRef claimed = bench.world.blockAt(5, Y, 0);
    Protector claim = refusing(ProtectionCheck.BLOCK_PLACE, claimed);
    AdaptApi.protection().register(claim);
    try {
      TemporaryTerrain.Rules strict = new TemporaryTerrain.Rules(true, true, 1, true, true, null);
      assertThat(terrain.place(bench.player, List.of(new TemporaryTerrain.BlockChange(open, FakeBlockState.of("stone")),
          new TemporaryTerrain.BlockChange(claimed, FakeBlockState.of("stone"))), 20, strict)).isNull();
      assertThat(open.isAir()).isTrue();

      TemporaryTerrain.Lease partial = terrain.place(bench.player,
          List.of(new TemporaryTerrain.BlockChange(open, FakeBlockState.of("stone")),
              new TemporaryTerrain.BlockChange(claimed, FakeBlockState.of("stone"))), 20,
          TemporaryTerrain.Rules.standard());
      assertThat(partial).isNotNull();
      assertThat(partial.cells()).containsExactly(open);
      assertThat(claimed.isAir()).isTrue();
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void aPlayerPlacedBlockIsNeverDug() {
    FakePlacements placements = new FakePlacements();
    AdaptPorts.install(WorldDataPort.class, placements);
    TemporaryTerrain terrain = terrain("placed");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    bench.world.set(cell.pos(), FakeBlockState.of("cobblestone"));
    placements.setPlacement(cell, new WorldDataPort.Placement((int) (System.currentTimeMillis() / 1000L), 0, 0));

    assertThat(terrain.dig(bench.player, List.of(cell), 10, TemporaryTerrain.Rules.standard())).isNull();
    assertThat(cell.type()).isEqualTo(Id.minecraft("cobblestone"));
  }

  @Test
  void aCellLeftByACrashIsRestoredWhenItsChunkLoads() {
    TemporaryTerrain before = terrain("crash");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    bench.world.set(cell.pos(), new FakeBlockState(Id.minecraft("oak_stairs"), Map.of("facing", "north")));
    before.dig(bench.player, List.of(cell), 1000, TemporaryTerrain.Rules.standard());
    assertThat(cell.isAir()).isTrue();

    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    subscriptions.clear();
    bench.restart();
    TemporaryTerrain.register(registrar(subscriptions));
    TemporaryTerrain after = terrain("crash");
    after.start();
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(cell.type()).isEqualTo(Id.minecraft("oak_stairs"));
    assertThat(cell.state().property("facing")).isEqualTo("north");
    assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
  }

  @Test
  void stopRestoresEveryLoadedLeaseNow() {
    TemporaryTerrain terrain = terrain("stop");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    terrain.place(bench.player, List.of(new TemporaryTerrain.BlockChange(cell, FakeBlockState.of("stone"))), 1000,
        TemporaryTerrain.Rules.standard());

    terrain.stop();

    assertThat(cell.isAir()).isTrue();
    assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
  }

  @Test
  void anUnloadRestoresBeforeTheChunkSaves() {
    TemporaryTerrain terrain = terrain("unload");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    terrain.place(bench.player, List.of(new TemporaryTerrain.BlockChange(cell, FakeBlockState.of("stone"))), 1000,
        TemporaryTerrain.Rules.standard());

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.UNLOAD, false));

    assertThat(cell.isAir()).isTrue();
    assertThat(terrain.owns(cell)).isFalse();
  }

  @Test
  void aMobInARefilledCellIsLiftedOut() {
    TemporaryTerrain terrain = terrain("lift");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    bench.world.set(cell.pos(), FakeBlockState.of("dirt"));
    terrain.dig(bench.player, List.of(cell), 10, TemporaryTerrain.Rules.standard());
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);

    bench.advance(11);

    assertThat(cell.type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(zombie.location().y()).isGreaterThanOrEqualTo(Y + 1D);
  }

  @Test
  void aWaterLeaseSkipsCellsBesideLavaAndNeverFlows() {
    TemporaryTerrain terrain = terrain("water");
    BlockRef beside = bench.world.blockAt(4, Y, 0);
    BlockRef clear = bench.world.blockAt(8, Y, 0);
    bench.world.set(new BlockPos(5, Y, 0), FakeBlockState.of("lava"));

    TemporaryTerrain.Lease lease = terrain.fluid(bench.player, List.of(beside, clear), Id.minecraft("water"), 20,
        TemporaryTerrain.Rules.standard());

    assertThat(lease).isNotNull();
    assertThat(lease.cells()).containsExactly(clear);
    assertThat(beside.isAir()).isTrue();
    BlockFromToEvent flow = bench.adapt.post(new BlockFromToEvent(clear, clear.relative(BlockFace.EAST), BlockFace.EAST));
    assertThat(flow.isCancelled()).isTrue();
    bench.advance(21);
    assertThat(clear.isAir()).isTrue();
  }

  @Test
  void aLeasedSourceCannotBeBucketedAndLeasedLavaLightsNothing() {
    TemporaryTerrain terrain = terrain("bucket");
    BlockRef water = bench.world.blockAt(4, Y, 0);
    BlockRef lava = bench.world.blockAt(8, Y, 0);
    terrain.fluid(bench.player, List.of(water), Id.minecraft("water"), 100, TemporaryTerrain.Rules.standard());
    terrain.fluid(bench.player, List.of(lava), Id.minecraft("lava"), 100, TemporaryTerrain.Rules.standard());

    PlayerBucketFillEvent bucket = bench.adapt.post(new PlayerBucketFillEvent(bench.player, water, Id.minecraft("water")));
    BlockIgniteEvent fire = bench.adapt.post(new BlockIgniteEvent(bench.world.blockAt(9, Y + 1, 0),
        BlockIgniteEvent.Cause.LAVA, null, null));
    BlockIgniteEvent far = bench.adapt.post(new BlockIgniteEvent(bench.world.blockAt(20, Y, 0),
        BlockIgniteEvent.Cause.LAVA, null, null));

    assertThat(bucket.isCancelled()).isTrue();
    assertThat(fire.isCancelled()).isTrue();
    assertThat(far.isCancelled()).isFalse();
  }

  @Test
  void breakingAPlacedCellDropsNothingAndIsReported() {
    TemporaryTerrain terrain = terrain("broken");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    List<BlockRef> heard = new ArrayList<>();
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 1, true, true, heard::add);
    TemporaryTerrain.Lease lease = terrain.place(bench.player,
        List.of(new TemporaryTerrain.BlockChange(cell, FakeBlockState.of("stone"))), 100, rules);

    BlockBreakEvent mined = bench.breakBlock(cell);

    assertThat(mined.dropItems()).isFalse();
    assertThat(heard).containsExactly(cell);
    assertThat(lease.cells()).isEmpty();
    assertThat(terrain.owns(cell)).isFalse();
  }

  @Test
  void quittingReleasesThePlayersLeases() {
    TemporaryTerrain terrain = terrain("quit");
    BlockRef cell = bench.world.blockAt(4, Y, 0);
    terrain.place(bench.player, List.of(new TemporaryTerrain.BlockChange(cell, FakeBlockState.of("stone"))), 1000,
        TemporaryTerrain.Rules.standard());

    terrain.releaseAll(bench.player.uuid());

    assertThat(cell.isAir()).isTrue();
  }

  private TemporaryTerrain terrain(String key) {
    TemporaryTerrain terrain = new TemporaryTerrain(owner(bench), "terrain-test-" + key);
    terrains.add(terrain);
    return terrain;
  }

  static PairAbility<?> owner(SignatureBench bench) {
    return (PairAbility<?>) bench.kit.adaptation("architect", "chronos", AbilitySlot.FIRST).getSignature();
  }

  /** Subscribes what a helper's {@code register} hands to {@code listener}, so the test can drop it after. */
  static ContentRegistrar registrar(List<EventSubscription> subscriptions) {
    return (ContentRegistrar) Proxy.newProxyInstance(TemporaryTerrainTest.class.getClassLoader(),
        new Class<?>[] {ContentRegistrar.class}, (Object proxy, Method method, Object[] args) -> {
          if (method.getName().equals("listener")) {
            subscriptions.add(AdaptApi.events().subscribe(args[0]));
            return null;
          }
          throw new UnsupportedOperationException(method.getName());
        });
  }

  /** A claim refusing {@code check} at one block only. */
  static Protector refusing(ProtectionCheck refused, BlockRef at) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != refused || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
