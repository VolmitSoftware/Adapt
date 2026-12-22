package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Pickaxe, first ability: Grid Smelter smelts raw ore in the grid for coal. */
class GridSmelterTest {
  private static final Id RAW_IRON = Id.minecraft("raw_iron");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theSmeltRecipesAreRegistered() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);

    assertThat(craft.bench.platform.recipes().registered()).contains(GridSmelter.key(RAW_IRON));
  }

  @Test
  void twelveSmeltsBurnOneCoalAtTheFirstLevel() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal", 2));

    for (int smelt = 0; smelt < 12; smelt++) {
      smelt();
    }

    assertThat(craft.bench.count(Id.minecraft("coal"))).isEqualTo(1);
  }

  @Test
  void withNoCoalTheGridDoesNotSmelt() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);

    assertThat(smelt().isCancelled()).isTrue();
    assertThat(craft.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Needs coal or charcoal"));
  }

  @Test
  void aBatchThatCoalCannotPayForIsRefused() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal", 1));

    CraftItemEvent batch = craft.shiftCraft(CraftingBench.item("iron_ingot"), GridSmelter.key(RAW_IRON),
        CraftingBench.item("raw_iron", 64));

    assertThat(batch.isCancelled()).isTrue();
    assertThat(craft.bench.count(Id.minecraft("coal"))).isEqualTo(1);
  }

  @Test
  void controlDroppingAStackCannotSmeltAnEntireGridForOneCoal() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal"));

    CraftItemEvent batch = craft.craft(ClickKind.CONTROL_DROP, InventoryAction.DROP_ALL_SLOT,
        CraftingBench.item("iron_ingot"), GridSmelter.key(RAW_IRON), CraftingBench.item("raw_iron", 64));

    assertThat(batch.isCancelled()).isTrue();
    assertThat(craft.bench.count(Id.minecraft("coal"))).isOne();
  }

  @Test
  void aBatchBurnsTheCoalItNeedsUpFront() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal", 9));

    CraftItemEvent batch = craft.shiftCraft(CraftingBench.item("iron_ingot"), GridSmelter.key(RAW_IRON),
        CraftingBench.item("raw_iron", 64));

    assertThat(batch.isCancelled()).isFalse();
    assertThat(craft.bench.count(Id.minecraft("coal"))).isEqualTo(3);
  }

  @Test
  void aCancelledSmeltReturnsItsFuelWithoutGrantingFreeSmelts() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("charcoal"));

    smelt().setCancelled(true);
    craft.bench.advance(1);

    assertThat(craft.bench.count(Id.minecraft("charcoal"))).isOne();
    craft.bench.player.inventory().removeItem(Id.minecraft("charcoal"), 1);
    assertThat(smelt().isCancelled()).isTrue();
  }

  @Test
  void aSecondSmeltThatAlreadyUsedTheFuelKeepsOnlyTheRemainingCredit() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal"));

    smelt().setCancelled(true);
    craft.complete(smelt());

    assertThat(craft.bench.count(Id.minecraft("coal"))).isZero();
    for (int i = 1; i < 12; i++) {
      assertThat(craft.complete(smelt()).isCancelled()).isFalse();
    }
    assertThat(smelt().isCancelled()).isTrue();
  }

  @Test
  void cancellingBothClicksThatSharedOneCoalReturnsOnlyThatCoal() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal"));

    smelt().setCancelled(true);
    smelt().setCancelled(true);
    craft.bench.advance(1);

    assertThat(craft.bench.count(Id.minecraft("coal"))).isOne();
    craft.bench.player.inventory().removeItem(Id.minecraft("coal"), 1);
    assertThat(smelt().isCancelled()).isTrue();
  }

  @Test
  void paidSmeltsOutlastTheQuitSweep() {
    craft.ability(AbilitySlot.FIRST, 1, GridSmelter.class);
    craft.bench.player.inventory().addItem(CraftingBench.item("coal", 1));
    smelt();

    PlayerStateRegistry.clearPlayer(craft.bench.player.uuid());

    for (int smelt = 1; smelt < 12; smelt++) {
      assertThat(smelt().isCancelled()).isFalse();
    }
    assertThat(smelt().isCancelled()).isTrue();
  }

  private CraftItemEvent smelt() {
    return craft.craft(CraftingBench.item("iron_ingot"), GridSmelter.key(RAW_IRON), CraftingBench.item("raw_iron"));
  }
}
