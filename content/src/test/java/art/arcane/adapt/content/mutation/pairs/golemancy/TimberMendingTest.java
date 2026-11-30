package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TimberMendingTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAxes.class;
  }

  @Override
  String partner() {
    return "axes";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.THIRD;
  }

  @Test
  void choppingALogBesideAHurtGolemMendsIt() {
    learn(1);
    assertThat(handler(TimberMending.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(50D);
    bench.player.holding(FakeItem.of("iron_axe"));
    bench.world.set(1, SignatureBench.Y, 0, "oak_log");

    bench.breakBlock(bench.world.blockAt(new BlockPos(1, SignatureBench.Y, 0)));
    bench.advance(2);

    assertThat(golem.mob().health()).isEqualTo(52D);
  }

  @Test
  void breakingStoneOrUsingAnotherToolMendsNothing() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    golem.mob().setHealth(50D);
    bench.world.set(1, SignatureBench.Y, 0, "oak_log");
    bench.player.holding(FakeItem.of("iron_pickaxe"));

    bench.breakBlock(bench.world.blockAt(new BlockPos(1, SignatureBench.Y, 0)));
    bench.advance(2);

    assertThat(golem.mob().health()).isEqualTo(50D);
  }
}
