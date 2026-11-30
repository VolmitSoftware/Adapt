package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SharedShadowTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillStealth.class;
  }

  @Override
  String partner() {
    return "stealth";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void withoutShadowmeldFollowersStayVisible() {
    learn(3);
    SharedShadow shadow = handler(SharedShadow.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D).mode(GolemMode.FOLLOW);

    shadow.pulse(bench.player);
    bench.advance(2);

    assertThat(StealthShadowmeld.isMelded(bench.player)).isFalse();
    assertThat(golem.mob().isInvisible()).isFalse();
  }
}
