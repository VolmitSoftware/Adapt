package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosDebt;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** One 10 point hit under Borrowed Time level 3 defers 2.8 points, paid back as ten pulses of 0.28. */
class IronDebtTest extends GolemAbilityTest {
  private static final double PULSE = 0.28D;
  private static final double EPSILON = 1.0E-9D;
  private static final int PULSES = 10;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillChronos.class;
  }

  @Override
  String partner() {
    return "chronos";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aRepaymentPulseChargesTheGolemHalfAtLevelOne() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);

    int pulses = settle();

    assertThat(golem.mob().damageTaken()).isCloseTo(pulses * PULSE * 0.5D, within(EPSILON));
    assertThat(bench.player.health()).isCloseTo(20D - pulses * PULSE * 0.5D, within(EPSILON));
  }

  @Test
  void levelThreeChargesTheGolemTheWholePulse() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);

    int pulses = settle();

    assertThat(golem.mob().damageTaken()).isCloseTo(pulses * PULSE, within(EPSILON));
    assertThat(bench.player.health()).isCloseTo(20D, within(EPSILON));
  }

  @Test
  void aGolemNeverDropsBelowTwentyPercentAndThePlayerTakesTheRest() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(20.1D);

    int pulses = settle();

    assertThat(golem.mob().health()).isCloseTo(20D, within(EPSILON));
    assertThat(bench.player.health()).isCloseTo(20D - (pulses * PULSE - 0.1D), within(EPSILON));
  }

  @Test
  void noGolemNearbyReturnsTheWholePulseToThePlayer() {
    learn(3);

    int pulses = settle();

    assertThat(bench.player.health()).isCloseTo(20D - pulses * PULSE, within(EPSILON));
  }

  @Test
  void aGolemBeyondTheRadiusPaysNothing() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 20.5D, 0.5D);

    int pulses = settle();

    assertThat(golem.mob().damageTaken()).isZero();
    assertThat(bench.player.health()).isCloseTo(20D - pulses * PULSE, within(EPSILON));
  }

  @Test
  void aFurtherGolemPaysAtLevelThreeWhereLevelOneReachesNot() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 18.5D, 0.5D);

    int pulses = settle();

    assertThat(golem.mob().damageTaken()).isCloseTo(pulses * PULSE, within(EPSILON));
  }

  @Test
  void theNearestGolemWithRoomPays() {
    learn(3);
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    GolemRig.Golem far = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 6.5D, 0.5D);
    near.mob().setHealth(20D);

    int pulses = settle();

    assertThat(near.mob().damageTaken()).isZero();
    assertThat(far.mob().damageTaken()).isCloseTo(pulses * PULSE, within(EPSILON));
  }

  @Test
  void eachPaidPulseShowsASandThreadToThePlayer() {
    learn(1);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    List<AdaptEffectEvent> cues = watchCues();

    int pulses = settle();

    assertThat(named(cues, GolemancyDeclarations.CUE_IRON_DEBT)).hasSize(pulses)
        .allSatisfy((AdaptEffectEvent cue) -> assertThat(cue.args().vector("to", null)).isNotNull());
  }

  /** Defers part of a 10 point hit under Borrowed Time level 3, lets repayment run, and returns how many pulses landed. */
  private int settle() {
    ChronosBorrowedTime borrowed = rig.learn("chronos", ChronosBorrowedTime.class, 3);
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, FinalDamage.IDENTITY));
    bench.advance(2);
    assertThat(borrowed.debt.deferred.get(bench.player.uuid())).isNotNull();
    assertThat(ChronosDebt.pendingPulseAmount(borrowed.debt.deferred.get(bench.player.uuid()))).isCloseTo(PULSE, within(EPSILON));
    borrowed.debt.tick();
    bench.advance(2);
    int left = borrowed.debt.deferred.get(bench.player.uuid()).peek().pulsesRemaining();
    int landed = PULSES - left;
    assertThat(landed).isPositive();
    return landed;
  }
}
