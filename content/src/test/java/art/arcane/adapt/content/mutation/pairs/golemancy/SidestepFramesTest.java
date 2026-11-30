package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Agility, second ability: Sidestep Frames lets golems on duty dodge shots. */
class SidestepFramesTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAgility.class;
  }

  @Override
  String partner() {
    return "agility";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aGuardianSlipsAnArrowWhenTheRollLands() {
    learn(1);
    handler(SidestepFrames.class).getConfig().dodgeChanceByLevel = new double[]{1D, 1D, 1D};
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    assertThat(rig.shot(guardian.mob(), skeleton, "arrow", 5D).isCancelled()).isTrue();
    assertThat(rig.shot(guardian.mob(), skeleton, "arrow", 5D).isCancelled()).isFalse();
  }

  @Test
  void aWorkingGathererTakesTheShot() {
    learn(3);
    handler(SidestepFrames.class).getConfig().dodgeChanceByLevel = new double[]{1D, 1D, 1D};
    GolemRig.Golem gatherer = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 3.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    assertThat(rig.shot(gatherer.mob(), skeleton, "arrow", 5D).isCancelled()).isFalse();
  }

  @Test
  void aMissedRollTakesTheShot() {
    learn(3);
    handler(SidestepFrames.class).getConfig().dodgeChanceByLevel = new double[]{0D, 0D, 0D};
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 12.5D, 0.5D);

    assertThat(rig.shot(guardian.mob(), skeleton, "arrow", 5D).isCancelled()).isFalse();
  }
}
