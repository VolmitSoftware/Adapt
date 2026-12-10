package art.arcane.adapt.engine.item;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.AnnotatedHandlers;
import art.arcane.adapt.platform.event.block.FurnaceBurnEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryDragEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A drag spreads the cursor stack over several slots in one packet, so it reaches a furnace or brewing stand without
 * a click. Each drag must meet the same refusal as a click into the same slots, and an Adapt item on a fuel material
 * must not burn however it reached the fuel slot.
 */
class AdaptItemDragGuardTest {
  private static final int FURNACE_TOP = 3;
  private static final int FURNACE_INPUT = 0;
  private static final int FURNACE_FUEL = 1;
  private static final int BREWING_TOP = 5;
  private static final int WORKBENCH_TOP = 10;
  private static final Set<InventoryKind> FURNACES = Set.of(InventoryKind.FURNACE, InventoryKind.SMOKER,
      InventoryKind.BLAST_FURNACE);

  @TempDir
  static Path data;

  private static TestPlatform platform;
  private static TestAdapt adapt;
  private static FakePlayer player;
  private static BlockRef furnace;

  @BeforeAll
  static void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, new BuiltinAddon());
    adapt.awaitTicks(adapt.core().getAdaptServer().getSkillRegistry()::isRecipeRegistrationReady, 10_000L);
    player = platform.player("Drag", 0.5D, 64D, 0.5D);
    platform.world().set(8, 63, 0, "furnace");
    furnace = platform.world().blockAt(8, 63, 0);
  }

  @AfterAll
  static void stop() {
    adapt.close();
  }

  @Test
  void dragOfAFuelBasedAdaptItemOverFurnaceSlotsIsRefusedLikeTheClick() {
    ItemRef chalk = adaptItem(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 2);
    for (InventoryKind view : FURNACES) {
      assertThat(adapt.post(place(view, FURNACE_FUEL, SlotKind.FUEL, chalk.copy())).isCancelled()).as(view + " fuel click")
          .isTrue();
      assertThat(adapt.post(drag(view, FURNACE_TOP, Set.of(FURNACE_INPUT, FURNACE_FUEL), chalk)).isCancelled())
          .as(view + " drag over input and fuel").isTrue();
      assertThat(adapt.post(drag(view, FURNACE_TOP, Set.of(FURNACE_FUEL, FURNACE_TOP + 9), chalk)).isCancelled())
          .as(view + " drag over fuel and the player's inventory").isTrue();
    }
  }

  @Test
  void dragOfAnAdaptPotionOverBrewingBottleSlotsIsRefusedLikeTheClick() {
    ItemRef splash = adaptItem(BrewingDeclarations.MIXED_SPLASH.create(1), 3);
    assertThat(adapt.post(place(InventoryKind.BREWING, 0, SlotKind.CRAFTING, splash.copy())).isCancelled()).isTrue();
    assertThat(adapt.post(drag(InventoryKind.BREWING, BREWING_TOP, Set.of(0, 1, 2), splash)).isCancelled()).isTrue();
  }

  @Test
  void dragsThatOnlyTouchThePlayerInventoryOrCarryPlainStacksPass() {
    ItemRef chalk = adaptItem(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 2);
    assertThat(adapt.post(drag(InventoryKind.FURNACE, FURNACE_TOP, Set.of(FURNACE_TOP, FURNACE_TOP + 1), chalk))
        .isCancelled()).isFalse();
    assertThat(adapt.post(drag(InventoryKind.FURNACE, FURNACE_TOP, Set.of(FURNACE_INPUT, FURNACE_FUEL),
        new FakeItem(Id.minecraft("stick"), 2))).isCancelled()).isFalse();
    assertThat(adapt.post(drag(InventoryKind.CHEST, 27, Set.of(0, 1), chalk)).isCancelled()).isFalse();
  }

  @Test
  void craftingGridDragPassesLikeTheClickAndTheGridYieldsNoVanillaResult() {
    ItemRef chalk = adaptItem(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 2);
    assertThat(adapt.post(place(InventoryKind.WORKBENCH, 1, SlotKind.CRAFTING, chalk.copy())).isCancelled()).isFalse();
    assertThat(adapt.post(drag(InventoryKind.WORKBENCH, WORKBENCH_TOP, Set.of(1, 2), chalk)).isCancelled()).isFalse();

    List<ItemRef> grid = new ArrayList<>(List.of(chalk.copy(), chalk.copy()));
    for (int slot = grid.size(); slot < WORKBENCH_TOP - 1; slot++) {
      grid.add(FakeItem.empty());
    }
    PrepareItemCraftEvent prepared = adapt.post(new PrepareItemCraftEvent(player, grid, Id.minecraft("stick"),
        CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.of("stick")));
    assertThat(prepared.result().isEmpty()).isTrue();
  }

  @Test
  void everyAdaptItemIsRefusedByADragExactlyWhereTheSameClickIsRefused() {
    List<Throwable> failures = new ArrayList<>();
    AdaptEventBus guardOnly = new AdaptEventBus((Object owner, AdaptEvent event, Throwable error) -> failures.add(error));
    AnnotatedHandlers.register(guardOnly, new AdaptItemGuard());
    List<String> wrong = new ArrayList<>();
    for (ItemRef item : everyAdaptItem()) {
      for (InventoryKind view : InventoryKind.values()) {
        InventoryClickEvent click = guardOnly.post(place(view, 0, SlotKind.CONTAINER, item.copy()));
        InventoryDragEvent drag = guardOnly.post(drag(view, FURNACE_TOP, Set.of(0, 1), item));
        if (click.isCancelled() != drag.isCancelled()) {
          wrong.add(AdaptItems.of(item).id() + " / " + view + (drag.isCancelled() ? " drag refused" : " drag went through"));
        }
      }
    }
    assertThat(failures).isEmpty();
    assertThat(wrong).isEmpty();
  }

  @Test
  void anAdaptItemOnAFuelMaterialNeverBurnsWhileThePlainFuelDoes() {
    ItemRef chalk = adaptItem(ChalkWandItem.create(ChalkWandItem.Mode.LINE), 1);
    ItemRef omni = adaptItem(new OmniTool().build(FakeItem.of("wooden_pickaxe"), FakeItem.of("wooden_axe")), 1);
    assertThat(omni.type()).isEqualTo(Id.minecraft("wooden_pickaxe"));

    assertThat(adapt.post(new FurnaceBurnEvent(furnace, chalk, 100)).isCancelled()).as("chalk wand").isTrue();
    assertThat(adapt.post(new FurnaceBurnEvent(furnace, omni, 200)).isCancelled()).as("wooden omni tool").isTrue();
    assertThat(adapt.post(new FurnaceBurnEvent(furnace, FakeItem.of("stick"), 100)).isCancelled()).as("stick").isFalse();
    assertThat(adapt.post(new FurnaceBurnEvent(furnace, FakeItem.of("wooden_pickaxe"), 200)).isCancelled())
        .as("wooden pickaxe").isFalse();
  }

  @Test
  void everyAdaptItemBurnsOnlyWhenItsDefinitionAllowsTheFurnace() {
    List<String> wrong = new ArrayList<>();
    for (ItemRef item : everyAdaptItem()) {
      CustomItem.Definition<?> definition = AdaptItems.of(item);
      boolean burned = !adapt.post(new FurnaceBurnEvent(furnace, item.copy(), 100)).isCancelled();
      if (burned != definition.allows(item, VanillaUse.FURNACE)) {
        wrong.add(definition.id() + (burned ? " burned" : " was kept although declared"));
      }
    }
    assertThat(wrong).isEmpty();
  }

  /** One recognised stack of every item the guard knows that its definition can build on its own. */
  private static List<ItemRef> everyAdaptItem() {
    List<ItemRef> items = new ArrayList<>();
    for (CustomItem.Definition<?> definition : AdaptItems.items()) {
      ItemRef stack = definition.create(1);
      if (AdaptItems.of(stack) == definition) {
        items.add(stack);
      }
    }
    assertThat(items).extracting((ItemRef item) -> AdaptItems.of(item).id())
        .contains(Id.adapt("chalk"), Id.adapt("mixed_splash"), Id.adapt("omni_tool"));
    return items;
  }

  private static ItemRef adaptItem(ItemRef stack, int amount) {
    ItemRef sized = stack.copyWithAmount(amount);
    assertThat(AdaptItems.of(sized)).as(stack.type().toString()).isNotNull();
    return sized;
  }

  /** The cursor stack put into a top slot, with the slot type Paper reports for that raw slot. */
  private static InventoryClickEvent place(InventoryKind view, int rawSlot, SlotKind kind, ItemRef cursor) {
    return new InventoryClickEvent(player, view, view, rawSlot, rawSlot, kind, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1,
        FakeItem.empty(), cursor);
  }

  /** The cursor stack spread over {@code rawSlots}, with nothing left on the cursor. */
  private static InventoryDragEvent drag(InventoryKind view, int topSize, Set<Integer> rawSlots, ItemRef cursor) {
    return new InventoryDragEvent(player, view, topSize, rawSlots, cursor.copy(), null);
  }
}
