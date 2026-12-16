package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Excavation, first ability: Sifter's Grid sieves soft ground and rolls treasure. */
class SiftersGridTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theSieveRecipesAreRegistered() {
    craft.ability(AbilitySlot.FIRST, 1, SiftersGrid.class);

    assertThat(craft.bench.platform.recipes().registered()).contains(SiftersGrid.FLINT_SIEVE, SiftersGrid.CLAY_SIEVE,
        SiftersGrid.MUD_SIEVE);
  }

  @Test
  void everyEighthSiftAtTheTopLevelTurnsUpTreasure() {
    SiftersGrid grid = craft.ability(AbilitySlot.FIRST, 3, SiftersGrid.class);
    grid.getConfig().lootTable = List.of("DIAMOND:1:1:1");

    sift(7);
    assertThat(craft.bench.count(Id.minecraft("diamond"))).isZero();
    sift(1);

    assertThat(craft.bench.count(Id.minecraft("diamond"))).isEqualTo(1);
  }

  @Test
  void otherCraftsCountNothing() {
    SiftersGrid grid = craft.ability(AbilitySlot.FIRST, 3, SiftersGrid.class);
    grid.getConfig().lootTable = List.of("DIAMOND:1:1:1");

    craft.craft(CraftingBench.item("packed_mud"), Id.minecraft("packed_mud"), CraftingBench.item("mud"),
        CraftingBench.item("wheat"));
    craft.bench.adapt.post(new ItemCraftedEvent(craft.bench.player, CraftingBench.item("packed_mud", 16), null));
    craft.bench.advance(1);

    assertThat(craft.bench.count(Id.minecraft("diamond"))).isZero();
  }

  private void sift(int amount) {
    craft.shiftCraft(CraftingBench.item("flint"), SiftersGrid.FLINT_SIEVE, CraftingBench.item("gravel", amount),
        CraftingBench.item("string", amount));
    craft.bench.adapt.post(new ItemCraftedEvent(craft.bench.player, CraftingBench.item("flint", amount), null));
    craft.bench.advance(1);
  }
}
