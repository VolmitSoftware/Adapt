package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CraftingMasteriesTest {
  private static final Id RAW_IRON = Id.minecraft("raw_iron");
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> crafting;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.recipes().serverRecipe(new EngineRecipeView(STICK, RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        List.of(RecipeChoice.ofTypes(List.of(PLANKS)), RecipeChoice.ofTypes(List.of(PLANKS))), new FakeItem(STICK, 4)));
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    profile = adapt.join(player);
    adapt.awaitTicks(adapt.core().getAdaptServer().getSkillRegistry()::isRecipeRegistrationReady, 10_000L);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    crafting = registry.getSkill("crafting");
    PlayerSkillLine line = profile.getData().getSkillLine("crafting");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), crafting)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void craftingDeclaresTwoMasteriesOverSixAdaptationsAndACapstone() {
    assertThat(crafting.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(ProductionLine.ID, FieldKit.ID);
    assertThat(crafting.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(mastery.members()).allMatch((Id member) -> crafting.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(crafting.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum()).isEqualTo(6);
    assertThat(Masteries.perk(crafting, Masteries.group(crafting, ProductionLine.ID))).contains("3 touching furnaces");
    assertThat(Masteries.perk(crafting, Masteries.group(crafting, FieldKit.ID))).contains("backpack");
    assertThat(Masteries.capstoneText(crafting)).contains("16 blocks");
  }

  @Test
  void productionLineSplitsAShiftClickedStackAcrossThreeTouchingFurnaces() {
    buy(ProductionLine.ID);
    List<InventoryRef> furnaces = furnaces(4);

    load(furnaces.getFirst(), new FakeItem(RAW_IRON, 64));

    assertThat(amounts(furnaces, 0)).containsExactly(22, 21, 21, 0);
  }

  @Test
  void aShiftClickedStackStaysInTheOpenFurnaceWithoutProductionLine() {
    List<InventoryRef> furnaces = furnaces(3);

    load(furnaces.getFirst(), new FakeItem(RAW_IRON, 64));

    assertThat(amounts(furnaces, 0)).containsExactly(64, 0, 0);
  }

  @Test
  void productionLineOnlySplitsWhatTheClickAddedAndSkipsAFurnaceHoldingSomethingElse() {
    buy(ProductionLine.ID);
    List<InventoryRef> furnaces = furnaces(3);
    furnaces.getFirst().setItem(0, new FakeItem(RAW_IRON, 10));
    furnaces.get(2).setItem(0, new FakeItem(Id.minecraft("raw_gold"), 5));

    load(furnaces.getFirst(), new FakeItem(RAW_IRON, 30));

    assertThat(amounts(furnaces, 0)).containsExactly(25, 15, 5);
  }

  @Test
  void fieldKitCraftsIntoTheBackpackWhenTheInventoryIsFull() {
    buy(FieldKit.ID);
    fill();
    InventoryRef grid = table(new FakeItem(PLANKS, 3), new FakeItem(PLANKS, 3));

    CraftItemEvent craft = shiftCraft(grid);

    assertThat(craft.isCancelled()).isTrue();
    assertThat(grid.item(1).isEmpty()).isTrue();
    assertThat(grid.item(2).isEmpty()).isTrue();
    assertThat(packed(STICK)).isEqualTo(12);
  }

  @Test
  void aFullInventoryCraftsNothingIntoTheBackpackWithoutFieldKit() {
    fill();
    InventoryRef grid = table(new FakeItem(PLANKS, 3), new FakeItem(PLANKS, 3));

    CraftItemEvent craft = shiftCraft(grid);

    assertThat(craft.isCancelled()).isFalse();
    assertThat(grid.item(1).amount()).isEqualTo(3);
    assertThat(packed(STICK)).isZero();
  }

  @Test
  void fieldKitLeavesACraftTheInventoryHasRoomForToTheTable() {
    buy(FieldKit.ID);
    fill();
    player.inventory().clear(20);
    InventoryRef grid = table(new FakeItem(PLANKS, 3), new FakeItem(PLANKS, 3));

    CraftItemEvent craft = shiftCraft(grid);

    assertThat(craft.isCancelled()).isFalse();
    assertThat(grid.item(1).amount()).isEqualTo(3);
    assertThat(packed(STICK)).isZero();
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndWorkshopReachesSixteenBlocks() {
    InventoryRef far = chest(12, new FakeItem(PLANKS, 10));
    assertThat(Masteries.buyCapstone(profile.getData(), crafting)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    recipeBookClick();
    assertThat(far.item(0).amount()).isEqualTo(10);

    buy(ProductionLine.ID);
    buy(FieldKit.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), crafting)).isEqualTo(Masteries.Purchase.BOUGHT);
    recipeBookClick();

    assertThat(far.item(0).amount()).isEqualTo(8);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), crafting, Masteries.group(crafting, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  /** {@code count} furnaces in a row from x 2, each with its own input, fuel and result slots. */
  private List<InventoryRef> furnaces(int count) {
    List<InventoryRef> furnaces = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      platform.world().set(2 + i, 61, 0, "furnace");
      FakeContainer slots = new FakeContainer(3);
      platform.world().blockInventory(new BlockPos(2 + i, 61, 0), slots);
      furnaces.add(slots);
    }
    return furnaces;
  }

  /** A shift-click of {@code stack} into the open furnace, then vanilla's move into its input slot. */
  private void load(InventoryRef furnace, ItemRef stack) {
    player.openContainer(platform.world().blockAt(2, 61, 0));
    player.openMenu(furnace, new Loc(platform.world(), 2, 61, 0));
    adapt.post(new InventoryClickEvent(player, InventoryKind.FURNACE, InventoryKind.PLAYER, 9, 12, SlotKind.CONTAINER,
        ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, stack, FakeItem.empty()));
    ItemRef held = furnace.item(0);
    furnace.setItem(0, new FakeItem(stack.type(), stack.amount() + (held.isEmpty() ? 0 : held.amount())));
    platform.scheduler().advance(2);
  }

  private static List<Integer> amounts(List<InventoryRef> furnaces, int slot) {
    return furnaces.stream().map((InventoryRef furnace) -> furnace.item(slot).isEmpty() ? 0 : furnace.item(slot).amount()).toList();
  }

  /** Every storage slot taken, a slot-mode Backpack on the first hotbar slot. */
  private void fill() {
    player.inventory().setItem(0, BackpackItem.create(BackpackItem.Data.of("pack", BackpackItem.Mode.SLOTS, 9, 0)));
    for (int slot = 1; slot < 36; slot++) {
      player.inventory().setItem(slot, new FakeItem(DIRT, 64));
    }
  }

  private InventoryRef table(ItemRef... cells) {
    FakeContainer table = new FakeContainer(10);
    for (int cell = 0; cell < cells.length; cell++) {
      table.setItem(cell + 1, cells[cell]);
    }
    table.setItem(0, new FakeItem(STICK, 4));
    player.openMenu(table, new Loc(platform.world(), 0, 61, 1));
    adapt.post(new InventoryOpenEvent(player, InventoryKind.WORKBENCH, table, null, null));
    return table;
  }

  private CraftItemEvent shiftCraft(InventoryRef grid) {
    List<ItemRef> matrix = List.of(grid.item(1).copy(), grid.item(2).copy(), FakeItem.empty(), FakeItem.empty(),
        FakeItem.empty(), FakeItem.empty(), FakeItem.empty(), FakeItem.empty(), FakeItem.empty());
    return adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.SHIFT_LEFT,
        InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, new FakeItem(STICK, 4), FakeItem.empty(), STICK,
        CraftItemEvent.RecipeKind.SHAPELESS, matrix));
  }

  private int packed(Id type) {
    int total = 0;
    for (ItemRef stored : BackpackItem.readContents(player.inventory().item(0))) {
      if (stored != null && stored.type().equals(type)) {
        total += stored.amount();
      }
    }
    return total;
  }

  private InventoryRef chest(int x, ItemRef stack) {
    platform.world().set(x, 61, 0, "chest");
    InventoryRef chest = platform.world().blockAt(x, 61, 0).container();
    chest.setItem(0, stack);
    return chest;
  }

  private void recipeBookClick() {
    FakeContainer table = new FakeContainer(10);
    player.openMenu(table, new Loc(platform.world(), 0, 61, 1));
    adapt.post(new InventoryOpenEvent(player, InventoryKind.WORKBENCH, table, null, null));
    adapt.post(new PlayerRecipeBookClickEvent(player, STICK, false));
  }
}
