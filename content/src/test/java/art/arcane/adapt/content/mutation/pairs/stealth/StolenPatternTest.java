package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Crafting, third ability: Stolen Pattern makes your next craft of a raider's weapon cheaper. */
class StolenPatternTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLiftedPatternGivesBackPartOfTheNextCraft() {
    bench.ability("stealth", "crafting", AbilitySlot.THIRD, 3);
    bench.handler("stealth", "crafting", AbilitySlot.THIRD, StolenPattern.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    PairTests.unseen(bench);
    StealthPairMob pillager = PairTests.mob(bench);
    pillager.setEquipment(EquipmentSlot.MAIN_HAND, bench.platform.host().items().create(Id.minecraft("crossbow")));

    bench.kit.hit(bench.player, pillager, 4D, false);
    // Repairing two crossbows does not spend any of the original recipe's sticks or string.
    craft("crossbow", "crossbow");
    assertThat(bench.count(Id.minecraft("stick"))).isZero();
    craft();

    assertThat(bench.player.inventory().contains(Id.minecraft("stick"), 2)).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("string"), 1)).isTrue();
  }

  @Test
  void aCraftWithNoPatternGivesNothingBack() {
    bench.ability("stealth", "crafting", AbilitySlot.THIRD, 3);

    craft();

    assertThat(bench.player.inventory().contains(Id.minecraft("stick"), 1)).isFalse();
  }

  private void craft() {
    craft("stick", "stick", "stick", "string", "string", "iron_ingot", "tripwire_hook");
  }

  private void craft(String... parts) {
    var result = FakeItem.of("crossbow");
    List<ItemRef> matrix = java.util.Arrays.stream(parts).<ItemRef>map(FakeItem::of).toList();
    bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), result.type(), CraftItemEvent.RecipeKind.SHAPED, matrix));
    bench.adapt.post(new ItemCraftedEvent(bench.player, result, null));
    bench.advance(1);
  }
}
