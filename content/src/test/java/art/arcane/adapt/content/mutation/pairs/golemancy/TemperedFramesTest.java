package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TemperedFramesTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillPickaxes.class;
  }

  @Override
  String partner() {
    return "pickaxe";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  private static final Id RESISTANCE = Id.minecraft("resistance");

  @Test
  void aBreakerHardensWithEachBreakUpToTheCap() {
    learn(1);
    assertThat(handler(TemperedFrames.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);

    done(golem, "break");
    assertThat(golem.mob().effect(RESISTANCE).amplifier()).isZero();
    for (int i = 0; i < 4; i++) {
      done(golem, "break");
    }

    assertThat(golem.mob().effect(RESISTANCE).amplifier()).isOne();
  }

  @Test
  void theTopLevelReachesResistanceTwo() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    for (int i = 0; i < 4; i++) {
      done(golem, "break");
    }

    assertThat(golem.mob().effect(RESISTANCE).amplifier()).isEqualTo(1);
  }

  @Test
  void otherTasksDoNotHarden() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);

    done(golem, "deliver");

    assertThat(golem.mob().hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void stoneStandsUpRoundTheFrameOnlyWhenItHardens() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);

    done(golem, "break");
    int first = stones();
    assertThat(first).isPositive();
    done(golem, "break");
    done(golem, "break");
    int full = stones();
    assertThat(full).isGreaterThan(first);
    done(golem, "break");

    assertThat(stones()).isEqualTo(full);
  }

  private int stones() {
    return (int) bench.world.blockDisplays().stream()
        .filter((FakeWorld.DisplayRequest part) -> part.block().type().equals(Id.minecraft("smooth_stone"))).count();
  }

  private void done(GolemRig.Golem golem, String type) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), 3, SignatureBench.Y, 1)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(1);
  }
}
