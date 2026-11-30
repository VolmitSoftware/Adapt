package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClimbingFramesTest extends GolemAbilityTest {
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
    return AbilitySlot.THIRD;
  }

  @Test
  void aShortDropDoesNotHurtAndALongOneHurtsLess() {
    learn(1);
    assertThat(handler(ClimbingFrames.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);

    golem.mob().setFallDistance(5F);
    assertThat(fall(golem, 2D).isCancelled()).isTrue();

    golem.mob().setFallDistance(20F);
    assertThat(fall(golem, 17D).damage()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void anOwnerWithoutItLetsGolemsFallAsUsual() {
    mutateOnly();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    golem.mob().setFallDistance(5F);

    assertThat(fall(golem, 2D).isCancelled()).isFalse();
  }

  private EntityDamageEvent fall(GolemRig.Golem golem, double damage) {
    return bench.adapt.post(new EntityDamageEvent(golem.mob(), DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY));
  }
}
