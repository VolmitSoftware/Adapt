package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Axes, second ability: Stake Ring pens the pack where a thrown axe lands. */
class StakeRingTest {
  private static final int Y = SignatureBench.Y;
  private static final int CZ = 12;
  private static final Id LOG = Id.minecraft("oak_log");
  private static final Id SNOWBALL = Id.minecraft("snowball");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "axes", SkillAxes.class);
    rig.bench.player.holding(FakeItem.tool("iron_axe", 250));
    rig.bench.player.inventory().setItem(10, new FakeItem(LOG, 64));
    for (int x = -10; x <= 10; x++) {
      for (int z = -2; z <= CZ + 10; z++) {
        rig.block(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private StakeRing learn(int level) {
    StakeRing ring = rig.learn(AbilitySlot.SECOND, level, StakeRing.class);
    rig.bench.upgrade("axes", Worldsplitter.class, 1);
    return ring;
  }

  /** A thrown axe that lands on the ground at {@code x, z}. */
  private void land(double x, double z) {
    Loc at = new Loc(rig.bench.world, x, Y, z);
    ProjectileRef ball = (ProjectileRef) rig.bench.world.spawn(SNOWBALL, at, (EntityRef entity) -> {
      ProjectileRef thrown = (ProjectileRef) entity;
      thrown.setItem(FakeItem.tool("iron_axe", 250));
      thrown.setShooter(rig.bench.player);
      thrown.setVelocity(new Vec3(0D, -0.2D, 0.5D));
    });
    rig.bench.adapt.post(new ProjectileHitEvent(ball, null, rig.bench.world.blockAt((int) Math.floor(x), Y - 1, (int) Math.floor(z)), null));
  }

  private boolean stake(int x, int z) {
    return rig.bench.world.blockAt(x, Y, z).type().equals(LOG) && rig.bench.world.blockAt(x, Y + 1, z).type().equals(LOG);
  }

  private void blow(FakeLiving mob) {
    rig.bench.adapt.post(new EntityDamageByEntityEvent(mob, rig.bench.player, rig.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
  }

  /** Puts {@code mob} against the stake at x 3, as knockback leaves it. */
  private void knockToStake(FakeLiving mob) {
    mob.teleport(new Loc(rig.bench.world, 2.75D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
  }

  private double flat(FakeLiving mob) {
    double dx = mob.location().x() - 0.5D;
    double dz = mob.location().z() - (CZ + 0.5D);
    return Math.sqrt((dx * dx) + (dz * dz));
  }

  @Test
  void aThrownAxeLandingRaisesALogRingAtTheLevelRadius() {
    learn(1);

    land(0.5D, CZ + 0.5D);

    assertThat(stake(3, CZ)).isTrue();
    assertThat(stake(-3, CZ)).isTrue();
    assertThat(stake(0, CZ + 3)).isTrue();
    assertThat(rig.bench.world.blockAt(0, Y, CZ).isAir()).isTrue();
    assertThat(stake(4, CZ)).isFalse();
  }

  @Test
  void theRingWidensWithTheLevel() {
    learn(2);

    land(0.5D, CZ + 0.5D);

    assertThat(stake(4, CZ)).isTrue();
    assertThat(stake(3, CZ)).isFalse();
  }

  @Test
  void logsAreSpentAndComeBackWhenTheRingFolds() {
    learn(1);

    land(0.5D, CZ + 0.5D);

    int spent = 64 - rig.bench.count(LOG);
    assertThat(spent).isPositive();
    int stakes = 0;
    for (int x = -4; x <= 4; x++) {
      for (int z = CZ - 4; z <= CZ + 4; z++) {
        stakes += stake(x, z) ? 2 : 0;
      }
    }
    assertThat(spent).isEqualTo((stakes + 1) / 2);

    rig.bench.advance(120 + 2);

    assertThat(stake(3, CZ)).isFalse();
    assertThat(rig.bench.count(LOG)).isEqualTo(64);
  }

  @Test
  void noLogsNoRing() {
    learn(1);
    rig.bench.player.inventory().setItem(10, FakeItem.empty());

    land(0.5D, CZ + 0.5D);

    assertThat(stake(3, CZ)).isFalse();
  }

  @Test
  void mobsInsideAreHeldForTheStandTime() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);

    land(0.5D, CZ + 0.5D);
    zombie.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(5);

    assertThat(flat(zombie)).isLessThanOrEqualTo(2.5D + 1.0E-6D);

    rig.bench.advance(120);
    zombie.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(10);

    assertThat(flat(zombie)).isGreaterThan(7D);
  }

  @Test
  void bossesAndFliersAreNotHeld() {
    learn(1);
    FakeLiving phantom = new FakeLiving(Id.minecraft("phantom"), new Loc(rig.bench.world, 1.5D, Y, CZ + 0.5D));
    phantom.setGravity(false);
    rig.bench.world.add(phantom);

    land(0.5D, CZ + 0.5D);
    phantom.teleport(new Loc(rig.bench.world, 8.5D, Y, CZ + 0.5D), TeleportCause.PLUGIN);
    rig.bench.advance(10);

    assertThat(flat(phantom)).isGreaterThan(7D);
  }

  @Test
  void noRingCellWithinTwoBlocksOfAnotherPlayer() {
    learn(1);
    rig.bench.platform.player("Other", 3.5D, Y, CZ + 0.5D);

    land(0.5D, CZ + 0.5D);

    for (int x = 2; x <= 4; x++) {
      for (int z = CZ - 1; z <= CZ + 1; z++) {
        assertThat(rig.bench.world.blockAt(x, Y, z).type()).isNotEqualTo(LOG);
      }
    }
    assertThat(stake(-3, CZ)).isTrue();
  }

  @Test
  void anAxeLandingTooCloseNeverRingsTheThrower() {
    learn(1);

    land(0.5D, 4.5D);

    for (int x = -4; x <= 4; x++) {
      for (int z = 0; z <= 9; z++) {
        assertThat(rig.bench.world.blockAt(x, Y, z).type()).isNotEqualTo(LOG);
      }
    }
  }

  @Test
  void aStakeHitDamagesAtMostOnceASecondWithASunderStack() {
    learn(1);
    rig.bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);
    land(0.5D, CZ + 0.5D);
    knockToStake(zombie);

    blow(zombie);
    rig.bench.advance(5);

    assertThat(zombie.damageTaken()).isEqualTo(4D);
    assertThat(AxesKit.sunderStacks(rig.bench.player, zombie)).isPositive();

    blow(zombie);
    rig.bench.advance(5);
    assertThat(zombie.damageTaken()).isEqualTo(4D);

    rig.bench.advance(15);
    blow(zombie);
    rig.bench.advance(5);
    assertThat(zombie.damageTaken()).isEqualTo(8D);
  }

  @Test
  void aStakeHurtsOnlyAMobYourBlowSentIntoIt() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(rig.bench.world, 1.5D, Y, CZ + 0.5D);
    land(0.5D, CZ + 0.5D);
    knockToStake(zombie);

    rig.bench.advance(20);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void ringCellsAreRefusedInsideAClaim() {
    learn(1);
    Protector claim = new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() < 1;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      land(0.5D, CZ + 0.5D);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(stake(3, CZ)).isFalse();
    assertThat(stake(-3, CZ)).isTrue();
  }

  @Test
  void aRestartRestoresTheCellsAndReturnsTheLogs() {
    learn(1);
    land(0.5D, CZ + 0.5D);
    assertThat(stake(3, CZ)).isTrue();
    assertThat(rig.bench.count(LOG)).isLessThan(64);

    rig.bench.restart();

    assertThat(rig.bench.world.blockAt(3, Y, CZ).isAir()).isTrue();
    assertThat(rig.bench.count(LOG)).isEqualTo(64);
  }
}
