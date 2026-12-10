package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.LockedContainers;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BenchGolemTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillCrafting.class;
  }

  @Override
  String partner() {
    return "crafting";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @Test
  void aSorterBesideACraftingTableCompactsAFullStack() {
    learn(1);
    assertThat(handler(BenchGolem.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem ingots = FakeItem.of("iron_ingot");
    ingots.setAmount(64);
    chest.setItem(0, ingots);
    bench.world.set(4, SignatureBench.Y, 1, "crafting_table");

    done(golem, "sort", 3, 0);

    assertThat(chest.contains(Id.minecraft("iron_block"), 7)).isTrue();
    assertThat(chest.contains(Id.minecraft("iron_ingot"), 2)).isFalse();
  }

  @Test
  void aHomeChestTheOwnerMayNoLongerOpenIsLeftAlone() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem ingots = FakeItem.of("iron_ingot");
    ingots.setAmount(64);
    chest.setItem(0, ingots);
    bench.world.set(4, SignatureBench.Y, 1, "crafting_table");
    try (LockedContainers claim = LockedContainers.register()) {
      done(golem, "sort", 3, 0);
    }

    assertThat(chest.contains(Id.minecraft("iron_ingot"), 64)).isTrue();
    assertThat(chest.contains(Id.minecraft("iron_block"), 1)).isFalse();
  }

  @Test
  void withoutATableNothingIsCompacted() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    FakeItem ingots = FakeItem.of("iron_ingot");
    ingots.setAmount(64);
    chest.setItem(0, ingots);

    done(golem, "sort", 3, 0);

    assertThat(chest.contains(Id.minecraft("iron_ingot"), 64)).isTrue();
  }

  @Test
  void aFullChestKeepsItsStackWhenTheBlocksHaveNoRoom() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.SORTER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    for (int slot = 1; slot < chest.size(); slot++) {
      FakeItem stone = FakeItem.of("cobblestone");
      stone.setAmount(64);
      chest.setItem(slot, stone);
    }
    FakeItem diamonds = FakeItem.of("diamond");
    diamonds.setAmount(64);
    chest.setItem(0, diamonds);
    bench.world.set(4, SignatureBench.Y, 1, "crafting_table");

    done(golem, "sort", 3, 0);

    int loose = count(chest, "diamond");
    int blocks = count(chest, "diamond_block");
    assertThat(loose + 9 * blocks).isEqualTo(64);
  }

  private static int count(FakeContainer chest, String type) {
    int total = 0;
    for (ItemRef item : chest.contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(Id.minecraft(type))) {
        total += item.amount();
      }
    }
    return total;
  }

  private void done(GolemRig.Golem golem, String type, int x, int z) {
    GolemTask task = GolemTask.builder(type, GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, z)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
