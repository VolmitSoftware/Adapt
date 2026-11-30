package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SilentSentryTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void guardiansHideAndAppearWhenAMobTargetsYou() {
    learn(1);
    SilentSentry sentry = handler(SilentSentry.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);

    sentry.hide(bench.player);
    bench.advance(2);
    assertThat(guardian.mob().isInvisible()).isTrue();

    FakeLiving zombie = mob("zombie", 8.5D, 0.5D);
    bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    bench.advance(2);

    assertThat(guardian.mob().isInvisible()).isFalse();
  }

  @Test
  void anOwnerWithoutItHidesNothing() {
    mutateOnly();
    SilentSentry sentry = handler(SilentSentry.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);

    sentry.hide(bench.player);
    bench.advance(2);

    assertThat(guardian.mob().isInvisible()).isFalse();
  }
}
