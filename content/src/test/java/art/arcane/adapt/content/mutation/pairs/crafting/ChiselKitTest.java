package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.adaptation.pickaxe.ChiselOdds;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Pickaxe, third ability: Chisel Kit makes a chisel that chips ore. */
class ChiselKitTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillPickaxes.class, "pickaxe");
    craft.bench.world.set(0, 61, 2, "iron_ore");
    ChiselOdds.breakChance(0D);
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anExhaustedOreCostsNoMoreUsesAndGivesNothingMore() {
    ChiselKit kit = craft.ability(AbilitySlot.THIRD, 1, ChiselKit.class);
    PairCooldowns.set(kit, 0L);
    kit.getConfig().dropChance = 1D;
    craft.learn("pickaxe", "pickaxe/chisel", 1, PickaxeChisel.class);
    chisel(kit.chisel(8));
    chisel(craft.bench.player.inventory().mainHand());
    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isOne();
    assertThat(craft.bench.player.inventory().mainHand().lore()).anyMatch(line -> line.contains("[7]"));
  }

  @Test
  void aChiselChipsOreAndSpendsAUse() {
    ChiselKit kit = craft.ability(AbilitySlot.THIRD, 1, ChiselKit.class);
    kit.getConfig().dropChance = 1D;
    craft.learn("pickaxe", "pickaxe/chisel", 1, PickaxeChisel.class);

    chisel(kit.chisel(8));

    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isEqualTo(1);
    assertThat(craft.bench.player.inventory().mainHand().lore()).anyMatch((String line) -> line.contains("[7]"));
  }

  @Test
  void aChiselCracksTheOreAsOreChiselDoes() {
    ChiselKit kit = craft.ability(AbilitySlot.THIRD, 1, ChiselKit.class);
    kit.getConfig().dropChance = 0D;
    craft.learn("pickaxe", "pickaxe/chisel", 1, PickaxeChisel.class);
    ChiselOdds.breakChance(1D);

    chisel(kit.chisel(8));

    assertThat(craft.bench.world.blockAt(0, 61, 2).type()).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void theTopLevelChiselLastsTwentyFourUses() {
    craft.ability(AbilitySlot.THIRD, 3, ChiselKit.class);

    ItemRef made = craft.prepare(CraftingBench.item("flint"), ChiselKit.RECIPE).result();

    assertThat(made.lore()).anyMatch((String line) -> line.contains("[24]"));
  }

  @Test
  void plainFlintChipsNothing() {
    ChiselKit kit = craft.ability(AbilitySlot.THIRD, 3, ChiselKit.class);
    kit.getConfig().dropChance = 1D;
    craft.learn("pickaxe", "pickaxe/chisel", 1, PickaxeChisel.class);

    chisel(CraftingBench.item("flint"));

    assertThat(craft.bench.count(Id.minecraft("raw_iron"))).isZero();
  }

  private void chisel(ItemRef held) {
    craft.bench.player.holding(held);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        held, craft.bench.world.blockAt(0, 61, 2), null, null, null, null));
  }
}
