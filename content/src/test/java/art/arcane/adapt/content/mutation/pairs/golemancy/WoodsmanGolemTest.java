package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.GolemFirstChopEvent;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WoodsmanGolemTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void theRestOfTheTreeFallsAtTheGolemsFirstChop() {
    learn(1);
    assertThat(handler(WoodsmanGolem.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.LUMBER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    tree();
    bench.world.set(5, SignatureBench.Y + 4, 5, "air");

    firstChop(golem);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 1, 5)).isAir()).isTrue();
    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 3, 5)).isAir()).isTrue();
    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y, 5)).type()).isEqualTo(Id.minecraft("oak_log"));
    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 5, 5)).isAir()).isFalse();
    assertThat(chest.contains(Id.minecraft("oak_log"), 3)).isTrue();
  }

  @Test
  void fromLevelTwoTheCrownGoesToo() {
    learn(2);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.LUMBER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);
    tree();

    firstChop(golem);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 5, 5)).isAir()).isTrue();
  }

  private void tree() {
    for (int y = 0; y <= 4; y++) {
      bench.world.set(5, SignatureBench.Y + y, 5, "oak_log");
    }
    bench.world.set(5, SignatureBench.Y + 5, 5, "oak_leaves");
  }

  private void firstChop(GolemRig.Golem golem) {
    GolemTask task = GolemTask.builder("fell", GolemTarget.block(bench.world.uid(), 5, SignatureBench.Y, 5)).build();
    bench.adapt.post(new GolemFirstChopEvent(bench.player, golem.handle(), task));
    bench.advance(2);
  }
}
