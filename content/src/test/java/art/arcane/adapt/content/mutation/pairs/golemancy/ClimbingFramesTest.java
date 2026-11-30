package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.testkit.RecordingFx;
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
  void aGolemStartingAClimbIsLiftedAndLandsTheAbilityOnce() {
    learn(1);
    ClimbingFrames frames = handler(ClimbingFrames.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    golem.mob().setClimbing(true);
    golem.mob().pathTo(golem.mob().location().add(0D, 4D, 0D), 1D);

    frames.climb(bench.player);
    bench.advance(2);
    frames.climb(bench.player);
    bench.advance(2);

    assertThat(golem.mob().velocity().y()).isGreaterThan(0D);
    assertThat(clouds()).isEqualTo(1);

    golem.mob().setClimbing(false);
    frames.climb(bench.player);
    bench.advance(2);
    golem.mob().setClimbing(true);
    frames.climb(bench.player);
    bench.advance(2);

    assertThat(clouds()).isEqualTo(2);
  }

  @Test
  void anOwnerWithoutItLetsGolemsFallAsUsual() {
    mutateOnly();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 0.5D);
    golem.mob().setFallDistance(5F);

    assertThat(fall(golem, 2D).isCancelled()).isFalse();
  }

  private int clouds() {
    int count = 0;
    for (RecordingFx.Particle particle : bench.platform.fx().particles()) {
      count += particle.spec().equals(Particles.CLOUD) ? 1 : 0;
    }
    return count;
  }

  private EntityDamageEvent fall(GolemRig.Golem golem, double damage) {
    return bench.adapt.post(new EntityDamageEvent(golem.mob(), DamageCause.FALL, Id.minecraft("fall"), damage, FinalDamage.IDENTITY));
  }
}
