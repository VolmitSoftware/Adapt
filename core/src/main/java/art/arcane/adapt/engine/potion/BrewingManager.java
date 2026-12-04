package art.arcane.adapt.engine.potion;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.RuntimeMessages;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.scheduling.Tasks;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

public class BrewingManager {

  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  private static final Id DRAGON_BREATH = Id.minecraft("dragon_breath");
  private static final Map<BrewingRecipe, Set<String>> recipes = new ConcurrentHashMap<>();
  private static final Map<BlockRef, BrewingTask> activeTasks = new ConcurrentHashMap<>();

  private final Map<UUID, PendingBrewingClick> pendingClicks = new ConcurrentHashMap<>();

  public static void registerRecipe(String adaptation, BrewingRecipe recipe) {
    if (adaptation == null || adaptation.isBlank() || recipe == null) {
      return;
    }

    recipes.computeIfAbsent(recipe, unused -> ConcurrentHashMap.newKeySet()).add(adaptation);
  }

  public static void unregisterRecipe(String adaptation, BrewingRecipe recipe) {
    if (adaptation == null || recipe == null) {
      return;
    }

    recipes.computeIfPresent(recipe, (registeredRecipe, adaptations) -> {
      adaptations.remove(adaptation);
      return adaptations.isEmpty() ? null : adaptations;
    });
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void onInventoryClick(InventoryClickEvent e) {
    if (e.isCancelled()) {
      return;
    }

    if (e.viewKind() != InventoryKind.BREWING) {
      return;
    }
    PlayerRef clicker = e.player();
    Optional<BlockRef> standBlock = clicker.openContainerBlock();
    if (standBlock.isEmpty() || standBlock.get().brewingStand().isEmpty()) {
      return;
    }
    if (resolveReadyPlayer(clicker) == null) {
      return;
    }
    pendingClicks.put(clicker.uuid(), new PendingBrewingClick(standBlock.get(), clicker));
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void afterInventoryClick(InventoryClickEvent e) {
    PendingBrewingClick pending = pendingClicks.remove(e.player().uuid());
    if (pending == null || e.isCancelled()) {
      return;
    }
    if (resolveReadyPlayer(pending.player()) == null) {
      return;
    }

    IngredientPlacement placement = ingredientPlacement(e, pending.standBlock());
    if (placement != null) {
      e.setCancelled(true);
    }
    Tasks.runEntity(pending.player(), () -> processClick(pending, placement), 1);
  }

  private void processClick(PendingBrewingClick pending, IngredientPlacement placement) {
    PlayerRef clicker = pending.player();
    AdaptPlayer adaptPlayer = resolveReadyPlayer(clicker);
    if (adaptPlayer == null) {
      return;
    }
    BlockRef standBlock = pending.standBlock();
    if (Tasks.isFoliaThreading() && !Tasks.isOwnedByCurrentRegion(standBlock.location())) {
      return;
    }
    if (!isSameOpenStand(clicker, standBlock)) {
      return;
    }
    Optional<BrewingStandRef> found = standBlock.brewingStand();
    if (found.isEmpty()) {
      return;
    }
    BrewingStandRef stand = found.get();

    if (placement != null && (!stand.ingredient().isEmpty() || !placement.place(clicker.inventory(), stand))) {
      return;
    }

    BrewingRecipe recipe = findMatchingRecipe(standBlock);
    if (recipe == null) {
      warnUnfueled(standBlock, adaptPlayer, clicker);
      upgradeBottles(standBlock, stand, clicker);
      return;
    }

    Set<String> requiredAdaptations = recipes.get(recipe);
    BrewingTask active = activeTasks.get(standBlock);
    if (!playerHasRequiredAdaptation(adaptPlayer, requiredAdaptations)) {
      if (active != null && !active.getRecipe().equals(recipe)) {
        BrewingTask removed = activeTasks.remove(standBlock);
        if (removed != null) {
          removed.cancel();
        }
      }
      return;
    }

    if (active != null && active.getRecipe().equals(recipe)) {
      return;
    }

    if (active != null) {
      BrewingTask removed = activeTasks.remove(standBlock);
      if (removed != null) {
        removed.cancel();
      }
    }

    start(recipe, BrewingTask.Bottles.of(recipe), standBlock, clicker);
  }

  /**
   * Starts the bottle upgrade the stand calls for when no Adapt recipe matches, keeping one already brewing, and
   * stops a brew the stand no longer fits.
   */
  private void upgradeBottles(BlockRef standBlock, BrewingStandRef stand, PlayerRef clicker) {
    BottleUpgrade upgrade = BottleUpgrade.of(stand);
    BrewingTask active = activeTasks.get(standBlock);
    if (upgrade != null && active != null && active.getRecipe().id().equals(upgrade.id())) {
      return;
    }
    BrewingTask removed = activeTasks.remove(standBlock);
    if (removed != null) {
      removed.cancel();
    }
    if (upgrade != null) {
      start(upgrade.recipe(), upgrade.bottles(), standBlock, clicker);
    }
  }

  private void start(BrewingRecipe recipe, BrewingTask.Bottles bottles, BlockRef standBlock, PlayerRef brewer) {
    BrewingTask task = BrewingTask.create(
        recipe,
        bottles,
        standBlock,
        brewer.uuid(),
        finished -> activeTasks.remove(standBlock, finished)
    );
    activeTasks.put(standBlock, task);
    task.start();
  }

  /**
   * The ingredient a click puts into an empty stand by hand, which the game would refuse for an Adapt ingredient: the
   * cursor clicked onto the ingredient slot, all of it on a left click and one on a right click, or a stack of an Adapt
   * recipe's ingredient shift-clicked over from the player's inventory. Null when the click places none.
   */
  private static IngredientPlacement ingredientPlacement(InventoryClickEvent event, BlockRef standBlock) {
    Optional<BrewingStandRef> stand = standBlock.brewingStand();
    if (stand.isEmpty() || !stand.get().ingredient().isEmpty()) {
      return null;
    }
    ItemRef cursor = event.cursor();
    if (event.clickedKind() == InventoryKind.BREWING && event.rawSlot() == 3 && BrewingTask.acceptsIngredient(cursor)) {
      if (event.click() == ClickKind.LEFT) {
        return new IngredientPlacement(cursor.copy(), IngredientPlacement.CURSOR, cursor.amount());
      }
      if (event.click() == ClickKind.RIGHT) {
        return new IngredientPlacement(cursor.copy(), IngredientPlacement.CURSOR, 1);
      }
      return null;
    }
    ItemRef moved = event.currentItem();
    if (event.clickedKind() == InventoryKind.PLAYER && event.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY
        && BrewingTask.acceptsIngredient(moved) && isRecipeIngredient(moved.type())) {
      return new IngredientPlacement(moved.copy(), event.slot(), moved.amount());
    }
    return null;
  }

  private static boolean isRecipeIngredient(Id type) {
    for (BrewingRecipe recipe : recipes.keySet()) {
      if (recipe.ingredient().equals(type)) {
        return true;
      }
    }
    return false;
  }

  static boolean isSameOpenStand(PlayerRef player, BlockRef expectedBlock) {
    Optional<BlockRef> current = player.openContainerBlock();
    return current.isPresent() && current.get().equals(expectedBlock) && current.get().brewingStand().isPresent();
  }

  @Handle(ignoreCancelled = false)
  public void onBrew(BrewEvent e) {
    ItemRef ingredient = e.ingredient();
    if (ingredient.isEmpty()) {
      return;
    }

    Id m = ingredient.type();
    if (!m.equals(GUNPOWDER) && !m.equals(DRAGON_BREATH)) {
      return;
    }
    List<ItemRef> potions = e.potions();
    for (int i = 0; i < BrewingStandRef.BOTTLE_SLOTS && i < potions.size(); i++) {
      ItemRef s = potions.get(i);
      if (s.isEmpty()) continue;
      Optional<PotionContents> contents = s.potionContents();
      if (contents.isEmpty() || contents.get().potion() != null)
        continue;
      ItemRef newStack = s.copyAs(m.equals(GUNPOWDER) ? Potions.Type.SPLASH.material() : Potions.Type.LINGERING.material());
      e.results().set(i, newStack);
    }
  }

  private BrewingRecipe findMatchingRecipe(BlockRef standBlock) {
    if (standBlock == null) {
      return null;
    }

    for (BrewingRecipe recipe : recipes.keySet()) {
      if (BrewingTask.isValid(recipe, BrewingTask.Bottles.of(recipe), standBlock)) {
        return recipe;
      }
    }

    return null;
  }

  private void warnUnfueled(BlockRef standBlock, AdaptPlayer adaptPlayer, PlayerRef clicker) {
    for (Map.Entry<BrewingRecipe, Set<String>> entry : recipes.entrySet()) {
      BrewingRecipe recipe = entry.getKey();
      if (BrewingTask.hasInputs(recipe, BrewingTask.Bottles.of(recipe), standBlock)
          && playerHasRequiredAdaptation(adaptPlayer, entry.getValue())) {
        AdaptHud.actionBar(clicker, C.RED + AdaptLanguage.text(RuntimeMessages.BREW_FUEL_SHORT,
            trusted("fuel", String.valueOf(BrewingTask.blazePowder(recipe.fuelCost())))));
        return;
      }
    }
  }

  private boolean playerHasRequiredAdaptation(AdaptPlayer player, Set<String> requiredAdaptations) {
    if (player == null || requiredAdaptations == null || requiredAdaptations.isEmpty()) {
      return false;
    }

    for (String adaptation : requiredAdaptations) {
      if (player.hasAdaptation(Id.tryParseAdapt(adaptation))) {
        return true;
      }
    }

    return false;
  }

  private AdaptPlayer resolveReadyPlayer(PlayerRef player) {
    AdaptCore core = AdaptCore.current();
    AdaptServer adaptServer = core == null ? null : core.getAdaptServer();
    if (adaptServer == null) {
      return null;
    }
    AdaptPlayer adaptPlayer = adaptServer.getOnlineAdaptPlayer(player.uuid());
    return adaptPlayer != null && adaptPlayer.isRuntimeReady()
        && adaptPlayer.getPlayer() == player ? adaptPlayer : null;
  }

  private record PendingBrewingClick(BlockRef standBlock, PlayerRef player) {
  }

  /** {@code amount} of {@code taken} moving into the ingredient slot from the cursor or a player inventory slot. */
  private record IngredientPlacement(ItemRef taken, int from, int amount) {
    static final int CURSOR = -1;

    /** Moves the items when the source still holds exactly what was clicked; false when it changed meanwhile. */
    boolean place(PlayerInventoryRef inventory, BrewingStandRef stand) {
      ItemRef now = from == CURSOR ? inventory.cursor() : inventory.item(from);
      if (now == null || now.isEmpty() || !now.isSimilar(taken) || now.amount() != taken.amount()) {
        return false;
      }
      ItemRef left = taken.amount() > amount ? taken.copyWithAmount(taken.amount() - amount)
          : AdaptCore.platform().host().items().empty();
      if (from == CURSOR) {
        inventory.setCursor(left);
      } else {
        inventory.setItem(from, left);
      }
      stand.setIngredient(taken.copyWithAmount(amount));
      return true;
    }
  }
}
