package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Chronos, third ability: Recoiled Charge snaps a lancer back to the start of the run. */
class RecoiledChargeTest {
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving target;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "chronos", SkillChronos.class);
    k.holdSpear();
    target = k.zombie(4.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aDoubleTapAfterARunningHitTakesYouBackToTheStartOfTheRunFacingTheTarget() {
    learn(1);
    charge();

    sneakTwice();

    assertThat(k.bench.player.location().x()).isCloseTo(0.55D, within(1.0E-9D));
    assertThat(k.bench.player.location().yaw()).isCloseTo(-90F, within(1.0E-3F));
  }

  @Test
  void theRewindKeepsYourSpeed() {
    learn(1);
    charge();
    k.bench.player.setMovement(new Vec3(0.3D, 0D, 0D));

    sneakTwice();

    assertThat(k.bench.player.velocity().x()).isCloseTo(0.3D, within(1.0E-9D));
  }

  @Test
  void theNextSpearHitAfterTheRewindCountsAFullCharge() {
    learn(1);
    charge();
    sneakTwice();
    k.bench.advance(60);

    EntityDamageByEntityEvent second = k.bench.kit.hit(k.bench.player, target, HIT, false);

    assertThat(second.damage()).isGreaterThan(HIT * 1.4D);
  }

  @Test
  void aSingleTapDoesNothing() {
    learn(1);
    charge();

    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));

    assertThat(k.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aSlowDoubleTapDoesNothing() {
    RecoiledCharge ability = learn(1);
    ability.getConfig().doubleTapMillis = -1L;
    charge();

    sneakTwice();

    assertThat(k.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aDoubleTapAfterTheWindowDoesNothing() {
    RecoiledCharge ability = learn(1);
    ability.getConfig().windowTicksByLevel = new int[]{-1, -1, -1};
    charge();

    sneakTwice();

    assertThat(k.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aDoubleTapWithoutARunningHitDoesNothing() {
    learn(1);

    sneakTwice();

    assertThat(k.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aLongerRunIsTakenBackNoFartherThanSixteenBlocks() {
    RecoiledCharge ability = learn(1);
    ability.getConfig().sampleMillis = 0L;
    for (int step = 1; step <= 40; step++) {
      moveTo(0.5D + step);
    }
    k.bench.kit.hit(k.bench.player, target, HIT, false);

    sneakTwice();

    double x = k.bench.player.location().x();
    assertThat(x).isLessThan(40.5D);
    assertThat(40.5D - x).isLessThanOrEqualTo(16D);
    assertThat(40.5D - x).isGreaterThan(15D);
  }

  @Test
  void theCooldownLastsTenSecondsAtLevelOneAndSixAtLevelThree() {
    RecoiledCharge ability = learn(3);
    charge();
    sneakTwice();

    assertThat(ability.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(6_000L);
    assertThat(k.bench.ready(ability)).isFalse();
  }

  @Test
  void aRefusedArrivalLeavesYouWhereYouAreWithNoCooldown() {
    RecoiledCharge ability = learn(1);
    charge();
    assertThat(k.bench.ready(ability)).as("ready before").isTrue();
    Protector deny = new Refusal();
    AdaptApi.protection().register(deny);
    try {
      sneakTwice();
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(k.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(k.bench.ready(ability)).isTrue();
  }

  @Test
  void aSlowHitDoesNotMarkTheRun() {
    learn(1);
    move(0.05D);
    k.bench.kit.hit(k.bench.player, target, HIT, false);

    sneakTwice();

    assertThat(k.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  /** Learns the ability, then the Lancer upgrade, since learning resets the skill line. */
  private RecoiledCharge learn(int level) {
    RecoiledCharge ability = k.learn(AbilitySlot.THIRD, level, RecoiledCharge.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    return ability;
  }

  /** A start-of-run step, a running step and the spear hit that lands on the target. */
  private void charge() {
    move(0.05D);
    move(0.3D);
    k.bench.kit.hit(k.bench.player, target, HIT, false);
  }

  private void move(double dx) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(dx, 0D, 0D)));
  }

  private void moveTo(double x) {
    Loc from = k.bench.player.location();
    Loc to = new Loc(k.bench.world, x, SignatureBench.Y, 0.5D);
    k.bench.player.moveTo(to);
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, to));
  }

  private void sneakTwice() {
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
  }

  /** Refuses every protection check, as a claim the player cannot enter. */
  private static final class Refusal implements Protector {
    @Override
    public String name() {
      return "claim";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return false;
    }
  }
}
