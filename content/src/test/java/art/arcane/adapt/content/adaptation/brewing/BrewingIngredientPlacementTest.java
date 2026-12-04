package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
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

import static org.assertj.core.api.Assertions.assertThat;

/** A custom brew's ingredient goes into a stand by shift-click and right-click as well as by left-click. */
class BrewingIngredientPlacementTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id SWIFTNESS = Id.minecraft("swiftness");
  private static final Id AMETHYST = Id.minecraft("amethyst_shard");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private BlockRef standBlock;
  private FakeBrewingStand stand;
  private BrewingRecipe recipe;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().potion(SWIFTNESS, EffectInstance.of(SPEED, 3_600, 0));
    platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    player = platform.player("Brewer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillBrewing.class));
    AdaptPlayer profile = adapt.join(player);
    BrewingHaste haste = adapt.core().getAdaptServer().getSkillRegistry().getSkill("brewing").getAdaptations().stream()
        .filter(BrewingHaste.class::isInstance).map(BrewingHaste.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("brewing").setAdaptation(haste, 1);
    recipe = haste.getBrewingRecipes().getFirst();
    standBlock = platform.world().set(0, 60, 0, "brewing_stand").blockAt(0, 60, 0);
    stand = (FakeBrewingStand) standBlock.brewingStand().orElseThrow();
    stand.setBottle(0, recipe.basePotion().copy());
    FakeItem fuel = FakeItem.of("blaze_powder");
    fuel.setAmount(2);
    stand.setFuel(fuel);
    player.openContainer(standBlock);
    platform.scheduler().advance(1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aShiftClickedIngredientGoesInAndBrews() {
    FakeItem shards = FakeItem.of("amethyst_shard");
    shards.setAmount(3);
    player.inventory().setItem(5, shards);

    InventoryClickEvent click = adapt.post(new InventoryClickEvent(player, InventoryKind.BREWING, InventoryKind.PLAYER, 5,
        9, SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, shards,
        FakeItem.empty()));
    platform.scheduler().advance(recipe.brewingTicks() + 5);

    assertThat(click.isCancelled()).isTrue();
    assertThat(player.inventory().item(5).isEmpty()).isTrue();
    assertThat(stand.bottle(0).isSimilar(recipe.result())).isTrue();
  }

  @Test
  void aRightClickPutsInOneIngredientFromTheCursor() {
    FakeItem shards = FakeItem.of("amethyst_shard");
    shards.setAmount(3);
    player.inventory().setCursor(shards);

    adapt.post(new InventoryClickEvent(player, InventoryKind.BREWING, InventoryKind.BREWING, 3, 3, SlotKind.CONTAINER,
        ClickKind.RIGHT, InventoryAction.PLACE_ONE, -1, FakeItem.empty(), shards));
    platform.scheduler().advance(1);

    ItemRef placed = stand.ingredient();
    assertThat(placed.type()).isEqualTo(AMETHYST);
    assertThat(placed.amount()).isEqualTo(1);
    assertThat(player.inventory().cursor().amount()).isEqualTo(2);
  }

  @Test
  void aShiftClickedItemNoRecipeUsesIsLeftToTheGame() {
    FakeItem dirt = FakeItem.of("dirt");
    player.inventory().setItem(5, dirt);

    InventoryClickEvent click = adapt.post(new InventoryClickEvent(player, InventoryKind.BREWING, InventoryKind.PLAYER, 5,
        9, SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, dirt,
        FakeItem.empty()));
    platform.scheduler().advance(1);

    assertThat(click.isCancelled()).isFalse();
    assertThat(stand.ingredient().isEmpty()).isTrue();
  }
}
