package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Crafting, third ability: Borrowed Makings crafts gear on credit and binds it until repaid. */
class BorrowedMakingsTest {
  private static final Id PICKAXE = Id.minecraft("diamond_pickaxe");
  private static final Id BREAD = Id.minecraft("bread");
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final Id STICK = Id.minecraft("stick");
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;
  private BorrowedMakings makings;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillCrafting.class));
    bench.platform.items().durability("diamond_pickaxe", 1561);
    bench.platform.recipes().serverRecipe(new EngineRecipeView(PICKAXE, RecipeView.Kind.SHAPED,
        List.of("DDD", " S ", " S "), Map.of('D', RecipeChoice.ofTypes(List.of(DIAMOND)), 'S', RecipeChoice.ofTypes(List.of(STICK))),
        List.of(), FakeItem.tool("diamond_pickaxe", 1561)));
    bench.platform.recipes().serverRecipe(new EngineRecipeView(BREAD, RecipeView.Kind.SHAPED, List.of("WWW"),
        Map.of('W', RecipeChoice.ofTypes(List.of(WHEAT))), List.of(), new FakeItem(BREAD, 1)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "crafting", AbilitySlot.THIRD, level);
    makings = bench.handler("chronos", "crafting", AbilitySlot.THIRD, BorrowedMakings.class);
  }

  private void carry(int slot, Id type, int amount) {
    bench.player.inventory().setItem(slot, new FakeItem(type, amount));
  }

  private void click(Id recipe) {
    bench.adapt.post(new PlayerRecipeBookClickEvent(bench.player, recipe, true));
  }

  private ItemRef piece() {
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(PICKAXE)) {
        return item;
      }
    }
    return null;
  }

  /** Two diamonds and two sticks: the pickaxe misses one diamond. */
  private void borrowOneDiamond() {
    carry(10, DIAMOND, 2);
    carry(11, STICK, 2);
    click(PICKAXE);
  }

  @Test
  void missingIngredientsWithinTheCapAreBorrowed() {
    learn(1);
    List<AdaptEffectEvent> cues = new ArrayList<>();
    bench.adapt.bus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && BorrowedMakings.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });

    borrowOneDiamond();

    ItemRef piece = piece();
    assertThat(piece).isNotNull();
    assertThat(BorrowedMakings.bound(piece)).isTrue();
    assertThat(Forging.craftedBy(piece, bench.player)).isTrue();
    assertThat(bench.count(DIAMOND)).isZero();
    assertThat(bench.count(STICK)).isZero();
    assertThat(makings.debt(bench.player).owed()).singleElement()
        .satisfies((BorrowedDebt.Owed owed) -> assertThat(owed.count()).isEqualTo(1));
    assertThat(cues).hasSize(1);
  }

  @Test
  void aGapPastTheLevelsCapBorrowsNothing() {
    learn(1);
    carry(10, DIAMOND, 2);
    click(PICKAXE);

    assertThat(piece()).isNull();
    assertThat(bench.count(DIAMOND)).isEqualTo(2);
    assertThat(makings.debt(bench.player)).isNull();
  }

  @Test
  void aHigherLevelBorrowsMoreKinds() {
    learn(2);
    carry(10, DIAMOND, 2);
    click(PICKAXE);

    assertThat(BorrowedMakings.bound(piece())).isTrue();
    assertThat(makings.debt(bench.player).owed()).hasSize(2);
  }

  @Test
  void aFullRecipeIsLeftToTheTable() {
    learn(3);
    carry(10, DIAMOND, 3);
    carry(11, STICK, 2);
    click(PICKAXE);

    assertThat(piece()).isNull();
    assertThat(bench.count(DIAMOND)).isEqualTo(3);
  }

  @Test
  void oneOpenDebtAtATime() {
    learn(3);
    borrowOneDiamond();
    carry(12, STICK, 2);
    click(PICKAXE);

    assertThat(bench.count(PICKAXE)).isEqualTo(1);
  }

  @Test
  void boundItemsCannotBeDroppedStoredOrTraded() {
    learn(1);
    borrowOneDiamond();
    ItemRef piece = piece();

    FakeItemEntity thrown = new FakeItemEntity(new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D), piece);
    PlayerDropItemEvent drop = bench.adapt.post(new PlayerDropItemEvent(bench.player, thrown));
    InventoryClickEvent store = bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.CHEST, InventoryKind.CHEST,
        0, 0, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PLACE_ALL, -1, FakeItem.empty(), piece));
    InventoryClickEvent shift = bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.MERCHANT, InventoryKind.PLAYER,
        3, 30, SlotKind.CONTAINER, ClickKind.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, piece, FakeItem.empty()));
    InventoryClickEvent own = bench.adapt.post(new InventoryClickEvent(bench.player, InventoryKind.CRAFTING, InventoryKind.PLAYER,
        3, 30, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1, piece, FakeItem.empty()));
    bench.player.inventory().setMainHand(piece);
    FakeEntity frame = bench.world.add(new FakeEntity(Id.minecraft("item_frame"), new Loc(bench.world, 1.5D, SignatureBench.Y, 1.5D)));
    PlayerInteractEntityEvent framed = bench.adapt.post(new PlayerInteractEntityEvent(bench.player, frame, Hand.MAIN_HAND, null));

    assertThat(drop.isCancelled()).isTrue();
    assertThat(store.isCancelled()).isTrue();
    assertThat(shift.isCancelled()).isTrue();
    assertThat(own.isCancelled()).isFalse();
    assertThat(framed.isCancelled()).isTrue();
  }

  @Test
  void pickupsRepayTheDebt() {
    learn(1);
    borrowOneDiamond();
    carry(20, DIAMOND, 3);

    bench.advance(20);

    assertThat(makings.debt(bench.player)).isNull();
    assertThat(bench.count(DIAMOND)).isEqualTo(2);
  }

  @Test
  void paidItemsBecomeNormal() {
    learn(1);
    borrowOneDiamond();
    carry(20, DIAMOND, 1);
    bench.advance(20);

    ItemRef piece = piece();
    assertThat(BorrowedMakings.bound(piece)).isFalse();
    assertThat(piece.lore()).isEmpty();
    PlayerDropItemEvent drop = bench.adapt.post(new PlayerDropItemEvent(bench.player,
        new FakeItemEntity(new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D), piece)));
    assertThat(drop.isCancelled()).isFalse();
  }

  @Test
  void expiryRemovesTheItemAndRefundsRepayments() {
    learn(1);
    makings.getConfig().deadlineMinutesByLevel = new double[]{0D, 0D, 0D};
    carry(10, DIAMOND, 1);
    carry(11, STICK, 2);
    click(PICKAXE);
    assertThat(piece()).isNotNull();
    carry(20, DIAMOND, 1);

    bench.advance(20);

    assertThat(piece()).isNull();
    assertThat(makings.debt(bench.player)).isNull();
    assertThat(bench.count(DIAMOND)).isEqualTo(1);
  }

  @Test
  void deathRemovesTheItemAndRefundsRepayments() {
    learn(1);
    carry(10, DIAMOND, 1);
    carry(11, STICK, 2);
    click(PICKAXE);
    carry(20, DIAMOND, 1);
    bench.advance(20);
    assertThat(makings.debt(bench.player).repaid()).containsEntry(DIAMOND, 1);
    List<ItemRef> drops = new ArrayList<>(List.of(piece(), new FakeItem(STICK, 4)));

    PlayerDeathEvent death = bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.FALL, drops,
        0, false, false, 0, 0, 0));

    assertThat(death.drops()).noneMatch((ItemRef item) -> item.type().equals(PICKAXE));
    assertThat(death.drops()).anyMatch((ItemRef item) -> item.type().equals(DIAMOND) && item.amount() == 1);
    assertThat(makings.debt(bench.player)).isNull();
  }

  @Test
  void foodAndBlocksCannotBeBorrowed() {
    learn(3);
    carry(10, WHEAT, 2);
    click(BREAD);

    assertThat(bench.count(BREAD)).isZero();
    assertThat(bench.count(WHEAT)).isEqualTo(2);
    assertThat(makings.debt(bench.player)).isNull();
  }
}
