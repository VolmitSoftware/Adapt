package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Agility, first ability: Run Them Dry keeps Slipstream's run through a hit and scales the siphon. */
class RunThemDryTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Slipstream stream;
  private CrimsonTide tide;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAgility.class));
    bench.kit.mutate("tragoul", "agility");
    bench.player.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    stream = bench.upgrade("agility", Slipstream.class, 1);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitAtARunKeepsTheBonusThroughTheSprintStop() {
    learn(1);
    topSpeed();
    double built = stream.bonus(bench.player);

    bench.kit.hit(bench.player, zombie(2.5D), 4D, false);
    stop(bench.player);

    assertThat(built).isPositive();
    assertThat(stream.bonus(bench.player)).isEqualTo(built);
    assertThat(bench.player.isSprinting()).isFalse();
  }

  @Test
  void aSprintStopWithoutAHitStillResetsTheRun() {
    learn(1);
    topSpeed();

    stop(bench.player);

    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void aHitWhileWalkingKeepsNothing() {
    learn(1);
    topSpeed();
    bench.player.setSprinting(false);

    bench.kit.hit(bench.player, zombie(2.5D), 4D, false);
    stop(bench.player);

    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void theSiphonShareGrowsWithTheRunBonus() {
    RunThemDry ability = learn(1);
    topSpeed();
    double bonus = stream.bonus(bench.player);
    bench.player.setHealth(2D);

    double hit = bench.kit.hit(bench.player, zombie(2.5D), 4D, false).finalDamage();
    bench.advance(2);

    double scale = 1D + (bonus * 0.5D);
    assertThat(ability.siphonFactor(bench.player, zombie(3.5D))).isCloseTo(scale, within(1.0E-9D));
    assertThat(bench.player.health() - 2D).isCloseTo(hit * tide.getHealPercent(1) * scale, within(1.0E-9D));
  }

  @Test
  void theTopLevelScalesTheFactorMore() {
    RunThemDry ability = learn(1);
    topSpeed();
    double bonus = stream.bonus(bench.player);
    FakeLiving mob = zombie(2.5D);
    double first = ability.siphonFactor(bench.player, mob);

    learn(3);

    assertThat(first).isCloseTo(1D + (bonus * 0.5D), within(1.0E-9D));
    assertThat(ability.siphonFactor(bench.player, mob)).isCloseTo(1D + bonus, within(1.0E-9D));
  }

  @Test
  void aPlayerVictimIsHeldToTheCap() {
    RunThemDry ability = learn(3);
    topSpeed();
    PlayerRef rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 3.5D);

    assertThat(ability.siphonFactor(bench.player, rival)).isLessThanOrEqualTo(1.25D);
    assertThat(ability.siphonFactor(bench.player, rival)).isGreaterThan(1D);
  }

  @Test
  void aStandingPlayerGetsNoScale() {
    RunThemDry ability = learn(3);
    topSpeed();
    bench.player.setSprinting(false);

    assertThat(ability.siphonFactor(bench.player, zombie(2.5D))).isEqualTo(1D);
  }

  @Test
  void aFarmedMobSiphonsNothingExtra() {
    learn(3);
    topSpeed();
    bench.player.setHealth(2D);
    FakeLiving farmed = zombie(2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    double hit = bench.kit.hit(bench.player, farmed, 4D, false).finalDamage();
    bench.advance(2);

    assertThat(bench.player.health() - 2D).isCloseTo(hit * tide.getHealPercent(1), within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityTheHitKeepsNothing() {
    topSpeed();

    bench.kit.hit(bench.player, zombie(2.5D), 4D, false);
    stop(bench.player);

    assertThat(stream.bonus(bench.player)).isZero();
  }

  @Test
  void aHitCuesTheStreakOnce() {
    learn(1);
    topSpeed();
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      bench.kit.hit(bench.player, zombie(2.5D), 4D, false);

      assertThat(spy.named("run_them_dry")).hasSize(1);
      assertThat(spy.named("run_them_dry").get(0).args().has("dx")).isTrue();
    }
  }

  private RunThemDry learn(int level) {
    bench.kit.learn("tragoul", "agility", AbilitySlot.FIRST, level);
    return bench.handler("tragoul", "agility", AbilitySlot.FIRST, RunThemDry.class);
  }

  private FakeLiving zombie(double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return zombie;
  }

  /** Runs Slipstream's ramp up to its ceiling, as a long sprint would. */
  private void topSpeed() {
    bench.player.setSprinting(true);
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), now += 1_000L);
    }
  }

  /** The client drops its sprint; Slipstream reads the stop. */
  private void stop(PlayerRef player) {
    bench.player.setSprinting(false);
    bench.adapt.post(new PlayerToggleSprintEvent(player, false));
  }
}
