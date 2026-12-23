package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingIngredients;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryDragEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerRecipeBookClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Chronos leading Crafting, third ability: a shift-click in the recipe book on gear the inventory lacks a few
 * ingredients for crafts it at once, borrowing the missing ones from the future. The piece is bound to the player until
 * matching items picked up or carried repay the debt; expiry or death takes it back and refunds what was repaid.
 */
public final class BorrowedMakings extends PairAbility<BorrowedMakings.Config> {
  public static final Id CUE = Id.adapt("chronos/borrowed_makings");
  static final DataKey<String> BOUND = DataKey.adapt("borrowed_makings", DataCodecs.STRING);
  private static final Set<Id> HOLDERS = Set.of(Id.minecraft("item_frame"), Id.minecraft("glow_item_frame"),
      Id.minecraft("armor_stand"), Id.minecraft("allay"));
  private static final Set<InventoryKind> OWN = Set.of(InventoryKind.PLAYER, InventoryKind.CRAFTING);
  private static final int STORAGE_SLOTS = 36;
  private static final int DEBT_BYTES = 4096;

  private final MutationStore.PlayerSlot<String> debts = MutationStore.player(this, "debt", DataCodecs.STRING, DEBT_BYTES);
  private final Map<UUID, TaskHandle> watches = new ConcurrentHashMap<>();

  /** A borrow worked out from the recipe: the result, how many to take from each storage slot, and what is owed. */
  record Plan(ItemRef result, int[] take, List<BorrowedDebt.Owed> owed) {
  }

  public BorrowedMakings(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_nugget"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsByLevel, level) + " / " + byLevel(getConfig().typesByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().deadlineMinutesByLevel, level) * 60_000D, 0), 2);
  }

  @Override
  public void unregister() {
    watches.values().forEach(TaskHandle::cancel);
    watches.clear();
    super.unregister();
  }

  /** True when {@code item} is a borrowed piece whose debt is still open. */
  public static boolean bound(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().get(BOUND) != null;
  }

  @Nullable BorrowedDebt debt(PlayerRef player) {
    return BorrowedDebt.decode(debts.get(player));
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerRecipeBookClickEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (!e.makeAll() || e.recipe() == null || level <= 0 || debts.get(player) != null) {
      return;
    }
    RecipeView recipe = AdaptApi.platform().recipes().recipe(e.recipe()).orElse(null);
    Plan plan = recipe == null ? null : plan(player, recipe, level);
    if (plan != null) {
      fire(player, null, player.location(), false, plan);
    }
  }

  /** The borrow for {@code recipe}: null when nothing is missing, the result is not gear, or the gap is past the caps. */
  @Nullable Plan plan(PlayerRef player, RecipeView recipe, int level) {
    ItemRef result = recipe.result();
    if (result == null || result.isEmpty() || Forging.baseDurability(result) <= 0) {
      return null;
    }
    List<RecipeChoice> choices = CraftingIngredients.perCraftChoices(recipe);
    if (choices.isEmpty()) {
      return null;
    }
    PlayerInventoryRef inventory = player.inventory();
    int[] left = new int[STORAGE_SLOTS];
    ItemRef[] storage = new ItemRef[STORAGE_SLOTS];
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef item = inventory.item(slot);
      boolean usable = item != null && !item.isEmpty() && !bound(item) && !BackpackItem.isBackpack(item);
      storage[slot] = usable ? item : null;
      left[slot] = usable ? item.amount() : 0;
    }
    int[] take = new int[STORAGE_SLOTS];
    Map<List<Id>, Integer> missing = new LinkedHashMap<>();
    for (RecipeChoice choice : choices) {
      int found = -1;
      for (int slot = 0; slot < STORAGE_SLOTS && found < 0; slot++) {
        if (left[slot] > 0 && choice.test(storage[slot])) {
          found = slot;
        }
      }
      if (found >= 0) {
        left[found]--;
        take[found]++;
        continue;
      }
      List<Id> types = types(choice);
      if (types.isEmpty()) {
        return null;
      }
      missing.merge(types, 1, Integer::sum);
    }
    int items = missing.values().stream().mapToInt(Integer::intValue).sum();
    if (missing.isEmpty() || missing.size() > byLevel(getConfig().typesByLevel, level)
        || items > byLevel(getConfig().itemsByLevel, level)) {
      return null;
    }
    List<BorrowedDebt.Owed> owed = new ArrayList<>();
    missing.forEach((List<Id> types, Integer count) -> owed.add(new BorrowedDebt.Owed(types, count)));
    return new Plan(result.copy(), take, owed);
  }

  private static List<Id> types(RecipeChoice choice) {
    if (choice.isExact()) {
      return choice.exact().stream().map(ItemRef::type).distinct().toList();
    }
    return List.copyOf(choice.types());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Plan plan = context(Plan.class);
    PlayerInventoryRef inventory = player.inventory();
    if (plan == null || inventory.remainingAfterAdd(plan.result()) > 0) {
      return Outcome.MISSED;
    }
    String id = UUID.randomUUID().toString();
    long deadline = AdaptApi.clock().millis()
        + (long) (byLevel(getConfig().deadlineMinutesByLevel, use.level()) * 60_000D);
    BorrowedDebt debt = new BorrowedDebt(id, deadline, plan.owed(), new LinkedHashMap<>());
    if (!debts.set(player, debt.encode())) {
      return Outcome.MISSED;
    }
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      int used = plan.take()[slot];
      if (used <= 0) {
        continue;
      }
      ItemRef stack = inventory.item(slot);
      if (used >= stack.amount()) {
        inventory.clear(slot);
      } else {
        inventory.setItem(slot, stack.copyWithAmount(stack.amount() - used));
      }
    }
    ItemRef piece = plan.result();
    Forging.stamp(piece, player);
    piece.data().set(BOUND, id);
    owedLore(player, piece, debt);
    inventory.addItem(piece);
    HudStatus.duration(player.uuid(), this, AdaptApi.clock().millis(), deadline - AdaptApi.clock().millis());
    addStat(player, "chronos.borrowed-makings.crafts", 1);
    watch(player);
    show(player, 0D, false);
    return Outcome.QUIET;
  }

  private void watch(PlayerRef player) {
    TaskHandle old = watches.remove(player.uuid());
    if (old != null) {
      old.cancel();
    }
    long period = Math.max(1L, getConfig().checkTicks);
    watches.put(player.uuid(), AdaptApi.scheduler().repeatEntity(player, () -> tick(player), period, period,
        () -> watches.remove(player.uuid())));
  }

  /** Repays from what the player carries, then settles a paid or overdue debt. */
  void tick(PlayerRef player) {
    BorrowedDebt debt = debt(player);
    if (debt == null) {
      stopWatching(player);
      return;
    }
    BorrowedDebt now = repay(player, debt);
    if (now.paid()) {
      debts.set(player, null);
      settle(player, debt.id(), (ItemRef piece) -> {
        piece.data().remove(BOUND);
        clearLore(piece);
        return piece;
      });
      HudStatus.duration(player.uuid(), this, AdaptApi.clock().millis(), 0L);
      stopWatching(player);
      show(player, 1D, true);
      return;
    }
    if (AdaptApi.clock().millis() >= debt.deadline()) {
      foreclose(player, now, null);
      return;
    }
    if (now != debt) {
      debts.set(player, now.encode());
      settle(player, debt.id(), (ItemRef piece) -> {
        owedLore(player, piece, now);
        return piece;
      });
      show(player, share(now), false);
    }
  }

  /** The debt after taking what the player carries toward it; the same debt when nothing matched. */
  private static BorrowedDebt repay(PlayerRef player, BorrowedDebt debt) {
    List<BorrowedDebt.Owed> owed = new ArrayList<>();
    Map<Id, Integer> repaid = new LinkedHashMap<>(debt.repaid());
    int taken = 0;
    for (BorrowedDebt.Owed one : debt.owed()) {
      int left = one.count();
      for (Id type : one.types()) {
        if (left <= 0) {
          break;
        }
        int got = CarriedSupply.take(player, (ItemRef item) -> item.type().equals(type) && !bound(item), left);
        if (got > 0) {
          repaid.merge(type, got, Integer::sum);
          left -= got;
          taken += got;
        }
      }
      owed.add(new BorrowedDebt.Owed(one.types(), left));
    }
    return taken <= 0 ? debt : new BorrowedDebt(debt.id(), debt.deadline(), owed, repaid);
  }

  private static double share(BorrowedDebt debt) {
    int owed = debt.owed().stream().mapToInt(BorrowedDebt.Owed::count).sum();
    int repaid = debt.repaid().values().stream().mapToInt(Integer::intValue).sum();
    return owed + repaid <= 0 ? 1D : repaid / (double) (owed + repaid);
  }

  /** Takes the bound piece back from wherever it is and returns what was repaid; with {@code drops}, onto them. */
  private void foreclose(PlayerRef player, BorrowedDebt debt, @Nullable List<ItemRef> drops) {
    debts.set(player, null);
    settle(player, debt.id(), (ItemRef piece) -> null);
    if (drops != null) {
      drops.removeIf((ItemRef item) -> debt.id().equals(item.data().get(BOUND)));
    }
    for (Map.Entry<Id, Integer> back : debt.repaid().entrySet()) {
      refund(player, back.getKey(), back.getValue(), drops);
    }
    HudStatus.duration(player.uuid(), this, AdaptApi.clock().millis(), 0L);
    stopWatching(player);
  }

  private static void refund(PlayerRef player, Id type, int amount, @Nullable List<ItemRef> drops) {
    int max = Math.max(1, AdaptApi.platform().host().items().maxStackSize(type));
    for (int left = amount; left > 0; left -= max) {
      ItemRef stack = AdaptApi.platform().host().items().create(type, Math.min(max, left));
      if (drops != null) {
        drops.add(stack);
        continue;
      }
      for (ItemRef over : player.inventory().addItem(stack)) {
        player.world().dropItem(player.location().position(), over);
      }
    }
  }

  /** Rewrites, or with a null result removes, every piece bound to debt {@code id} the player holds. */
  private static void settle(PlayerRef player, String id, UnaryOperator<ItemRef> change) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && id.equals(item.data().get(BOUND))) {
        ItemRef changed = change.apply(item);
        if (changed == null) {
          inventory.clear(slot);
        } else {
          inventory.setItem(slot, changed);
        }
      }
    }
    ItemRef cursor = inventory.cursor();
    if (cursor != null && !cursor.isEmpty() && id.equals(cursor.data().get(BOUND))) {
      ItemRef changed = change.apply(cursor);
      inventory.setCursor(changed == null ? AdaptApi.platform().host().items().empty() : changed);
    }
  }

  private void stopWatching(PlayerRef player) {
    TaskHandle handle = watches.remove(player.uuid());
    if (handle != null) {
      handle.cancel();
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerDeathEvent e) {
    PlayerRef player = e.entity() instanceof PlayerRef dead ? dead : null;
    BorrowedDebt debt = player == null ? null : debt(player);
    if (debt != null) {
      foreclose(player, debt, e.keepInventory() ? null : e.drops());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    BorrowedDebt debt = debt(player);
    String open = debt == null ? null : debt.id();
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      String id = item == null || item.isEmpty() ? null : item.data().get(BOUND);
      if (id != null && !id.equals(open)) {
        inventory.clear(slot);
      }
    }
    if (debt != null) {
      watch(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stopWatching(e.player());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerDropItemEvent e) {
    if (bound(e.itemDrop().item())) {
      e.setCancelled(true);
    }
  }

  /** A bound piece never leaves the player's own inventory: no container, grid, trade or drop. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryClickEvent e) {
    PlayerInventoryRef inventory = e.player().inventory();
    boolean current = bound(e.currentItem());
    boolean cursor = bound(e.cursor());
    boolean hotbar = e.hotbarButton() >= 0 && bound(inventory.item(e.hotbarButton()));
    InventoryAction action = e.action();
    boolean dropping = action == InventoryAction.DROP_ALL_CURSOR || action == InventoryAction.DROP_ONE_CURSOR
        || action == InventoryAction.DROP_ALL_SLOT || action == InventoryAction.DROP_ONE_SLOT;
    boolean top = e.clickedKind() != InventoryKind.PLAYER;
    if ((dropping && (current || cursor))
        || (cursor && top)
        || (current && top)
        || (hotbar && top)
        || (current && action == InventoryAction.MOVE_TO_OTHER_INVENTORY && !OWN.contains(e.viewKind()))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(InventoryDragEvent e) {
    if (!bound(e.oldCursor())) {
      return;
    }
    for (int raw : e.rawSlots()) {
      if (raw < e.topSize()) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEntityEvent e) {
    if (HOLDERS.contains(e.clicked().type()) && bound(e.player().inventory().hand(e.hand()))) {
      e.setCancelled(true);
    }
  }

  private void owedLore(PlayerRef player, ItemRef piece, BorrowedDebt debt) {
    clearLore(piece);
    String items = debt.owed().stream().filter((BorrowedDebt.Owed one) -> one.count() > 0)
        .map((BorrowedDebt.Owed one) -> one.count() + " " + one.types().getFirst().path().replace('_', ' '))
        .collect(Collectors.joining(", "));
    List<String> lore = new ArrayList<>(piece.lore());
    lore.add(TextFormat.GOLD + message("owed").withMarkup("items", items).resolve(player));
    piece.setLore(lore);
  }

  private void clearLore(ItemRef piece) {
    String prefix = TextFormat.GOLD.toString();
    List<String> lore = new ArrayList<>(piece.lore());
    if (!lore.isEmpty() && lore.getLast().startsWith(prefix)) {
      lore.removeLast();
      piece.setLore(lore);
    }
  }

  /** A repayment chimes at the hand; the cracked amber ring closes as the debt shrinks and fades when it clears. */
  private void show(PlayerRef player, double share, boolean cleared) {
    cue(FxAnchors.hand(player, Hand.MAIN_HAND),
        new FxCue(CUE, FxArgs.builder().number("share", share).flag("cleared", cleared).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
            .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.5F), cleared ? 6 : 3, 0D, 0.05D, 0D, 0.12D, 0D)
            .particle(Particles.dust(SkillMaterial.CRAFTING_WARM_IRON, 0.4F), 2, 0D, 0.05D, 0D, 0.06D, 0D)
            .sound(cleared ? Sounds.BLOCK_AMETHYST_BLOCK_CHIME : Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.4F, cleared ? 1.2F : 1.6F));
  }

  private Text message(String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key);
  }

  @ConfigDescription("Craft gear with ingredients you do not have yet; the piece stays bound to you until what you pick up repays the debt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Different missing ingredients one craft may borrow at levels 1, 2 and 3.", impact = "Higher values let a craft miss more kinds of ingredient.")
    int[] typesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Missing items one craft may borrow at levels 1, 2 and 3.", impact = "Higher values let a craft miss more items.")
    int[] itemsByLevel = {8, 16, 32};
    @ConfigDoc(value = "Minutes to repay the debt at levels 1, 2 and 3.", impact = "Higher values give longer to repay.")
    double[] deadlineMinutesByLevel = {20D, 40D, 60D};
    @ConfigDoc(value = "Ticks between repayment and deadline checks.", impact = "Lower values repay sooner after a pickup.")
    long checkTicks = 20L;
  }
}
