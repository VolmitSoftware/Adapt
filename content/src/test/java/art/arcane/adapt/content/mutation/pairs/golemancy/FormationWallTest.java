package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FormationWallTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBlocking.class;
  }

  @Override
  String partner() {
    return "blocking";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void aFollowingGolemOnTheShotsPathCutsItsDamage() {
    learn(1);
    assertThat(handler(FormationWall.class)).isNotNull();
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 4.5D, 0.5D).mode(GolemMode.FOLLOW);
    FakeLiving skeleton = mob("skeleton", 10.5D, 0.5D);

    assertThat(rig.shot(bench.player, skeleton, "arrow", 10D).damage()).isCloseTo(8.5D, within(1.0E-9D));
  }

  @Test
  void aGolemOffThePathOrAtWorkCutsNothing() {
    learn(3);
    rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 4.5D, 5.5D).mode(GolemMode.FOLLOW);
    rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 5.5D, 0.5D);
    FakeLiving skeleton = mob("skeleton", 10.5D, 0.5D);

    assertThat(rig.shot(bench.player, skeleton, "arrow", 10D).damage()).isEqualTo(10D);
  }
}
