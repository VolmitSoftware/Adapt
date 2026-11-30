package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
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
  void aLumberGolemFellsTheRestOfTheTree() {
    learn(1);
    assertThat(handler(WoodsmanGolem.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.LUMBER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    for (int y = 1; y <= 4; y++) {
      bench.world.set(5, SignatureBench.Y + y, 5, "oak_log");
    }
    bench.world.set(5, SignatureBench.Y + 5, 5, "oak_leaves");

    done(golem, "fell", 5, 5);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 4, 5)).isAir()).isTrue();
    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 5, 5)).isAir()).isFalse();
    assertThat(chest.contains(Id.minecraft("oak_log"), 4)).isTrue();
  }

  @Test
  void fromLevelTwoTheCrownGoesToo() {
    learn(2);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.LUMBER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);
    for (int y = 1; y <= 4; y++) {
      bench.world.set(5, SignatureBench.Y + y, 5, "oak_log");
    }
    bench.world.set(5, SignatureBench.Y + 5, 5, "oak_leaves");

    done(golem, "fell", 5, 5);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y + 5, 5)).isAir()).isTrue();
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
