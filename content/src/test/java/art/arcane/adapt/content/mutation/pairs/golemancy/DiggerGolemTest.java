package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiggerGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillExcavation.class;
  }

  @Override
  String partner() {
    return "excavation";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aBreakerWithAShovelDigsTheSoftGroundAroundItsBreak() {
    learn(1);
    assertThat(handler(DiggerGolem.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, FakeItem.tool("iron_shovel", 250));
    bench.world.set(5, SignatureBench.Y, 5, "dirt");
    bench.world.set(6, SignatureBench.Y, 5, "dirt");

    done(golem, "break", 6, 6);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y, 5)).isAir()).isTrue();
    assertThat(chest.contains(Id.minecraft("dirt"), 2)).isTrue();
  }

  @Test
  void withoutAShovelNothingMoreIsDug() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);
    bench.world.set(5, SignatureBench.Y, 5, "dirt");

    done(golem, "break", 6, 6);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y, 5)).isAir()).isFalse();
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
