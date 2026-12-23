/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryDragEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Vec3;
import java.util.HashSet;
import java.util.Set;
import org.jetbrains.annotations.Nullable;


/**
 * Adapt Backpacks. The crafted item is a tagged bundle whose
 * storage lives in Adapt's own persistent data, never in the vanilla
 * {@code bundle_contents} component, so every vanilla bundle mechanic is
 * suppressed on it and the only way in or out is the Adapt container view.
 *
 * <p>The backpack carries its own storage mode. Slot mode is a plain container
 * of whole stacks; bundle mode is a weight budget whose view is a paged
 * projection of the heap. Crafting an empty backpack alone in a crafting grid
 * cycles the mode.
 */
public class CraftingBackpacks extends SimpleAdaptation<CraftingBackpacks.Config> {
  public static final Id ID = Id.adapt("crafting/backpacks");
  public static final PlayerPreference<CraftingPreferences.Storage> STORAGE = CraftingPreferences.storage("storage", Text.key("adapt.crafting.preferences.craftingbackpacks.storage"));
  public static final PlayerPreference<CommonPreferences.Toggle> MODE_SWITCH = CommonPreferences.toggle("mode-switch", Text.key("adapt.crafting.preferences.craftingbackpacks.mode-switch"), CommonPreferences.Toggle.ON);

  static final String CRAFT_RECIPE_KEY = "crafting-backpacks";
  static final String CYCLE_RECIPE_KEY = "crafting-backpacks-mode";
  private static final Id CRAFT_RECIPE = Id.adapt(CRAFT_RECIPE_KEY);
  static final Id CYCLE_RECIPE = Id.adapt(CYCLE_RECIPE_KEY);
  private static final Id BUNDLE = Id.minecraft("bundle");
  private static final Id GRAY_PANE = Id.minecraft("gray_stained_glass_pane");
  private static final Id ARROW = Id.minecraft("arrow");
  private static final int NAV_PREV = 0;
  private static final int NAV_INFO = 4;
  private static final int NAV_NEXT = 8;
  static final String SKIN = "crafting:backpack";
  static final String KIT = "crafting";
  private static final long DECLINE_COOLDOWN_MILLIS = 1200L;
  private static final long OPEN_COOLDOWN_MILLIS = 200L;
  private static final int CHEST_SLOT = 38;

  private final ConcurrentMap<UUID, BackpackView> views = new ConcurrentHashMap<>();
  private final ConcurrentMap<StorageView, BackpackView> windows = new ConcurrentHashMap<>();
  /** The drops of a player dying with a backpack open, for the write-back to find the dropped backing stack. */
  private final ConcurrentMap<UUID, List<ItemRef>> dying = new ConcurrentHashMap<>();
  private final Cooldowns declineCd = cooldowns();
  private final Cooldowns openCd = cooldowns();

  private final Set<UUID> wearing = ConcurrentHashMap.newKeySet();

  /** Shows a backpack carried on the hotbar or worn in the chest slot on the wearer's back. */
  @Override
  public void onTick() {
    Set<UUID> online = new HashSet<>();
    for (PlayerRef p : AdaptApi.platform().host().onlinePlayers()) {
      online.add(p.uuid());
      AdaptApi.scheduler().runEntity(p, () -> showWorn(p));
    }
    wearing.retainAll(online);
  }

  @Override
  public boolean hasTickDemand() {
    return LayerPort.current().available();
  }

  private void showWorn(PlayerRef p) {
    ItemRef worn = getActiveLevel(p) > 0 ? wornBackpack(p) : null;
    if (worn != null && FidelityKit.carried(p, CraftingDeclarations.LAYER_BACKPACK, worn, 0, 0)) {
      wearing.add(p.uuid());
    } else if (wearing.remove(p.uuid())) {
      FidelityKit.hide(p, CraftingDeclarations.LAYER_BACKPACK);
    }
  }

  private static @Nullable ItemRef wornBackpack(PlayerRef p) {
    ItemRef chest = p.inventory().armor(EquipmentSlot.CHEST);
    if (BackpackItem.isBackpack(chest)) {
      return chest;
    }
    for (int slot = 0; slot < 9; slot++) {
      ItemRef stack = p.inventory().item(slot);
      if (BackpackItem.isBackpack(stack)) {
        return stack;
      }
    }
    return null;
  }

  public CraftingBackpacks() {
    super(ID);
    needs(PlatformNeed.feature(EngineFeature.BUNDLES));
    registerConfiguration(Config.class);
    registerItem(BackpackItem.ITEM);
    registerGiveItem(Id.adapt("crafting/backpack"), this::template);
    setIcon(BUNDLE);
    setInterval(17779);
    registerRecipe(RecipeSpec.shaped(CRAFT_RECIPE, recipeShape(), Map.of('L', Ingredient.of(Id.minecraft("leather")), 'C', Ingredient.of(Id.minecraft("chest"))), template()));
    // A real registered recipe is what makes the mode cycle consume exactly one
    // backpack and hand back exactly one. A result injected onto a matrix that
    // matches no recipe is taken for free, which duplicates the input.
    registerRecipe(RecipeSpec.shapeless(CYCLE_RECIPE, List.of(Ingredient.of(Declarations.registered() ? BackpackItem.ITEM.id() : BUNDLE)),
        template()));
    AdaptAdvancement backpacksCrafted = AdaptAdvancement.builder().key("challenge_crafting_backpack_25").icon(BUNDLE).title(Text.key("adapt.advancement.challenge_crafting_backpack_25.title")).description(Text.key("adapt.advancement.challenge_crafting_backpack_25.description")).frame(AdvancementFrame.CHALLENGE).visibility(AdvancementVisibility.PARENT_GRANTED).build();
    registerAdvancement(backpacksCrafted);
    registerMilestone(backpacksCrafted.key(), "crafting.backpacks.bundles-crafted", 25, 300);
  }

  static List<String> recipeShape() {
    return List.of(
        "LLL",
        "LCL",
        "LLL"
    );
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.slots = BackpackItem.snapCapacity(loadedConfig.slots);
    loadedConfig.defaultStorageMode = BackpackItem.Mode.parse(loadedConfig.defaultStorageMode).name();
    loadedConfig.maxStoredBytes = Math.max(4096, loadedConfig.maxStoredBytes);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, STORAGE, MODE_SWITCH);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + TextFormat.GRAY + Text.key("adapt.crafting.backpacks.lore1").resolve());
  }

  private int capacity() {
    return BackpackItem.snapCapacity(getConfig().slots);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    if (!hasActiveAdaptation(player.player())) {
      closeAndPersist(player.player());
    }
  }

  /**
   * Whether {@code backpack}'s window is open. Its stored data is then stale until the window closes and overwrites it,
   * so nothing else may take from or write to it meanwhile.
   */
  public static boolean isOpen(@Nullable ItemRef backpack) {
    String id = BackpackItem.identityOf(backpack);
    return id != null && AdaptApi.content().adaptation(ID).orElse(null) instanceof CraftingBackpacks backpacks
        && backpacks.opened(id);
  }

  /**
   * Views of the closed Backpacks the player carries in the inventory and the chest slot. Reads and writes go to the
   * pack itself; a view only takes, so a slot can be cleared or lowered but never filled.
   */
  public static List<InventoryRef> carried(PlayerRef player) {
    return new ArrayList<>(CarriedSupply.packs(player));
  }

  /** Removes up to {@code most} items of type {@code item} from the carried Backpacks and returns how many were taken. */
  public static int pull(PlayerRef player, Id item, int most) {
    return CarriedSupply.fromPacks(player, (ItemRef stack) -> stack.type().equals(item), most, null);
  }

  /** Removes one item {@code accepts} takes from a carried Backpack and returns it; null when none is carried. */
  public static @Nullable ItemRef takeOne(PlayerRef player, Predicate<ItemRef> accepts) {
    List<ItemRef> taken = new ArrayList<>(1);
    return CarriedSupply.fromPacks(player, accepts, 1, taken) > 0 ? taken.getFirst() : null;
  }

  private boolean opened(String id) {
    for (BackpackView view : views.values()) {
      if (id.equals(view.backpackId)) {
        return true;
      }
    }
    return false;
  }

  private BackpackItem.Mode defaultMode() {
    return BackpackItem.Mode.parse(getConfig().defaultStorageMode);
  }

  private ItemRef template() {
    return BackpackItem.create(BackpackItem.Data.of(null, defaultMode(), capacity(), 0));
  }

  // -------------------------------------------------------------- interaction


  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }

    PlayerRef p = e.player();
    if (e.hand() == Hand.OFF_HAND) {
      if (BackpackItem.isBackpack(p.inventory().offHand())) {
        e.setUseItem(UseResult.DENY);
      }
      return;
    }

    ItemRef hand = p.inventory().mainHand();
    if (!BackpackItem.isBackpack(hand)) {
      if (isEmpty(hand) && masterworked(p)) {
        openCarried(p, e);
      }
      return;
    }

    // Captured before our own deny. The event's cancelled flag is unusable
    // here: an air click reports cancelled by default (the block half is
    // DENY when there is no block), which would make air opens impossible.
    boolean itemUseAlreadyDenied = e.useItem() == UseResult.DENY;

    // Vanilla bundle use dies here whether or not the player learned the
    // adaptation, so an unlearned backpack is dormant instead of a bundle.
    e.setUseItem(UseResult.DENY);
    if (p.isSneaking() || !hasActiveAdaptation(p) || itemUseAlreadyDenied || BlockClicks.opensBlock(e)) {
      return;
    }

    e.setCancelled(true);
    if (!openCd.isReady(p.uuid(), OPEN_COOLDOWN_MILLIS)) {
      return;
    }
    openCd.mark(p.uuid());
    openBackpack(p, p.inventory().heldSlot(), hand);
  }

  /**
   * Masterwork: a right click with an empty hand opens the Backpack worn in the chest slot or carried on the hotbar. A
   * block that does something by itself when clicked keeps its click.
   */
  private void openCarried(PlayerRef p, PlayerInteractEvent e) {
    if (p.isSneaking() || !hasActiveAdaptation(p)) {
      return;
    }
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && (e.isCancelled() || e.clickedBlock() == null)
        || BlockClicks.opensBlock(e)) {
      return;
    }
    int slot = carriedSlot(p);
    if (slot < 0) {
      return;
    }
    e.setCancelled(true);
    if (!openCd.isReady(p.uuid(), OPEN_COOLDOWN_MILLIS)) {
      return;
    }
    openCd.mark(p.uuid());
    openBackpack(p, slot, p.inventory().item(slot));
  }

  /** The inventory slot of the backpack {@link #wornBackpack} shows, or -1. */
  private static int carriedSlot(PlayerRef p) {
    if (BackpackItem.isBackpack(p.inventory().item(CHEST_SLOT))) {
      return CHEST_SLOT;
    }
    for (int slot = 0; slot < 9; slot++) {
      if (BackpackItem.isBackpack(p.inventory().item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  /** Opens the backpack {@code hand} lying in inventory slot {@code slot}, the held slot unless masterworked. */
  private void openBackpack(PlayerRef p, int slot, ItemRef hand) {
    if (views.containsKey(p.uuid())) {
      return;
    }

    BackpackItem.Data data = BackpackItem.dataOf(hand);
    if (data == null) {
      return;
    }

    ItemRef[] stored;
    try {
      stored = BackpackItem.readContents(hand);
    } catch (IllegalStateException unreadable) {
      AdaptApi.log().warn("Backpack contents for " + p.uuid() + " could not be read: " + unreadable.getMessage());
      decline(p, Text.key("adapt.crafting.backpacks.unreadable"));
      return;
    }

    // Residue from a window where this adaptation was disabled and vanilla
    // bundling worked. Hand it straight back rather than budgeting it.
    for (ItemRef stranded : BackpackItem.drainBundleComponent(hand)) {
      deliver(p, stranded);
    }

    BackpackItem.Mode mode = BackpackItem.Mode.parse(data.getMode());
    int capacity = capacity();
    String id = ensureIdentity(p, slot, hand, data, mode, capacity, stored);
    boolean live = AdaptApi.platform().menus().drawsSkins(p);
    BackpackView view = mode == BackpackItem.Mode.BUNDLE
        ? openBundleView(id, capacity, stored, live)
        : openSlotView(p, id, capacity, stored, live);

    view.storedBytes = BackpackItem.storedBytes(hand);
    view.saved = stored;
    views.put(p.uuid(), view);
    MenuSkin skin = windowSkin(view, view.mode == BackpackItem.Mode.BUNDLE ? BackpackItem.heapWeight(view.heap) : view.kept.length);
    StorageView window = AdaptApi.platform().menus().openStorage(p, Text.key("adapt.items.backpack.name").resolve(),
        view.size, skin, this::windowClosed);
    if (window == null) {
      views.remove(p.uuid(), view);
      return;
    }
    view.window = window;
    view.inventory = window.inventory();
    windows.put(window, view);
    if (view.mode == BackpackItem.Mode.BUNDLE) {
      render(view);
    } else {
      place(view.inventory, view.stored, view.kept);
    }
    view.stored = null;
    view.kept = null;

    look(hand, view.mode, data.getUsed(), view.capacity, true);
    cue(p.eyeLocation(), FxCue.of(CraftingDeclarations.CUE_BACKPACK_OPEN), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> emitter
            .particle(Particles.CRIT, 4, 0, 0.2D, 0, 0.2D, 0.01D)
            .chord(Sounds.ITEM_BUNDLE_INSERT, 0.5f, 1.2f, Sounds.BLOCK_WOOL_PLACE, 0.4f, 1.1f));
    Mutations.landed(this, p);
  }

  /**
   * How clients that can draw it dress the window: slots as stores in one panel, or the bundle's stacks shown by
   * {@code layout} as stores over a nav row whose arrows are buttons, its count a readout and its filler page; rows the
   * layout does not use are absent. {@code note} is the count on the title line, which clients that draw no skin read
   * in the title. A 9-slot window opens as a dispenser and wears the slot skin on its 3 by 3 grid. Null for any other
   * size.
   */
  static MenuSkin skin(BackpackItem.Mode mode, int size, BackpackItem.BundleLayout layout, String note) {
    MenuSkin.Builder skin = mode == BackpackItem.Mode.BUNDLE ? bundleSkin(size, layout) : slotSkin(size);
    return skin == null ? null : skin.note(note).build();
  }

  /** The skin of the open window, redrawn on every change: the count of what it holds against what it can. */
  private static MenuSkin windowSkin(BackpackView view, int used) {
    boolean bundle = view.mode == BackpackItem.Mode.BUNDLE;
    int total = bundle ? BackpackItem.capacityWeight(view.capacity) : view.size;
    return skin(view.mode, view.size, view.layout, used + "/" + total);
  }

  private static MenuSkin.Builder slotSkin(int size) {
    if (size == MenuSkin.DISPENSER_SIDE * MenuSkin.DISPENSER_SIDE) {
      return stores(MenuSkin.builder(SKIN, KIT).panel(0, 0, MenuSkin.DISPENSER_SIDE, MenuSkin.DISPENSER_SIDE, ""), size);
    }
    int rows = size / ChestMenu.COLUMNS;
    if (size % ChestMenu.COLUMNS != 0 || rows < 2 || rows > ChestMenu.MAX_ROWS) {
      return null;
    }
    return stores(MenuSkin.builder(SKIN, KIT).panel(0, 0, ChestMenu.COLUMNS, rows, ""), size);
  }

  private static MenuSkin.Builder bundleSkin(int size, BackpackItem.BundleLayout layout) {
    int rows = size / ChestMenu.COLUMNS;
    if (size % ChestMenu.COLUMNS != 0 || rows < 2 || rows > ChestMenu.MAX_ROWS) {
      return null;
    }
    int display = layout.display();
    MenuSkin.Builder skin = stores(MenuSkin.builder(SKIN, KIT).panel(0, 0, ChestMenu.COLUMNS, display / ChestMenu.COLUMNS, ""),
        display);
    if (layout.nav()) {
      for (int index = 0; index < BackpackItem.NAV_ROW; index++) {
        MenuSkin.Role role = index == NAV_PREV || index == NAV_NEXT ? MenuSkin.Role.BUTTON
            : index == NAV_INFO ? MenuSkin.Role.SHOW : MenuSkin.Role.NONE;
        skin.cell(display + index, MenuSkin.Cell.of(role));
      }
    }
    for (int slot = layout.rows() * ChestMenu.COLUMNS; slot < size; slot++) {
      skin.cell(slot, MenuSkin.Cell.of(MenuSkin.Role.ABSENT));
    }
    return skin;
  }

  private static MenuSkin.Builder stores(MenuSkin.Builder skin, int count) {
    for (int slot = 0; slot < count; slot++) {
      skin.cell(slot, MenuSkin.Cell.of(MenuSkin.Role.STORE));
    }
    return skin;
  }

  private BackpackView openSlotView(PlayerRef p, String id, int capacity, ItemRef[] stored, boolean live) {
    ItemRef[] kept = BackpackItem.compact(stored);
    int overflow = BackpackItem.slotOverflow(kept.length);
    if (overflow > 0) {
      for (int index = kept.length - overflow; index < kept.length; index++) {
        deliver(p, kept[index]);
      }
      ItemRef[] trimmed = new ItemRef[BackpackItem.MAX_CAPACITY];
      System.arraycopy(kept, 0, trimmed, 0, BackpackItem.MAX_CAPACITY);
      kept = trimmed;
    }

    BackpackView view = new BackpackView(id, BackpackItem.Mode.SLOTS, capacity, live);
    view.size = BackpackItem.slotViewSize(kept.length, capacity);
    view.stored = stored;
    view.kept = kept;
    return view;
  }

  /**
   * A client that draws skins gets a double chest window whose shown rows follow the heap ({@link #liveLayout}); any
   * other client a window sized for the heap as it opened.
   */
  private BackpackView openBundleView(String id, int capacity, ItemRef[] stored, boolean live) {
    BackpackView view = new BackpackView(id, BackpackItem.Mode.BUNDLE, capacity, live);
    view.heap = BackpackItem.readHeap(stored);
    view.size = live ? BackpackItem.MAX_CAPACITY : BackpackItem.bundleViewSize(view.heap.size());
    view.layout = live ? liveLayout(view) : BackpackItem.BundleLayout.fixed(view.size);
    return view;
  }

  private static BackpackItem.BundleLayout liveLayout(BackpackView view) {
    int free = BackpackItem.freeWeight(BackpackItem.heapWeight(view.heap), BackpackItem.capacityWeight(view.capacity));
    return BackpackItem.liveBundleLayout(view.heap.size(), free <= 0);
  }

  /**
   * Keeps the player's own arrangement when the stored array still fits the
   * view, and falls back to a compacted fill when the view shrank.
   */
  private void place(InventoryRef inventory, ItemRef[] stored, ItemRef[] compacted) {
    int size = inventory.size();
    if (stored != null && stored.length <= size && BackpackItem.countStored(stored) == compacted.length) {
      for (int index = 0; index < stored.length; index++) {
        setSlot(inventory, index, stored[index]);
      }
      return;
    }

    for (int index = 0; index < compacted.length && index < size; index++) {
      setSlot(inventory, index, compacted[index]);
    }
  }

  private static void setSlot(InventoryRef inventory, int slot, ItemRef item) {
    if (item == null || item.isEmpty()) {
      inventory.clear(slot);
    } else {
      inventory.setItem(slot, item);
    }
  }

  private String ensureIdentity(PlayerRef p, int slot, ItemRef hand, BackpackItem.Data data,
                                BackpackItem.Mode mode, int capacity, ItemRef[] stored) {
    String id = data.getId();
    if (id != null && !duplicateIdentity(contents(p.inventory()), slot, id)) {
      return id;
    }

    String fresh = UUID.randomUUID().toString();
    int used = mode == BackpackItem.Mode.BUNDLE
        ? BackpackItem.heapWeight(BackpackItem.readHeap(stored))
        : BackpackItem.countStored(stored);
    BackpackItem.write(hand, BackpackItem.Data.of(fresh, mode, capacity, used), stored);
    p.inventory().setItem(slot, hand);
    return fresh;
  }

  /** A cloned backpack would otherwise let a write-back land on the wrong stack. */
  static boolean duplicateIdentity(ItemRef[] contents, int heldSlot, String id) {
    if (contents == null || id == null) {
      return false;
    }

    for (int slot = 0; slot < contents.length; slot++) {
      ItemRef candidate = contents[slot];
      if (slot != heldSlot && candidate != null && id.equals(BackpackItem.identityOf(candidate))) {
        return true;
      }
    }
    return false;
  }

  private static ItemRef[] contents(InventoryRef inventory) {
    return inventory.contents().toArray(new ItemRef[0]);
  }

  // -------------------------------------------------------------------- views

  private BackpackView viewOf(PlayerRef p) {
    StorageView window = AdaptApi.platform().menus().currentStorage(p);
    return window == null ? null : windows.get(window);
  }

  private static boolean clickedView(InventoryClickEvent e, BackpackView view) {
    return e.rawSlot() >= 0 && e.rawSlot() < view.size;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    PlayerRef p = e.player();

    BackpackView view = viewOf(p);
    if (view == null) {
      if (suppressesVanillaBundling(
          BackpackItem.isBackpack(e.cursor()),
          BackpackItem.isBackpack(e.currentItem()),
          isEmpty(e.cursor()),
          isEmpty(e.currentItem()),
          isRightClick(e.click()))) {
        e.setCancelled(true);
      }
      return;
    }

    if (views.get(p.uuid()) != view || lostBacking(p, view)) {
      e.setCancelled(true);
      return;
    }

    if (guardsBackingItem(p, view, e)) {
      e.setCancelled(true);
      return;
    }

    if (view.mode == BackpackItem.Mode.BUNDLE) {
      handleBundleClick(p, view, e);
      return;
    }

    handleSlotClick(p, view, e);
  }

  /**
   * Vanilla bundling only ever fires when a stack meets the bundle, or when the
   * bundle is right-clicked with an empty cursor. Ordinary picking up and
   * putting down of the backpack itself stays untouched.
   */
  static boolean suppressesVanillaBundling(boolean cursorBackpack, boolean currentBackpack,
                                           boolean cursorEmpty, boolean currentEmpty, boolean rightClick) {
    if (!cursorBackpack && !currentBackpack) {
      return false;
    }
    if (!cursorEmpty && !currentEmpty) {
      return true;
    }

    return rightClick && cursorEmpty && currentBackpack;
  }

  private static boolean isRightClick(ClickKind click) {
    return click == ClickKind.RIGHT || click == ClickKind.SHIFT_RIGHT;
  }

  /**
   * Whether the backpack left the player while its window was open (taken by another feature or plugin). The window
   * then stops taking clicks and closes, so nothing shown in it can be taken out next to the copy the backpack carries.
   */
  private boolean lostBacking(PlayerRef p, BackpackView view) {
    if (backing(p, view.backpackId) != null) {
      return false;
    }
    persist(p, view);
    return true;
  }

  private boolean guardsBackingItem(PlayerRef p, BackpackView view, InventoryClickEvent e) {
    String id = view.backpackId;
    if (!clickedView(e, view) && isBacking(e.currentItem(), id)) {
      return true;
    }
    if (isBacking(e.cursor(), id)) {
      return true;
    }
    if (e.click() == ClickKind.NUMBER_KEY
        && e.hotbarButton() >= 0
        && isBacking(p.inventory().item(e.hotbarButton()), id)) {
      return true;
    }

    return e.click() == ClickKind.SWAP_OFFHAND
        && (isBacking(e.currentItem(), id) || isBacking(p.inventory().offHand(), id));
  }

  static boolean isBacking(ItemRef stack, String id) {
    return id != null && id.equals(BackpackItem.identityOf(stack));
  }

  private void handleSlotClick(PlayerRef p, BackpackView view, InventoryClickEvent e) {
    ItemRef incoming = incomingSlotDeposit(p, view, e);
    if (incoming != null && !acceptsDeposit(p, view, incoming)) {
      e.setCancelled(true);
      return;
    }

    saveFloor(p, view, e);
    markDirty(p, view);
  }

  /**
   * Writes the window without every stack {@code e} can take out of it, before the click lands. The platform applies
   * the click after its handlers and the full write waits a tick, so until then the backing never also carries a stack
   * the player may already hold; if the backing leaves in that tick, {@link #abandon} pays out what the window holds
   * beyond this write.
   */
  private void saveFloor(PlayerRef p, BackpackView view, InventoryClickEvent e) {
    ItemRef[] floor = slotContents(view.inventory);
    boolean taking = false;
    for (int index = 0; index < floor.length; index++) {
      if (floor[index] != null && mayTake(e.action(), e.rawSlot() == index, e.cursor(), floor[index])) {
        floor[index] = null;
        taking = true;
      }
    }
    ItemRef backing = taking ? backing(p, view.backpackId) : null;
    if (backing == null) {
      return;
    }
    BackpackItem.write(backing, BackpackItem.Data.of(view.backpackId, view.mode, view.capacity, BackpackItem.countStored(floor)),
        floor);
    view.storedBytes = BackpackItem.storedBytes(backing);
    view.saved = floor;
  }

  /** Whether a click with {@code action} can move {@code stack} out of its window slot, {@code clicked} or not. */
  static boolean mayTake(InventoryAction action, boolean clicked, ItemRef cursor, ItemRef stack) {
    return switch (action) {
      case UNKNOWN -> true;
      case COLLECT_TO_CURSOR -> clicked || isEmpty(cursor) || cursor.isSimilar(stack);
      default -> clicked;
    };
  }

  private ItemRef incomingSlotDeposit(PlayerRef p, BackpackView view, InventoryClickEvent e) {
    if (clickedView(e, view)) {
      if (e.click() == ClickKind.NUMBER_KEY && e.hotbarButton() >= 0) {
        return p.inventory().item(e.hotbarButton());
      }
      if (e.click() == ClickKind.SWAP_OFFHAND) {
        return p.inventory().offHand();
      }
      return isEmpty(e.cursor()) ? null : e.cursor();
    }

    if (e.action() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
      return isEmpty(e.currentItem()) ? null : e.currentItem();
    }

    return null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryDragEvent e) {
    PlayerRef p = e.player();

    BackpackView view = viewOf(p);
    if (view == null) {
      return;
    }

    boolean touchesTop = false;
    for (int raw : e.rawSlots()) {
      if (raw < view.size) {
        touchesTop = true;
        break;
      }
    }
    if (!touchesTop) {
      return;
    }

    if (views.get(p.uuid()) != view || view.mode == BackpackItem.Mode.BUNDLE || lostBacking(p, view)) {
      e.setCancelled(true);
      return;
    }

    if (isBacking(e.oldCursor(), view.backpackId) || !acceptsDeposit(p, view, e.oldCursor())) {
      e.setCancelled(true);
      return;
    }

    markDirty(p, view);
  }

  // ------------------------------------------------------------- bundle model

  private void handleBundleClick(PlayerRef p, BackpackView view, InventoryClickEvent e) {
    if (!clickedView(e, view)) {
      if (e.action() != InventoryAction.MOVE_TO_OTHER_INVENTORY) {
        // The window only shows copies of the heap, so anything that could reach into it from below is refused.
        if (!staysInOwnRows(e.action())) {
          e.setCancelled(true);
        }
        return;
      }
      e.setCancelled(true);
      ItemRef source = e.currentItem();
      if (isEmpty(source) || !acceptsDeposit(p, view, source)) {
        return;
      }
      int accepted = acceptableAmount(view, source, source.amount());
      if (accepted <= 0) {
        decline(p, Text.key("adapt.crafting.backpacks.deny_full"));
        return;
      }
      view.heap = BackpackItem.deposit(view.heap, detach(source), accepted);
      ItemRef remainder = source.copy();
      remainder.setAmount(source.amount() - accepted);
      e.setCurrentItem(remainder.amount() <= 0 ? items().empty() : remainder);
      commitBundle(p, view);
      return;
    }

    e.setCancelled(true);
    int display = view.layout.display();
    int slot = e.slot();
    if (slot >= display) {
      if (view.layout.nav()) {
        navigate(p, view, slot - display);
      }
      return;
    }

    // A number key or swap-hands puts that stack into the heap the way a click puts the cursor in; the shown copy never
    // leaves the window.
    if (e.click() == ClickKind.NUMBER_KEY) {
      int hotbar = e.hotbarButton();
      if (hotbar >= 0) {
        ItemRef held = p.inventory().item(hotbar);
        deposit(p, view, held, held.amount(), (ItemRef rest) -> p.inventory().setItem(hotbar, rest));
      }
      return;
    }
    if (e.click() == ClickKind.SWAP_OFFHAND) {
      deposit(p, view, p.inventory().offHand(), p.inventory().offHand().amount(), p.inventory()::setOffHand);
      return;
    }

    ItemRef cursor = e.cursor();
    if (!isEmpty(cursor)) {
      deposit(p, view, cursor, isRightClick(e.click()) ? 1 : cursor.amount(), p.inventory()::setCursor);
      return;
    }

    withdraw(p, view, BackpackItem.pageStart(view.page, display) + slot, isRightClick(e.click()));
  }

  /** Click actions in the player's own rows that only touch the clicked slot and the cursor. */
  static boolean staysInOwnRows(InventoryAction action) {
    return switch (action) {
      case NOTHING, PICKUP_ALL, PICKUP_SOME, PICKUP_HALF, PICKUP_ONE, PLACE_ALL, PLACE_SOME, PLACE_ONE, SWAP_WITH_CURSOR,
           DROP_ALL_CURSOR, DROP_ONE_CURSOR, DROP_ALL_SLOT, DROP_ONE_SLOT, HOTBAR_SWAP -> true;
      default -> false;
    };
  }

  /** Moves up to {@code amount} of {@code source} into the heap and hands what is left to {@code rest}. */
  private void deposit(PlayerRef p, BackpackView view, ItemRef source, int amount, Consumer<ItemRef> rest) {
    if (isEmpty(source) || !acceptsDeposit(p, view, source)) {
      return;
    }

    int accepted = acceptableAmount(view, source, amount);
    if (accepted <= 0) {
      decline(p, Text.key("adapt.crafting.backpacks.deny_full"));
      return;
    }

    view.heap = BackpackItem.deposit(view.heap, detach(source), accepted);
    cue(p.eyeLocation(), FxCue.of(CraftingDeclarations.CUE_BACKPACK_INSERT), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> {
        });
    ItemRef remainder = source.copy();
    remainder.setAmount(source.amount() - accepted);
    rest.accept(remainder.amount() <= 0 ? items().empty() : remainder);
    commitBundle(p, view);
  }

  private void withdraw(PlayerRef p, BackpackView view, int heapIndex, boolean half) {
    if (heapIndex < 0 || heapIndex >= view.heap.size()) {
      return;
    }

    BackpackItem.HeapSlot slot = view.heap.get(heapIndex);
    int want = half ? (slot.amount() + 1) / 2 : slot.amount();
    BackpackItem.HeapWithdrawal taken = BackpackItem.withdraw(view.heap, heapIndex, want);
    if (taken.taken() <= 0) {
      return;
    }

    ItemRef out = slot.template().copy();
    out.setAmount(taken.taken());
    view.heap = taken.heap();
    // Anything the player cannot hold goes straight back into the heap. A
    // withdrawal never drops on the floor and never evaporates.
    for (ItemRef leftover : p.inventory().addItem(out)) {
      view.heap = BackpackItem.deposit(view.heap, leftover, leftover.amount());
    }
    commitBundle(p, view);
  }

  private void navigate(PlayerRef p, BackpackView view, int navSlot) {
    int pages = BackpackItem.pageCount(view.heap.size(), view.layout.display());
    if (navSlot == NAV_PREV && view.page > 0) {
      view.page--;
    } else if (navSlot == NAV_NEXT && view.page < pages - 1) {
      view.page++;
    } else {
      return;
    }

    render(view);
    p.updateInventory();
    sfx(p.location(), Sounds.UI_BUTTON_CLICK, 0.3f, 1.4f, FxKind.AESTHETIC, p);
  }

  private void commitBundle(PlayerRef p, BackpackView view) {
    render(view);
    persist(p, view);
    p.updateInventory();
  }

  private int acceptableAmount(BackpackView view, ItemRef stack, int amount) {
    return BackpackItem.acceptableAmount(
        BackpackItem.unitWeightOf(stack),
        amount,
        BackpackItem.freeWeight(BackpackItem.heapWeight(view.heap), BackpackItem.capacityWeight(view.capacity))
    );
  }

  private void render(BackpackView view) {
    InventoryRef inventory = view.inventory;
    if (view.live) {
      view.layout = liveLayout(view);
    }
    int display = view.layout.display();
    int pages = BackpackItem.pageCount(view.heap.size(), display);
    view.page = BackpackItem.clampPage(view.page, pages);
    int start = BackpackItem.pageStart(view.page, display);

    for (int index = 0; index < display; index++) {
      int heapIndex = start + index;
      if (heapIndex >= view.heap.size()) {
        inventory.clear(index);
        continue;
      }
      BackpackItem.HeapSlot slot = view.heap.get(heapIndex);
      ItemRef shown = slot.template().copy();
      shown.setAmount(slot.amount());
      inventory.setItem(index, shown);
    }

    for (int index = display; index < view.size; index++) {
      inventory.clear(index);
    }
    if (!view.layout.nav()) {
      return;
    }
    // The nav row reads as dead space: grey filler everywhere, counts on the
    // centre pane, and arrows only once there is actually something to page.
    for (int index = 0; index < BackpackItem.NAV_ROW; index++) {
      inventory.setItem(display + index, navFiller());
    }
    inventory.setItem(display + NAV_INFO, navInfo(view, pages));
    if (pages > 1) {
      inventory.setItem(display + NAV_PREV, navArrow(Text.key("adapt.crafting.backpacks.prev_page")));
      inventory.setItem(display + NAV_NEXT, navArrow(Text.key("adapt.crafting.backpacks.next_page")));
    }
  }

  private ItemRef navFiller() {
    ItemRef filler = items().create(GRAY_PANE, 1);
    filler.setHideTooltip(true);
    return filler;
  }

  private ItemRef navInfo(BackpackView view, int pages) {
    ItemRef info = items().create(GRAY_PANE, 1);
    info.setDisplayName(TextFormat.GRAY + Text.key("adapt.items.backpack.items_stored").withMarkup("used", String.valueOf(BackpackItem.heapWeight(view.heap))).withMarkup("total", String.valueOf(BackpackItem.capacityWeight(view.capacity))).resolve());
    if (pages > 1) {
      info.setLore(List.of(TextFormat.DARK_GRAY + Text.key("adapt.crafting.backpacks.page").withMarkup("page", String.valueOf(view.page + 1)).withMarkup("pages", String.valueOf(pages)).resolve()));
    }
    return info;
  }

  private ItemRef navArrow(Text label) {
    ItemRef arrow = items().create(ARROW, 1);
    arrow.setDisplayName(TextFormat.YELLOW + label.resolve());
    return arrow;
  }

  // ---------------------------------------------------------------- deposits

  private boolean acceptsDeposit(PlayerRef p, BackpackView view, ItemRef incoming) {
    if (isEmpty(incoming)) {
      return true;
    }

    if (BackpackItem.deniesDeposit(incoming, getConfig().denyNestedContainers)) {
      decline(p, Text.key("adapt.crafting.backpacks.deny_nested"));
      return false;
    }

    // A slot window is measured live: several deposits can land in one tick before the deferred persist refreshes
    // storedBytes.
    int current = view.mode == BackpackItem.Mode.BUNDLE || view.inventory == null
        ? view.storedBytes
        : BackpackItem.serializedSize(slotContents(view.inventory));
    if (BackpackItem.exceedsCeiling(current, measure(incoming), getConfig().maxStoredBytes)) {
      decline(p, Text.key("adapt.crafting.backpacks.deny_full"));
      return false;
    }

    return true;
  }

  private int measure(ItemRef stack) {
    try {
      return BackpackItem.serializedSize(new ItemRef[]{stack});
    } catch (RuntimeException error) {
      return 0;
    }
  }

  private void decline(PlayerRef p, Text message) {
    if (!declineCd.isReady(p.uuid(), DECLINE_COOLDOWN_MILLIS)) {
      return;
    }

    declineCd.mark(p.uuid());
    HudStatus.show(p, TextFormat.RED + message.resolve());
    sfx(p.location(), Sounds.BLOCK_DISPENSER_FAIL, 0.4f, 0.9f, FxKind.FUNCTIONAL, p);
  }

  /**
   * Puts as many whole lots of {@code lot} items of {@code stack} as fit into the closed Backpack the player wears or
   * carries on the hotbar, and returns how many items went in.
   */
  public int stow(PlayerRef p, ItemRef stack, int lot) {
    int slot = carriedSlot(p);
    ItemRef pack = slot < 0 ? null : p.inventory().item(slot);
    if (pack == null || lot <= 0 || isOpen(pack) || BackpackItem.dataOf(pack) == null
        || BackpackItem.deniesDeposit(stack, getConfig().denyNestedContainers)) {
      return 0;
    }
    ItemRef[] contents;
    try {
      contents = BackpackItem.readContents(pack);
    } catch (IllegalStateException unreadable) {
      return 0;
    }
    boolean bundle = BackpackItem.modeOf(pack) == BackpackItem.Mode.BUNDLE;
    List<BackpackItem.HeapSlot> heap = bundle ? BackpackItem.readHeap(contents) : List.of();
    int room = bundle
        ? BackpackItem.acceptableAmount(BackpackItem.unitWeightOf(stack), stack.amount(),
            BackpackItem.freeWeight(BackpackItem.heapWeight(heap), BackpackItem.capacityWeight(capacity())))
        : slotRoom(contents, stack);
    int amount = Math.min(stack.amount(), room) / lot * lot;
    if (amount <= 0) {
      return 0;
    }
    ItemRef[] stored = bundle ? BackpackItem.writeHeap(BackpackItem.deposit(heap, stack, amount)) : slotDeposit(contents, stack, amount);
    if (BackpackItem.exceedsCeiling(0, BackpackItem.serializedSize(stored), getConfig().maxStoredBytes)) {
      return 0;
    }
    CraftingBulkArtisan.writePack(pack, stored);
    cue(p.eyeLocation(), FxCue.of(CraftingDeclarations.CUE_BACKPACK_INSERT), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> emitter.sound(Sounds.ITEM_BUNDLE_INSERT, 0.5f, 1.1f));
    return amount;
  }

  private int slotRoom(ItemRef[] contents, ItemRef stack) {
    int room = 0;
    for (int index = 0; index < capacity(); index++) {
      ItemRef held = index < contents.length ? contents[index] : null;
      if (held == null) {
        room += stack.maxStackSize();
      } else if (held.isSimilar(stack)) {
        room += Math.max(0, stack.maxStackSize() - held.amount());
      }
    }
    return room;
  }

  /** The slot contents with {@code amount} of {@code stack} topping up its partial stacks first, then empty slots. */
  private ItemRef[] slotDeposit(ItemRef[] contents, ItemRef stack, int amount) {
    ItemRef[] stored = Arrays.copyOf(contents, Math.max(contents.length, capacity()));
    int left = amount;
    for (int index = 0; index < capacity() && left > 0; index++) {
      ItemRef held = stored[index];
      if (held != null && held.isSimilar(stack) && held.amount() < stack.maxStackSize()) {
        int moved = Math.min(left, stack.maxStackSize() - held.amount());
        stored[index] = held.copyWithAmount(held.amount() + moved);
        left -= moved;
      }
    }
    for (int index = 0; index < capacity() && left > 0; index++) {
      if (stored[index] == null) {
        int moved = Math.min(left, stack.maxStackSize());
        stored[index] = stack.copyWithAmount(moved);
        left -= moved;
      }
    }
    return stored;
  }

  // --------------------------------------------------------------- persistence

  private void markDirty(PlayerRef p, BackpackView view) {
    if (!view.dirty.compareAndSet(false, true)) {
      return;
    }

    if (!AdaptApi.scheduler().runEntity(p, () -> {
      view.dirty.set(false);
      if (views.get(p.uuid()) == view) {
        persist(p, view);
      }
    }, 1)) {
      view.dirty.set(false);
    }
  }

  private void persist(PlayerRef p, BackpackView view) {
    ItemRef[] contents;
    int used;
    if (view.mode == BackpackItem.Mode.BUNDLE) {
      contents = BackpackItem.writeHeap(view.heap);
      used = BackpackItem.heapWeight(view.heap);
    } else {
      // Slot indexed with its holes intact; the stored item array format keeps
      // empty entries in order, so the player's own arrangement survives.
      contents = slotContents(view.inventory);
      used = BackpackItem.countStored(contents);
    }

    ItemRef backing = backing(p, view.backpackId);
    if (backing == null) {
      abandon(p, view, contents);
      return;
    }

    List<ItemRef> evicted = new ArrayList<>();
    ItemRef[] read = contents;
    contents = trimToCeiling(contents, getConfig().maxStoredBytes, evicted);
    if (!evicted.isEmpty()) {
      // The next persist reads the window or heap again; what is handed back must leave it now or it is handed back
      // again on every click and on close.
      if (view.mode == BackpackItem.Mode.BUNDLE) {
        view.heap = BackpackItem.readHeap(contents);
        if (views.get(p.uuid()) == view) {
          render(view);
        }
      } else {
        for (int index = 0; index < read.length; index++) {
          if (read[index] != null && contents[index] == null) {
            view.inventory.clear(index);
          }
        }
      }
    }
    if (view.mode != BackpackItem.Mode.BUNDLE) {
      used = BackpackItem.countStored(contents);
    }

    // Mutated in place rather than swapped back through the inventory so a
    // death drop snapshot taken from this same stack still carries the write.
    BackpackItem.write(backing, BackpackItem.Data.of(view.backpackId, view.mode, view.capacity, used), contents);
    look(backing, view.mode, used, view.capacity, views.get(p.uuid()) == view);
    view.storedBytes = BackpackItem.storedBytes(backing);
    view.saved = contents;
    MenuSkin skin = windowSkin(view, used);
    if (skin != null) {
      view.window.reskin(skin);
    }
    for (ItemRef stack : evicted) {
      deliver(p, stack);
    }
  }

  /**
   * The backpack left the player while its window was open. The stack still carries what was last written to it, so
   * only what the window gained since then comes back; the window is emptied and closed so nothing in it is taken twice.
   */
  private void abandon(PlayerRef p, BackpackView view, ItemRef[] contents) {
    AdaptApi.log().warn("Backpack " + view.backpackId + " left " + p.uuid() + " while open; returning what it had not saved.");
    for (ItemRef stack : unsaved(contents, view.saved)) {
      deliver(p, stack);
    }
    view.heap = new ArrayList<>();
    for (int index = 0; index < view.inventory.size(); index++) {
      view.inventory.clear(index);
    }
    if (views.remove(p.uuid(), view) && p.isOnline()) {
      AdaptApi.scheduler().runEntity(p, p::closeInventory);
    }
  }

  /** What {@code contents} holds beyond {@code saved}, matched by similar stacks whatever the arrangement. */
  static List<ItemRef> unsaved(ItemRef[] contents, ItemRef[] saved) {
    List<ItemRef> left = new ArrayList<>();
    List<Integer> amounts = new ArrayList<>();
    for (ItemRef stack : saved) {
      if (!isEmpty(stack)) {
        left.add(stack);
        amounts.add(stack.amount());
      }
    }
    List<ItemRef> owed = new ArrayList<>();
    for (ItemRef stack : contents) {
      if (isEmpty(stack)) {
        continue;
      }
      int amount = stack.amount();
      for (int index = 0; index < left.size() && amount > 0; index++) {
        int remaining = amounts.get(index);
        if (remaining > 0 && left.get(index).isSimilar(stack)) {
          int matched = Math.min(amount, remaining);
          amounts.set(index, remaining - matched);
          amount -= matched;
        }
      }
      if (amount > 0) {
        ItemRef rest = stack.copy();
        rest.setAmount(amount);
        owed.add(rest);
      }
    }
    return owed;
  }

  /**
   * Shows the backpack's mode, fill and flap on its model where clients draw item variants; the flap stays open while
   * its window is.
   */
  private static void look(ItemRef backpack, BackpackItem.Mode mode, int used, int capacity, boolean open) {
    if (!ItemVariants.live()) {
      return;
    }
    boolean bundle = mode == BackpackItem.Mode.BUNDLE;
    int room = Math.max(1, bundle ? BackpackItem.capacityWeight(BackpackItem.snapCapacity(capacity))
        : BackpackItem.snapCapacity(capacity));
    int fill = used <= 0 ? 0 : Math.min(3, 1 + (int) Math.floor(2.999D * used / room));
    ItemVariants.apply(backpack, ItemVariants.backpack(bundle, fill, open));
  }

  private static ItemRef[] slotContents(InventoryRef inventory) {
    ItemRef[] contents = new ItemRef[inventory.size()];
    for (int index = 0; index < contents.length; index++) {
      ItemRef item = inventory.item(index);
      contents[index] = isEmpty(item) ? null : item.copy();
    }
    return contents;
  }

  /** Nothing is deleted; anything past the ceiling comes back to the player. */
  private ItemRef[] trimToCeiling(ItemRef[] contents, int ceiling, List<ItemRef> evicted) {
    ItemRef[] kept = contents;
    while (BackpackItem.countStored(kept) > 0
        && BackpackItem.serializedSize(kept) > ceiling) {
      List<ItemRef> remaining = new ArrayList<>();
      for (ItemRef stack : kept) {
        remaining.add(stack);
      }
      for (int index = remaining.size() - 1; index >= 0; index--) {
        ItemRef stack = remaining.get(index);
        if (stack == null || stack.type().isAir()) {
          continue;
        }
        evicted.add(stack);
        remaining.set(index, null);
        break;
      }
      kept = remaining.toArray(new ItemRef[0]);
    }

    return kept;
  }

  /**
   * The stack carrying backpack {@code id}: among the drops of a death, which hold the inventory by then, or else in
   * the inventory. Null when it is in neither.
   */
  private @Nullable ItemRef backing(PlayerRef p, String id) {
    List<ItemRef> drops = dying.get(p.uuid());
    if (drops != null) {
      for (ItemRef drop : drops) {
        if (isBacking(drop, id) && !isEmpty(drop)) {
          return drop;
        }
      }
    }
    int slot = BackpackItem.identitySlot(contents(p.inventory()), id);
    ItemRef backing = slot < 0 ? null : p.inventory().item(slot);
    return isEmpty(backing) ? null : backing;
  }

  private void deliver(PlayerRef p, ItemRef stack) {
    if (isEmpty(stack)) {
      return;
    }

    // A dying player's inventory is already dropped or about to be wiped.
    List<ItemRef> drops = dying.get(p.uuid());
    if (drops != null) {
      drops.add(stack);
      return;
    }
    for (ItemRef leftover : p.inventory().addItem(stack)) {
      p.world().dropItemNaturally(p.location().position(), leftover);
    }
  }

  private void windowClosed(StorageView window) {
    BackpackView view = windows.remove(window);
    PlayerRef p = window.viewer();
    if (view == null || !views.remove(p.uuid(), view)) {
      return;
    }

    persist(p, view);
    if (p.isOnline()) {
      cue(p.eyeLocation(), FxCue.of(CraftingDeclarations.CUE_BACKPACK_CLOSE), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
          (FxEmitter emitter) -> {
          });
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerDeathEvent e) {
    PlayerRef p = e.player();
    if (e.keepInventory()) {
      closeAndPersist(p);
      return;
    }
    dying.put(p.uuid(), e.drops());
    try {
      closeAndPersist(p);
    } finally {
      dying.remove(p.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    closeAndPersist(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    if (views.containsKey(e.player().uuid())) {
      e.player().closeInventory();
    }
  }

  @Handle
  public void on(PlayerDropItemEvent e) {
    String id = backingId(e.player());
    if (id != null && isBacking(e.itemDrop().item(), id)) {
      e.setCancelled(true);
    }
  }

  @Handle
  public void on(PlayerSwapHandItemsEvent e) {
    String id = backingId(e.player());
    if (id == null) {
      return;
    }

    if (isBacking(e.mainHand(), id) || isBacking(e.offHand(), id)) {
      e.setCancelled(true);
    }
  }

  private @Nullable String backingId(PlayerRef p) {
    BackpackView view = views.get(p.uuid());
    return view != null ? view.backpackId : null;
  }

  private void closeAndPersist(PlayerRef p) {
    BackpackView view = views.remove(p.uuid());
    if (view == null) {
      return;
    }

    persist(p, view);
    if (p.isOnline()) {
      p.closeInventory();
    }
  }

  @Override
  public void unregister() {
    List<UUID> open = new ArrayList<>(views.keySet());
    for (UUID playerId : open) {
      PlayerRef player = AdaptApi.platform().host().player(playerId);
      if (player == null) {
        views.remove(playerId);
        continue;
      }
      if (!AdaptApi.scheduler().runEntity(player, () -> closeAndPersist(player))) {
        views.remove(playerId);
      }
    }
    super.unregister();
  }

  // -------------------------------------------------------------- mode cycle

  @Handle
  public void on(PrepareItemCraftEvent e) {
    Id recipe = e.recipeKey();
    ItemRef[] matrix = e.matrix().toArray(new ItemRef[0]);
    PlayerRef player = e.player();
    if (recipe != null && CRAFT_RECIPE.equals(recipe)) {
      if (!hasActiveAdaptation(player)) {
        e.setResult(items().empty());
        return;
      }
      CraftingPreferences.Storage preferred = preference(player, STORAGE);
      BackpackItem.Mode mode = preferred == CraftingPreferences.Storage.SERVER ? defaultMode() : BackpackItem.Mode.valueOf(preferred.name());
      e.setResult(BackpackItem.create(BackpackItem.Data.of(null, mode, capacity(), 0)));
    }
    if (recipe == null || !CYCLE_RECIPE.equals(recipe)) {
      // A backpack consumed as an ingredient anywhere else would delete its
      // stored contents along with the item.
      if (!CRAFT_RECIPE.equals(recipe) && matrixHasBackpack(matrix)) {
        e.setResult(items().empty());
      }
      return;
    }

    if (!getConfig().allowModeToggle || !isLoneBackpack(matrix)
        || !hasActiveAdaptation(player)
        || !preferenceEnabled(player, MODE_SWITCH)) {
      e.setResult(items().empty());
      return;
    }

    ItemRef backpack = firstBackpack(matrix);
    if (!isEmptyBackpack(backpack)) {
      e.setResult(items().empty());
      decline(player, Text.key("adapt.crafting.backpacks.cycle_needs_empty"));
      return;
    }

    ItemRef cycled = cycled(backpack);
    e.setResult(cycled == null ? items().empty() : cycled);
  }

  static boolean matrixHasBackpack(ItemRef[] matrix) {
    if (matrix == null) {
      return false;
    }

    for (ItemRef stack : matrix) {
      if (BackpackItem.isBackpack(stack)) {
        return true;
      }
    }

    return false;
  }

  /** Exactly one backpack, a single one, and nothing else in the grid. */
  static boolean isLoneBackpack(ItemRef[] matrix) {
    if (matrix == null) {
      return false;
    }

    int backpacks = 0;
    for (ItemRef stack : matrix) {
      if (isEmpty(stack)) {
        continue;
      }
      if (!BackpackItem.isBackpack(stack)) {
        return false;
      }
      if (stack.amount() > 1) {
        return false;
      }
      backpacks++;
    }

    return backpacks == 1;
  }

  static ItemRef firstBackpack(ItemRef[] matrix) {
    if (matrix == null) {
      return null;
    }

    for (ItemRef stack : matrix) {
      if (BackpackItem.isBackpack(stack)) {
        return stack;
      }
    }

    return null;
  }

  public static boolean isEmptyBackpack(ItemRef backpack) {
    if (!BackpackItem.isBackpack(backpack)) {
      return false;
    }

    try {
      return BackpackItem.countStored(BackpackItem.readContents(backpack)) == 0;
    } catch (IllegalStateException unreadable) {
      return false;
    }
  }

  private ItemRef cycled(ItemRef backpack) {
    BackpackItem.Data cycled = cycledData(BackpackItem.dataOf(backpack), capacity());
    return cycled == null ? null : BackpackItem.create(cycled);
  }

  /**
   * Same backpack, other mode. The identity is carried across so the write-back
   * lookup keeps working on the re-moded item, and the cycle only ever runs on
   * an empty backpack so there is nothing to convert.
   */
  static BackpackItem.Data cycledData(BackpackItem.Data data, int capacity) {
    if (data == null) {
      return null;
    }

    return BackpackItem.Data.of(
        data.getId(),
        BackpackItem.Mode.parse(data.getMode()).cycle(),
        capacity,
        0
    );
  }

  @Handle
  public void on(CraftItemEvent e) {
    PlayerRef p = e.player();

    Id recipe = e.recipeKey();
    if (recipe == null || CYCLE_RECIPE.equals(recipe) || !CRAFT_RECIPE.equals(recipe)) {
      return;
    }
    if (!hasActiveAdaptation(p) || e.action() == InventoryAction.NOTHING || e.action() == InventoryAction.CLONE_STACK) {
      return;
    }

    addStat(p, "crafting.backpacks.bundles-crafted", 1);
    cinchDrawstring(p, p.location().add(0, 1, 0));
  }

  private void cinchDrawstring(PlayerRef p, Loc center) {
    if (Declarations.registered()) {
      cue(center, FxCue.of(CraftingPairCues.BACKPACK_CINCH), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      });
      return;
    }
    timeline(center, FxKind.AESTHETIC, p)
        .duration(8)
        .priority(FxPriority.TRANSITION)
        .cullRadius(24)
        .frame((fx, tick, progress) -> {
          if (tick == 0) {
            TradeLooks.frameUncued(this, center, Vec3.UP, TradeLooks.Frame.STRAP, 0.8D, 0.15D, 0D, 10, null,
                FxKind.AESTHETIC, p);
            fx.particle(Particles.PORTAL, 2, 0, 0.2D, 0, 0.3D, 0.02D);
            fx.chord(Sounds.ITEM_BUNDLE_INSERT, 0.8F, 0.8F, Sounds.BLOCK_WOOL_PLACE, 0.6F, 1.2F, Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.5F, 1.0F);
          }
        })
        .start();
  }

  private static boolean isEmpty(ItemRef stack) {
    return stack == null || stack.isEmpty() || stack.type().isAir() || stack.amount() <= 0;
  }

  /**
   * The heap template must not be a live inventory mirror; the same click that
   * deposits also rewrites the slot it came from.
   */
  private static ItemRef detach(ItemRef stack) {
    ItemRef copy = stack.copy();
    copy.setAmount(1);
    return copy;
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  private static final class BackpackView {
    private final String backpackId;
    private final BackpackItem.Mode mode;
    private final int capacity;
    private final boolean live;
    private final AtomicBoolean dirty = new AtomicBoolean();
    private StorageView window;
    private InventoryRef inventory;
    private BackpackItem.BundleLayout layout;
    private int size;
    private ItemRef[] stored;
    private ItemRef[] kept;
    private List<BackpackItem.HeapSlot> heap = new ArrayList<>();
    private int page;
    private int storedBytes;
    private ItemRef[] saved = new ItemRef[0];

    private BackpackView(String backpackId, BackpackItem.Mode mode, int capacity, boolean live) {
      this.backpackId = backpackId;
      this.mode = mode;
      this.capacity = capacity;
      this.live = live;
    }
  }

  @ConfigDescription("Craft a Backpack that stores whole stacks and opens as its own container, in slot mode or bundle mode.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Backpack capacity. Only container representable sizes are valid: 9, 18, 27, 36, 45 and 54. Any other value snaps to the nearest valid size, and anything under 9 or over 54 clamps to 9 or 54. In slot mode this is the number of slots and every slot holds one ordinary stack, so 9 slots is 9 stacks. In bundle mode this is how many stacks worth of weight the backpack holds, using vanilla bundle weights where an item that stacks to 64 costs 1, an item that stacks to 16 costs 4, and an unstackable item costs 64.", impact = "Higher values let one Backpack carry more; 9 opens as a 3x3 view and 54 opens as a double chest view.")
    int slots = 9;
    @ConfigDoc(value = "Storage mode a newly crafted Backpack starts in. SLOTS gives one ordinary stack per slot and always shows every stored stack in one view. BUNDLE gives vanilla bundle weight semantics with a paged projection of the stored stacks. Any other value falls back to SLOTS.", impact = "Only affects Backpacks crafted after the change; existing Backpacks keep the mode they were crafted or cycled into.")
    String defaultStorageMode = "SLOTS";
    @ConfigDoc(value = "Allows a player to switch a Backpack between slot mode and bundle mode by crafting it alone in a crafting grid. The Backpack has to be empty before it will switch.", impact = "False locks every Backpack to the mode it was crafted in, so a server can force a single storage model.")
    boolean allowModeToggle = true;
    @ConfigDoc(value = "Maximum serialized size in bytes of the contents stored on one Backpack. Deposits that would push the stored data past this limit are refused, and anything already past it is handed back to the player instead of being dropped.", impact = "Higher values allow deeper nested containers inside a Backpack at the cost of larger item data on disk.")
    int maxStoredBytes = 262144;
    @ConfigDoc(value = "Denies depositing a shulker box or a vanilla bundle that itself contains an Adapt Backpack. A Backpack can never be put directly inside another Backpack regardless of this setting.", impact = "True blocks indirectly nested Backpacks entirely; false relies only on the stored size limit.")
    boolean denyNestedContainers = true;

    public Config() {
      initialCost = 6;
      permanent = true;
      baseCost = 5;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
