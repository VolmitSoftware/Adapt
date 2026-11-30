package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.world.Environment;

import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BasaltBreakersTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillNether.class;
  }

  @Override
  String partner() {
    return "nether";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void breakersInTheNetherWorkFaster() {
    learn(1);
    BasaltBreakers breakers = handler(BasaltBreakers.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    bench.world.environment(Environment.NETHER, 0L);

    assertThat(breakers.multiplier(golem.handle())).isCloseTo(0.8D, within(1.0E-9D));
  }

  @Test
  void breakersInTheOverworldOrOtherCoresKeepTheirPace() {
    learn(3);
    BasaltBreakers breakers = handler(BasaltBreakers.class);
    GolemRig.Golem breaker = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    assertThat(breakers.multiplier(breaker.handle())).isEqualTo(1D);

    bench.world.environment(Environment.NETHER, 0L);
    GolemRig.Golem gatherer = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 0.5D);
    assertThat(breakers.multiplier(gatherer.handle())).isEqualTo(1D);
  }
}
