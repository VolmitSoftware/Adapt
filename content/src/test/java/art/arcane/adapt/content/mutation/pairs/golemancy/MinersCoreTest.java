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
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MinersCoreTest extends GolemAbilityTest {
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
    return AbilitySlot.FIRST;
  }

  @Test
  void aBreakerWithAPickaxeMinesTheConnectedOre() {
    learn(1);
    assertThat(handler(MinersCore.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.setItem(0, FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(5, SignatureBench.Y, 6, "iron_ore");
    bench.world.set(5, SignatureBench.Y, 7, "iron_ore");

    done(golem, "break", 6, 6);

    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y, 6)).isAir()).isTrue();
    assertThat(bench.world.blockAt(new BlockPos(5, SignatureBench.Y, 7)).isAir()).isTrue();
    assertThat(chest.item(0).damage()).isEqualTo(2);
  }

  @Test
  void atTheTopLevelThePickaxeStopsShortOfBreaking() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250);
    pickaxe.setDamage(249);
    chest.setItem(0, pickaxe);
    bench.world.set(5, SignatureBench.Y, 6, "iron_ore");

    done(golem, "break", 6, 6);

    assertThat(chest.item(0).damage()).isEqualTo(249);
    assertThat(chest.contains(Id.minecraft("iron_ore"), 1) || chest.contains(Id.minecraft("iron_ingot"), 1)).isTrue();
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
