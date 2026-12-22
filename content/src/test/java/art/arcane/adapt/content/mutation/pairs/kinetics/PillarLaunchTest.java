package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Architect, second ability: Pillar Launch raises a pillar of carried blocks and launches off it. */
class PillarLaunchTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "architect", SkillArchitect.class);
    for (int x = -4; x <= 14; x++) {
      for (int z = -4; z <= 4; z++) {
        k.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
    k.holdMace();
    k.bench.player.setOnGround(true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aRightClickRaisesAPillarBehindTheRiseAndLaunchesTheWielder() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);

    click(null);
    rise(8);

    assertThat(k.bench.player.velocity().y()).isGreaterThan(0.5D);
    assertThat(pillar(0, 0)).isEqualTo(4);
    assertThat(carried()).isEqualTo(60);
    assertThat(FallGuard.launched(k.bench.player)).isTrue();
  }

  @Test
  void thePillarCrumblesAfterFourSecondsAndEveryBlockComesBack() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    click(null);
    rise(8);

    k.bench.advance(90);

    assertThat(pillar(0, 0)).isZero();
    assertThat(k.bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void aHigherLevelRaisesATallerPillarAndLaunchesHigher() {
    k.learn(AbilitySlot.SECOND, 3, PillarLaunch.class);
    carry(64);

    click(null);
    double launch = k.bench.player.velocity().y();
    rise(12);

    assertThat(pillar(0, 0)).isEqualTo(8);
    assertThat(launch).isGreaterThan(1.0D);
    assertThat(carried()).isEqualTo(56);
  }

  @Test
  void aChestClickOpensTheChestAndNeverLaunches() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    k.bench.world.set(1, Y, 0, "chest");

    click(k.bench.world.blockAt(1, Y, 0));
    rise(8);

    assertThat(k.bench.player.velocity().y()).isZero();
    assertThat(pillar(0, 0)).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void aRefusedClickKeepsTheCharge() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    k.bench.world.set(1, Y, 0, "chest");
    click(k.bench.world.blockAt(1, Y, 0));

    launchAt(0.5D);
    assertThat(pillar(0, 0)).as("first").isEqualTo(4);
    launchAt(3.5D);
    assertThat(pillar(3, 0)).as("second").isEqualTo(4);
  }

  @Test
  void thePillarStopsAtGrassAndLeavesItStanding() {
    k.learn(AbilitySlot.SECOND, 3, PillarLaunch.class);
    carry(64);
    k.bench.world.set(0, Y + 5, 0, "short_grass");

    click(null);
    rise(12);

    assertThat(pillar(0, 0)).isEqualTo(5);
    assertThat(k.bench.world.blockAt(0, Y + 5, 0).type()).isEqualTo(Id.minecraft("short_grass"));
  }

  @Test
  void waterAndLavaEndThePillarWithoutChangingThem() {
    k.learn(AbilitySlot.SECOND, 3, PillarLaunch.class);
    carry(64);
    k.bench.world.set(0, Y + 4, 0, "water");

    click(null);
    rise(12);

    assertThat(pillar(0, 0)).isEqualTo(4);
    assertThat(k.bench.world.blockAt(0, Y + 4, 0).type()).isEqualTo(Id.minecraft("water"));
  }

  @Test
  void aLowCeilingRefusesTheLaunchAndKeepsTheCharge() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    k.bench.world.set(0, Y + 2, 0, "stone");

    click(null);
    rise(8);

    assertThat(k.bench.player.velocity().y()).isZero();
    assertThat(carried()).isEqualTo(64);
    assertThat(FallGuard.launched(k.bench.player)).isFalse();
  }

  @Test
  void aLaunchThatNeverSwingsLandsWithoutFallDamageAndTheNextFallHurts() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    click(null);
    rise(8);

    move(false);
    move(true);
    EntityDamageEvent landing = fall();
    k.bench.advance(2);
    EntityDamageEvent later = fall();

    assertThat(landing.isCancelled()).isTrue();
    assertThat(later.isCancelled()).isFalse();
    assertThat(FallGuard.launched(k.bench.player)).isFalse();
  }

  @Test
  void aProtectedClaimRefusesThePillarAndKeepsTheBlocksAndTheCharge() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    Protector claim = new NoBuilding();
    AdaptApi.protection().register(claim);
    try {
      click(null);
      rise(8);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(pillar(0, 0)).isZero();
    assertThat(carried()).isEqualTo(64);
    assertThat(FallGuard.launched(k.bench.player)).isFalse();
  }

  @Test
  void chargesRunOutAndRegenerateOverTime() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);

    launchAt(0.5D);
    launchAt(3.5D);
    launchAt(6.5D);
    assertThat(pillar(6, 0)).isZero();

    k.bench.advance(170);
    launchAt(9.5D);

    assertThat(pillar(9, 0)).isEqualTo(4);
  }

  @Test
  void aPlayerBreakingABlockGetsNoDropAndTheOwnerIsOneBlockDown() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    click(null);
    rise(8);

    k.bench.breakBlock(k.bench.world.blockAt(0, Y + 1, 0));
    k.bench.advance(90);

    assertThat(k.bench.count(STONE)).isEqualTo(63);
  }

  @Test
  void aWielderWhoNeverRisesSpendsNothing() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);

    click(null);
    k.bench.advance(30);

    assertThat(pillar(0, 0)).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void quittingDropsThePillarAndJoiningPaysTheBlocksBackOnce() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    click(null);
    rise(8);

    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));
    k.bench.advance(2);
    k.bench.adapt.post(new PlayerJoinEvent(k.bench.player));
    k.bench.adapt.post(new PlayerJoinEvent(k.bench.player));
    k.bench.advance(2);

    assertThat(pillar(0, 0)).isZero();
    assertThat(k.bench.count(STONE)).isEqualTo(64);
  }

  @Test
  void withoutAMaceNothingHappens() {
    k.learn(AbilitySlot.SECOND, 1, PillarLaunch.class);
    carry(64);
    k.bench.player.holding(FakeItem.tool("iron_spear", 250));

    click(null);
    rise(8);

    assertThat(pillar(0, 0)).isZero();
    assertThat(k.bench.player.velocity().y()).isZero();
  }

  private void launchAt(double x) {
    k.bench.player.teleport(new Loc(k.bench.world, x, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    k.bench.player.setOnGround(true);
    click(null);
    rise(8);
  }

  private void carry(int count) {
    k.bench.player.inventory().addItem(new FakeItem(STONE, count));
  }

  private int carried() {
    int total = 0;
    for (var stack : k.bench.player.inventory().contents()) {
      total += stack != null && !stack.isEmpty() && stack.type().equals(STONE) ? stack.amount() : 0;
    }
    return total;
  }

  private void click(BlockRef block) {
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player,
        block == null ? InteractAction.RIGHT_CLICK_AIR : InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), block, BlockFace.UP, Vec3.ZERO, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** Lifts the wielder one block a tick, as the launch does, so the column builds up behind the feet. */
  private void rise(int ticks) {
    Loc base = k.bench.player.location();
    for (int tick = 1; tick <= ticks; tick++) {
      if (k.bench.player.velocity().y() > 0D) {
        k.bench.player.moveTo(new Loc(k.bench.world, base.x(), base.y() + tick, base.z(), 0F, 0F));
      }
      k.bench.advance(1);
    }
  }

  private int pillar(int x, int z) {
    int count = 0;
    for (int y = Y; y <= Y + 14; y++) {
      count += k.bench.world.blockAt(x, y, z).type().equals(STONE) ? 1 : 0;
    }
    return count;
  }

  private void move(boolean onGround) {
    k.bench.player.setOnGround(onGround);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, onGround ? -1D : 1D, 0D)));
  }

  private EntityDamageEvent fall() {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, null));
  }

  /** Refuses every block placement, as a claim the player does not own. */
  private static final class NoBuilding implements Protector {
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
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
