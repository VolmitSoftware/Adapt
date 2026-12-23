package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.content.fx.GearRigs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Blocking, first ability: Landing Guard. */
class LandingGuardTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "blocking", SkillBlocking.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashWithAShieldBoostsTheTargetAndGuardsTheFront() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    shield();
    FakeLiving target = k.zombie(1.5D, 0.5D);
    FakeLiving attacker = k.zombie(0.5D, 2D);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      k.smash(target, 4F);
      EntityDamageByEntityEvent smashHit = k.bench.kit.hit(k.bench.player, target, 10D, false);
      EntityDamageByEntityEvent blocked = hitBy(attacker, 4D);

      assertThat(smashHit.damage()).isCloseTo(11.5D, within(1.0E-9D));
      assertThat(blocked.damage()).isZero();
      assertThat(k.bench.player.inventory().offHand().damage()).isEqualTo(4);
      assertThat(attacker.velocity().lengthSquared()).isGreaterThan(0D);
      assertThat(target.hasEffect(SLOWNESS)).isTrue();
      assertThat(spy.named("landing_guard")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 0
          && sent.args().integer("ticks", -1) == 20);
      assertThat(spy.named("landing_guard")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 1);
    }
  }

  @Test
  void glassPanesStandBeforeTheSmasherForTheWholeWindow() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    k.smash(k.zombie(1.5D, 0.5D), 4F);
    assertThat(panes()).isZero();

    shield();
    k.smash(k.zombie(1.5D, 0.5D), 4F);

    assertThat(panes()).isEqualTo(3L);
    int live = DisplayRig.live();
    k.bench.advance(18);
    assertThat(DisplayRig.live()).isEqualTo(live);
    k.bench.advance(20);
    assertThat(DisplayRig.live()).isLessThan(live);
  }

  private long panes() {
    return k.bench.world.blockDisplays().stream()
        .filter((FakeWorld.DisplayRequest part) -> part.block().type().equals(GearRigs.WARD)).count();
  }

  @Test
  void onlyTheFrontIsGuarded() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    shield();
    k.smash(k.zombie(1.5D, 0.5D), 4F);

    assertThat(hitBy(k.zombie(0.5D, -1.5D), 4D).damage()).isEqualTo(4D);
  }

  @Test
  void theFirstLevelWindowEndsAfterOneSecond() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    shield();
    k.smash(k.zombie(1.5D, 0.5D), 4F);
    k.bench.advance(19);
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).damage()).isEqualTo(4D);
  }

  @Test
  void theTopLevelWindowLastsTwoSeconds() {
    k.learn(AbilitySlot.FIRST, 3, LandingGuard.class);
    shield();
    k.smash(k.zombie(1.5D, 0.5D), 4F);
    k.bench.advance(19);
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).damage()).isZero();
    k.bench.advance(20);
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).damage()).isEqualTo(4D);
  }

  @Test
  void noShieldMeansNoGuardAndNoBonus() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    FakeLiving target = k.zombie(1.5D, 0.5D);
    k.smash(target, 4F);

    assertThat(k.bench.kit.hit(k.bench.player, target, 10D, false).damage()).isEqualTo(10D);
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).damage()).isEqualTo(4D);
    assertThat(target.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void anAxeStillDisablesTheShield() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    shield();
    k.smash(k.zombie(1.5D, 0.5D), 4F);
    FakeLiving axeman = k.zombie(0.5D, 2D);
    axeman.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    assertThat(hitBy(axeman, 4D).damage()).isZero();
    assertThat(k.bench.player.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(100);
    assertThat(hitBy(k.zombie(0.5D, 2D), 4D).damage()).isEqualTo(4D);
  }

  @Test
  void slownessReachesFiveBlocksAndNoFarther() {
    k.learn(AbilitySlot.FIRST, 1, LandingGuard.class);
    shield();
    FakeLiving near = k.zombie(4.5D, 0.5D);
    FakeLiving far = k.zombie(7D, 0.5D);

    k.smash(k.zombie(1.5D, 0.5D), 4F);

    assertThat(near.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(near.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(far.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theTopLevelHitsHarderAndSlowsLonger() {
    k.learn(AbilitySlot.FIRST, 3, LandingGuard.class);
    shield();
    FakeLiving target = k.zombie(1.5D, 0.5D);

    k.smash(target, 4F);

    assertThat(k.bench.kit.hit(k.bench.player, target, 10D, false).damage()).isCloseTo(13D, within(1.0E-9D));
    assertThat(target.effect(SLOWNESS).durationTicks()).isEqualTo(80);
  }

  private void shield() {
    k.bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
  }

  private EntityDamageByEntityEvent hitBy(FakeLiving attacker, double damage) {
    return k.bench.adapt.post(new EntityDamageByEntityEvent(k.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
