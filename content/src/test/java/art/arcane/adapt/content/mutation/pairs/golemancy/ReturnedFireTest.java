package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Golemancy leading Ranged, third ability: Returned Fire sends a Guardian's arrow back into the shooter. */
class ReturnedFireTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillRanged.class;
  }

  @Override
  String partner() {
    return "ranged";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void theShooterTakesAShareOfTheArrowBack() {
    learn(1);
    assertThat(handler(ReturnedFire.class)).isNotNull();
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    rig.shot(guardian.mob(), skeleton, "arrow", 10D);

    assertThat(skeleton.damageTaken()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelReturnsMore() {
    learn(3);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    rig.shot(guardian.mob(), skeleton, "arrow", 10D);

    assertThat(skeleton.damageTaken()).isCloseTo(8.5D, within(1.0E-9D));
  }

  @Test
  void aGolemWithoutAGuardianCoreSendsNothingBack() {
    learn(3);
    GolemRig.Golem gatherer = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    rig.shot(gatherer.mob(), skeleton, "arrow", 10D);

    assertThat(skeleton.damageTaken()).isZero();
  }
}
