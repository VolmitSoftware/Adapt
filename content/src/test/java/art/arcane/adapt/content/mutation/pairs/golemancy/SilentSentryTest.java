package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.List;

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
    bench.advance(10);
    assertThat(guardian.mob().isInvisible()).isTrue();

    FakeLiving zombie = mob("zombie", 8.5D, 0.5D);
    bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    bench.advance(2);

    assertThat(guardian.mob().isInvisible()).isFalse();
  }

  @Test
  void aHiddenGuardianIsShownBeforeItsChunkUnloads() {
    learn(1);
    SilentSentry sentry = handler(SilentSentry.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    sentry.hide(bench.player);
    bench.advance(10);

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.UNLOAD,
        List.of(guardian.mob())));

    assertThat(guardian.mob().isInvisible()).isFalse();
    assertThat(guardian.mob().isSilent()).isFalse();
  }

  @Test
  void aGuardianSavedWhileHiddenIsShownWhenItLoads() {
    learn(1);
    SilentSentry sentry = handler(SilentSentry.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    sentry.hide(bench.player);
    bench.advance(10);

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD,
        List.of(guardian.mob())));

    assertThat(guardian.mob().isInvisible()).isFalse();
    assertThat(guardian.mob().isSilent()).isFalse();
  }

  @Test
  void anOwnerWithoutItHidesNothing() {
    mutateOnly();
    SilentSentry sentry = handler(SilentSentry.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);

    sentry.hide(bench.player);
    bench.advance(10);

    assertThat(guardian.mob().isInvisible()).isFalse();
  }

  @Test
  void theAmbushStepsOutOfShadowAtTheGolemsFeetAndOnlyTheOwnerSeesItHide() {
    learn(1);
    SilentSentry sentry = handler(SilentSentry.class);
    GolemRig.Golem guardian = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    List<AdaptEffectEvent> cues = watchCues();

    sentry.hide(bench.player);
    bench.advance(2);
    assertThat(guardian.mob().isInvisible()).as("the smoke closes before the body goes").isFalse();
    bench.advance(8);
    assertThat(guardian.mob().isInvisible()).isTrue();
    assertThat(named(cues, GolemancyDeclarations.CUE_SENTRY_HIDE)).singleElement()
        .satisfies((AdaptEffectEvent hide) -> assertThat(hide.entity()).isSameAs(bench.player));

    FakeLiving zombie = mob("zombie", 8.5D, 0.5D);
    bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    bench.advance(2);

    assertThat(named(cues, GolemancyDeclarations.CUE_SHADOW_STEP)).singleElement().satisfies((AdaptEffectEvent step) -> {
      assertThat(step.location().y()).isEqualTo(zombie.location().y());
      assertThat(step.args().number("height", 0D)).isPositive();
    });
  }
}
