package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Nether, third ability: Field Smelter smelts carried ore on lava or magma. */
class FieldSmelterTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillNether.class, "nether");
    craft.bench.world.set(0, 60, 2, "magma_block");
    craft.bench.player.inventory().setItem(10, CraftingBench.item("raw_iron", 20));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aMagmaBlockSmeltsEightAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, FieldSmelter.class);

    smeltOn("magma_block");

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(8);
    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isEqualTo(12);
  }

  @Test
  void theTopLevelSmeltsUpToThirtyTwo() {
    craft.ability(AbilitySlot.THIRD, 3, FieldSmelter.class);

    smeltOn("magma_block");

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(20);
  }

  @Test
  void stoneGivesNoHeat() {
    craft.ability(AbilitySlot.THIRD, 3, FieldSmelter.class);

    smeltOn("stone");

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isZero();
  }

  private void smeltOn(String block) {
    craft.bench.world.set(0, 60, 2, block);
    craft.bench.player.holding(FakeItem.of("blast_furnace"));
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        FakeItem.of("blast_furnace"), craft.bench.world.blockAt(0, 60, 2), null, null, null, null));
  }
}
