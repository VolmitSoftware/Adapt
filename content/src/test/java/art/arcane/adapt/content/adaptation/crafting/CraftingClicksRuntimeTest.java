package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.block.FurnaceSmeltEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CraftingClicksRuntimeTest {
  private static final Id PICKAXE = Id.minecraft("diamond_pickaxe");
  private static final Id KELP = Id.minecraft("dried_kelp");
  private static final Id KELP_BLOCK = Id.minecraft("dried_kelp_block");
  private static final Id BEEF = Id.minecraft("cooked_beef");
  private static final int TRIES = 60;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.items().edible("dried_kelp").edible("cooked_beef").conflicting(Id.minecraft("fortune"), Id.minecraft("silk_touch"));
    platform.recipes().serverRecipe(new EngineRecipeView(KELP, RecipeView.Kind.SHAPELESS, List.of(), Map.of(),
        List.of(RecipeChoice.ofTypes(List.of(KELP_BLOCK))), new FakeItem(KELP, 9)));
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillCrafting.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    adapt.awaitTicks(registry::isRecipeRegistrationReady, 10_000L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void masterworkNeverRollsOnAClickThatTakesNothing() {
    learn(CraftingMasterwork.class, 5);
    ItemRef shown = FakeItem.tool("diamond_pickaxe", 1561);

    for (int click = 0; click < TRIES; click++) {
      CraftItemEvent e = adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
          InventoryAction.NOTHING, -1, shown, FakeItem.of("stick"), PICKAXE, CraftItemEvent.RecipeKind.SHAPED, List.of()));
      assertThat(e.currentItem()).isSameAs(shown);
    }
  }

  @Test
  void aForgedPieceIsNeverForgedAgain() {
    learn(CraftingMasterwork.class, 5);
    ItemRef forged = FakeItem.tool("diamond_pickaxe", 1561);
    forged.data().set(CraftingMasterwork.MASTERWORK_KEY, (byte) 1);

    for (int click = 0; click < TRIES; click++) {
      CraftItemEvent e = adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
          InventoryAction.PICKUP_ALL, -1, forged, FakeItem.empty(), PICKAXE, CraftItemEvent.RecipeKind.SHAPED, List.of()));
      assertThat(e.currentItem()).isSameAs(forged);
    }
  }

  @Test
  void tinkererKeepsTheFirstOfTwoConflictingEnchantments() {
    learn(CraftingTinkerer.class, 5);
    List<ItemRef> matrix = List.of(FakeItem.tool("diamond_pickaxe", 1561).enchant("fortune", 3),
        FakeItem.tool("diamond_pickaxe", 1561).enchant("silk_touch", 1));

    CraftItemEvent e = adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.tool("diamond_pickaxe", 1561), FakeItem.empty(), Id.minecraft("repair_item"),
        CraftItemEvent.RecipeKind.SHAPELESS, matrix));

    assertThat(e.currentItem().enchantments()).containsEntry(Id.minecraft("fortune"), 3)
        .doesNotContainKey(Id.minecraft("silk_touch"));
  }

  @Test
  void tinkerersResultPreviewShowsTheEnchantmentsItKeeps() {
    learn(CraftingTinkerer.class, 5);
    List<ItemRef> matrix = List.of(FakeItem.tool("diamond_pickaxe", 1561).enchant("fortune", 3),
        FakeItem.tool("diamond_pickaxe", 1561).enchant("efficiency", 2));

    PrepareItemCraftEvent e = adapt.post(new PrepareItemCraftEvent(player, matrix, Id.minecraft("repair_item"),
        CraftItemEvent.RecipeKind.SHAPELESS, true, FakeItem.tool("diamond_pickaxe", 1561)));

    assertThat(e.result().enchantments()).containsEntry(Id.minecraft("fortune"), 3)
        .containsEntry(Id.minecraft("efficiency"), 2);
  }

  @Test
  void takingAPreviewedTinkerResultKeepsOnlyWhatTheCraftKeeps() {
    learn(CraftingTinkerer.class, 1);
    List<ItemRef> matrix = List.of(FakeItem.tool("diamond_pickaxe", 1561).enchant("fortune", 3),
        FakeItem.tool("diamond_pickaxe", 1561).enchant("efficiency", 2));
    int lost = 0;
    for (int craft = 0; craft < TRIES; craft++) {
      ItemRef preview = adapt.post(new PrepareItemCraftEvent(player, matrix, Id.minecraft("repair_item"),
          CraftItemEvent.RecipeKind.SHAPELESS, true, FakeItem.tool("diamond_pickaxe", 1561))).result();
      CraftItemEvent e = adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
          InventoryAction.PICKUP_ALL, -1, preview, FakeItem.empty(), Id.minecraft("repair_item"),
          CraftItemEvent.RecipeKind.SHAPELESS, matrix));
      int kept = e.currentItem().enchantments().size();
      assertThat(kept).isBetween(1, 2);
      lost += kept == 1 ? 1 : 0;
    }

    assertThat(lost).isPositive();
  }

  @Test
  void aPortableTableStillCoolingDownSaysSo() {
    learn(CraftingStations.class, 1);
    ItemRef table = FakeItem.of("crafting_table");
    player.holding(table);
    player.setCooldown(table.type(), 40);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, table, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Not ready"));
  }

  @Test
  void aPortableTableOpensFromAClickPaperPostsOnADeniedBlock() {
    learn(CraftingStations.class, 1);
    player.holding(FakeItem.of("crafting_table"));

    adapt.post(Clicks.onDeniedBlock(player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(player.openStation()).isNotNull();
  }

  @Test
  void aPortableTableStaysShutWhenTheItemUseIsDenied() {
    learn(CraftingStations.class, 1);
    player.holding(FakeItem.of("crafting_table"));

    adapt.post(Clicks.onDeniedBlock(player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(player.openStation()).isNull();
  }

  @Test
  void aPortableTableTooHungryToOpenSaysSo() {
    learn(CraftingStations.class, 1);
    ItemRef table = FakeItem.of("crafting_table");
    player.holding(table);
    player.setFoodLevel(0);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, table, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void provisionerAddsNoPortionsWhenABlockIsUnpackedBackIntoItsFood() {
    learn(CraftingProvisioner.class, 5);

    for (int craft = 0; craft < TRIES; craft++) {
      adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
          new FakeItem(KELP, 9), FakeItem.empty(), KELP, CraftItemEvent.RecipeKind.SHAPELESS, List.of(new FakeItem(KELP_BLOCK, 1))));
      adapt.post(new ItemCraftedEvent(player, new FakeItem(KELP, 9), KELP));
      platform.scheduler().advance(2);
    }

    assertThat(count(KELP)).isZero();
  }

  @Test
  void provisionerNeverGrowsASmeltPastTheRoomInTheOutputSlot() {
    learn(CraftingProvisioner.class, 5);
    BlockRef smoker = platform.world().blockAt(2, 61, 2);
    FakeInventory slots = new FakeInventory();
    slots.setItem(2, new FakeItem(BEEF, 62));
    platform.world().blockInventory(smoker.pos(), slots);

    for (int smelt = 0; smelt < TRIES; smelt++) {
      FurnaceSmeltEvent e = adapt.post(new FurnaceSmeltEvent(smoker, FakeItem.of("beef"), new FakeItem(BEEF, 1)));
      assertThat(e.result().amount()).isLessThanOrEqualTo(2);
    }
  }

  @Test
  void milestoneStatsCountOnlyClicksThatCraft() {
    learn(CraftingReconstruction.class, 1);
    learn(CraftingSkulls.class, 1);

    for (Id recipe : List.of(Id.adapt("reconstruction-iron-ore"), Id.adapt("crafting-skeletonskull"))) {
      adapt.post(new CraftItemEvent(player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT, InventoryAction.NOTHING, -1,
          FakeItem.of("stone"), FakeItem.of("stick"), recipe, CraftItemEvent.RecipeKind.SHAPED, List.of()));
    }
    platform.scheduler().advance(2);

    assertThat(profile.getData().getStat("crafting.reconstruction.ores-reconstructed")).isZero();
    assertThat(profile.getData().getStat("crafting.skulls.skulls-crafted")).isZero();
  }

  private <T extends Adaptation<?>> void learn(Class<T> type, int level) {
    Adaptation<?> adaptation = registry.getSkill("crafting").getAdaptations().stream().filter(type::isInstance).findFirst()
        .orElseThrow();
    profile.getData().getSkillLine("crafting").setAdaptation(adaptation, level);
  }

  private int count(Id type) {
    int total = 0;
    for (int slot = 0; slot < 36; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        total += item.amount();
      }
    }
    return total;
  }
}
