package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
  void aRunningFurnaceProcessesOnlyTheSelectedMetal() {
    craft.ability(AbilitySlot.THIRD, 2, FieldSmelter.class);
    craft.bench.world.set(new BlockPos(0, 60, 2), FakeBlockState.of("blast_furnace").with("lit", "true"));
    craft.bench.player.setSneaking(true);
    craft.bench.player.holding(CraftingBench.item("raw_gold", 40));
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), craft.bench.world.blockAt(0, 60, 2), null, null, null, null));
    assertThat(craft.bench.count(Id.minecraft("gold_ingot"))).isEqualTo(32);
    assertThat(craft.bench.count(Id.minecraft("raw_gold"))).isEqualTo(8);
    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isEqualTo(20);
  }

  @Test
  void aColdFurnaceCannotProcessOre() {
    craft.ability(AbilitySlot.THIRD, 3, FieldSmelter.class);
    craft.bench.world.set(0, 60, 2, "furnace");
    craft.bench.player.setSneaking(true);
    craft.bench.player.holding(CraftingBench.item("raw_gold", 8));
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), craft.bench.world.blockAt(0, 60, 2), null, null, null, null));
    assertThat(craft.bench.count(Id.minecraft("raw_gold"))).isEqualTo(8);
  }

  @Test
  void sneakingSelectsTheHeldOreAndLeavesOtherMetalsAlone() {
    craft.ability(AbilitySlot.THIRD, 3, FieldSmelter.class);
    craft.bench.player.holding(CraftingBench.item("raw_gold", 64));
    craft.bench.player.setSneaking(true);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        craft.bench.player.inventory().mainHand(), craft.bench.world.blockAt(0, 60, 2), null, null, null, null));
    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isEqualTo(20);
    assertThat(craft.bench.count(Id.minecraft("gold_ingot"))).isEqualTo(64);
    assertThat(craft.bench.count(Id.minecraft("raw_gold"))).isZero();
  }

  @Test
  void aMagmaBlockSmeltsSixteenAtTheFirstLevel() {
    craft.ability(AbilitySlot.THIRD, 1, FieldSmelter.class);

    smeltOn("magma_block");

    assertThat(craft.bench.count(Id.minecraft("iron_ingot"))).isEqualTo(16);
    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isEqualTo(4);
  }

  @Test
  void theTopLevelSmeltsAnEntireLoad() {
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
