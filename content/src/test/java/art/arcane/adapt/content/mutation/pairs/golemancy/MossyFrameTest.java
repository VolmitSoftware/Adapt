package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MossyFrameTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillHerbalism.class;
  }

  @Override
  String partner() {
    return "herbalism";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void aGolemOnGrassHeals() {
    learn(1);
    MossyFrame moss = handler(MossyFrame.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(50D);
    bench.world.set(3, SignatureBench.Y - 1, 0, "grass_block");

    moss.pulse(bench.player);
    bench.advance(2);

    assertThat(golem.mob().health()).isEqualTo(51D);
  }

  @Test
  void aGolemOnStoneDoesNotHeal() {
    learn(3);
    MossyFrame moss = handler(MossyFrame.class);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(50D);
    bench.world.set(3, SignatureBench.Y - 1, 0, "stone");

    moss.pulse(bench.player);
    bench.advance(2);

    assertThat(golem.mob().health()).isEqualTo(50D);
  }
}
