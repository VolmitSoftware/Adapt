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

import art.arcane.adapt.api.input.Subscription;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.xp.CraftingXpTransaction;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class CraftingBulkArtisan extends SimpleAdaptation<CraftingBulkArtisan.Config> {
  public static final Id ID = Id.adapt("crafting/bulk_artisan");
  public static final PlayerPreference<CraftingPreferences.Category> MATERIALS = CraftingPreferences.categories("materials", Text.key("adapt.crafting.preferences.craftingbulkartisan.materials"));
  public static final PlayerPreference<CommonPreferences.Scale> BATCH = CommonPreferences.scale("batch-limit", Text.key("adapt.crafting.preferences.craftingbulkartisan.batch-limit"));
  public static final PlayerPreference<CraftingPreferences.Reserve> RESERVE = CraftingPreferences.reserve("ingredient-reserve", Text.key("adapt.crafting.preferences.craftingbulkartisan.ingredient-reserve"));

  private static final List<BiConsumer<PlayerRef, ItemRef>> BONUS_LISTENERS = new CopyOnWriteArrayList<>();

  private final Map<UUID, PendingBatch> pendingBatches = playerState();
  private final Cooldowns throttle = cooldowns();
  static final int STORAGE_SLOTS = 36;

  public CraftingBulkArtisan() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crafting_table"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("oak_planks"))
        .key("challenge_crafting_bulk_1k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("chest"))
            .key("challenge_crafting_bulk_10k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_crafting_bulk_1k", "crafting.bulk-artisan.batch-crafted", 1000, 400);
    registerMilestone("challenge_crafting_bulk_10k", "crafting.bulk-artisan.batch-crafted", 10000, 1500);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, MATERIALS, BATCH, RESERVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GREEN + "+ " + TextFormat.GRAY + Text.key("adapt.crafting.bulk_artisan.lore1").resolve());
    statLore(v, getBatchCap(level), 2);
  }

  static int batchCap(int base, double factor, double levelPercent) {
    return Math.max(1, base + (int) Math.round(levelPercent * factor));
  }

  private int getBatchCap(int level) {
    return batchCap(getConfig().batchCapBase, getConfig().batchCapFactor, getLevelPercent(level));
  }


  /**
   * Called with each stack Bulk Artisan adds to a batch and each stack a Field Workshop Ledger craft makes; the
   * stack's amount is the items made.
   */
  public static Subscription onBonusCraft(BiConsumer<PlayerRef, ItemRef> listener) {
    BONUS_LISTENERS.add(listener);
    return () -> BONUS_LISTENERS.remove(listener);
  }

  static void bonusCrafted(PlayerRef player, ItemRef made) {
    for (BiConsumer<PlayerRef, ItemRef> listener : BONUS_LISTENERS) {
      listener.accept(player, made.copy());
    }
  }

  /** Extra crafts a shift-craft of {@code resultAmount} items may add for the player, as at a crafting table. */
  public int bonusCrafts(PlayerRef p, int resultAmount) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return 0;
    }
    int cap = (int) Math.floor(getBatchCap(level) * preference(p, BATCH).multiplier());
    return cap / Math.max(1, resultAmount);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef p = e.player();
    if (e.click() != ClickKind.SHIFT_LEFT && e.click() != ClickKind.SHIFT_RIGHT) {
      return;
    }
    UUID playerId = p.uuid();
    pendingBatches.remove(playerId);
    if (e.action() == InventoryAction.NOTHING || e.action() == InventoryAction.CLONE_STACK) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    Optional<RecipeView> recipe = e.recipeKey() == null ? Optional.empty()
        : AdaptApi.platform().recipes().recipe(e.recipeKey());
    if (recipe.isEmpty() || !CraftingIngredients.fixedResult(recipe.get())) {
      return;
    }

    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || result.type().isAir() || !preference(p, MATERIALS).allows(result.type())) {
      return;
    }

    List<RecipeChoice> perCraft = CraftingIngredients.perCraftChoices(recipe.get());
    ItemRef template = recipe.get().result();
    if (perCraft.isEmpty() || template == null || template.isEmpty() || !template.type().equals(result.type())) {
      return;
    }

    if (!throttle.isReady(p.uuid(), getConfig().throttleMs)) {
      return;
    }
    throttle.mark(p.uuid());

    int cap = (int) Math.floor(getBatchCap(level) * preference(p, BATCH).multiplier());
    PendingBatch pending = new PendingBatch(e, perCraft, template.copyWithAmount(result.amount()), result.type(), result.amount(), cap,
        !CraftingXpTransaction.isResourceConversion(e.matrix(), result.type()));
    pendingBatches.put(playerId, pending);
    AdaptApi.scheduler().runEntity(p, () -> pendingBatches.remove(playerId, pending), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemCraftedEvent e) {
    PlayerRef player = e.player();
    PendingBatch pending = committedBatch(pendingBatches, player.uuid(), e.crafted());
    if (pending != null) {
      AdaptApi.scheduler().runEntity(player, () -> {
        if (e.confirmed() && !pending.event().dispatchCancelled()) {
          augmentBatch(player, pending, pending.template().copy());
        }
      }, 1);
    }
  }

  static PendingBatch committedBatch(Map<UUID, PendingBatch> pendingBatches, UUID playerId, ItemRef crafted) {
    PendingBatch pending = pendingBatches.remove(playerId);
    if (pending == null || pending.event().dispatchCancelled() || crafted == null || crafted.amount() <= 0
        || !crafted.type().equals(pending.result())) {
      return null;
    }
    return pending;
  }

  private void augmentBatch(PlayerRef p, PendingBatch pending, ItemRef template) {
    if (!p.isOnline() || getActiveLevel(p) <= 0) {
      return;
    }

    int resultAmount = Math.max(1, template.amount());
    int maxCrafts = pending.cap() / resultAmount;
    if (maxCrafts <= 0) {
      return;
    }

    int wanted = maxCrafts * resultAmount;
    int capacityItems = wanted - p.inventory().remainingAfterAdd(template.copyWithAmount(wanted));
    maxCrafts = Math.min(maxCrafts, capacityItems / resultAmount);
    if (maxCrafts <= 0) {
      return;
    }

    ItemRef[] loose = storageContents(p.inventory());
    List<PackDraw> draws = masterworked(p) ? packDraws(p.inventory()) : List.of();
    ItemRef[] storage = draws.isEmpty() ? loose : withPacks(loose, draws);
    CraftingIngredients.BatchPlan plan = CraftingIngredients.plan(pending.choices(), storage, maxCrafts, preference(p, RESERVE).amount());
    List<ItemRef> handed = new ArrayList<>();
    if (plan.crafts() <= 0 || !payItemCost(p, "materials", null, plan.crafts(),
        () -> consumePlan(p, storage, plan, draws, handed))) {
      return;
    }

    int produced = plan.crafts() * resultAmount;
    ItemRef made = template.copy();
    made.setAmount(produced);
    ItemRef give = CraftingStations.stamp(p, made);
    handed.addFirst(give);
    bonusCrafted(p, give);
    for (ItemRef item : handed) {
      for (ItemRef leftover : p.inventory().addItem(item)) {
        if (leftover != null && !leftover.isEmpty() && !leftover.type().isAir() && leftover.amount() > 0) {
          p.world().dropItemNaturally(p.location().position(), leftover);
        }
      }
    }

    rewardBatch(p, pending, produced);
    cue(p.location().add(0, 1, 0), new FxCue(CraftingPairCues.BULK_SPARKS, FxArgs.builder().integer("sparks", Math.min(24, 4 + produced / 2)).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> emitter
        .particle(Particles.CRIT, Math.min(16, 4 + produced / 4), 0, 0.2D, 0, 0.35D, 0.2D)
        .chord(Sounds.BLOCK_BARREL_CLOSE, 0.5F, 1.4F, Sounds.ENTITY_ITEM_PICKUP, 0.5F, 1.2F));
  }

  void rewardBatch(PlayerRef player, PendingBatch pending, int produced) {
    if (!pending.rewardEligible() || produced <= 0) {
      return;
    }
    addStat(player, "crafting.bulk-artisan.batch-crafted", produced);
    Mutations.landed(this, player);
    xp(player, produced * getConfig().xpPerBatchItem);
  }

  private boolean consumePlan(PlayerRef p, ItemRef[] storage, CraftingIngredients.BatchPlan plan, List<PackDraw> draws,
                              List<ItemRef> remainders) {
    PlayerInventoryRef inventory = p.inventory();
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      int cost = plan.costs()[slot];
      ItemRef current = inventory.item(slot);
      if (cost > 0 && (current.isEmpty() || storage[slot] == null || !current.isSimilar(storage[slot]) || current.amount() < cost)) {
        return false;
      }
    }
    Map<Integer, ItemRef[]> packs = packContents(inventory, storage, plan, draws);
    if (packs == null) {
      return false;
    }
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      int cost = plan.costs()[slot];
      if (cost > 0) {
        ItemRef remainder = CraftingIngredients.remainder(storage[slot].type(), cost);
        if (remainder != null) {
          remainders.add(remainder);
        }
        ItemRef remaining = inventory.item(slot).copy();
        remaining.setAmount(remaining.amount() - cost);
        if (remaining.amount() > 0) {
          inventory.setItem(slot, remaining);
        } else {
          inventory.clear(slot);
        }
      }
    }
    for (int index = 0; index < draws.size(); index++) {
      int cost = plan.costs()[STORAGE_SLOTS + index];
      if (cost <= 0) {
        continue;
      }
      PackDraw draw = draws.get(index);
      ItemRef[] contents = packs.get(draw.packSlot());
      ItemRef stack = contents[draw.contentIndex()];
      ItemRef remainder = CraftingIngredients.remainder(stack.type(), cost);
      if (remainder != null) {
        remainders.add(remainder);
      }
      contents[draw.contentIndex()] = stack.amount() > cost ? stack.copyWithAmount(stack.amount() - cost) : null;
    }
    for (Map.Entry<Integer, ItemRef[]> pack : packs.entrySet()) {
      writePack(inventory.item(pack.getKey()), pack.getValue());
    }
    return true;
  }

  /**
   * Masterwork: one entry per stack inside each Backpack carried in the storage slots, after the loose slots in the
   * plan's order so the loose stacks are drawn on first. An open Backpack is left out, its stored data being stale.
   */
  static List<PackDraw> packDraws(PlayerInventoryRef inventory) {
    List<PackDraw> draws = new ArrayList<>();
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef item = inventory.item(slot);
      if (!BackpackItem.isBackpack(item) || CraftingBackpacks.isOpen(item) || BackpackItem.identityOf(item) == null) {
        continue;
      }
      ItemRef[] contents;
      try {
        contents = BackpackItem.readContents(item);
      } catch (IllegalStateException unreadable) {
        continue;
      }
      for (int index = 0; index < contents.length; index++) {
        if (contents[index] != null) {
          draws.add(new PackDraw(slot, BackpackItem.identityOf(item), index, contents[index].copy()));
        }
      }
    }
    return draws;
  }

  /** The loose slots followed by the Backpack stacks; a Backpack drawn from is never itself an ingredient. */
  static ItemRef[] withPacks(ItemRef[] loose, List<PackDraw> draws) {
    ItemRef[] storage = new ItemRef[STORAGE_SLOTS + draws.size()];
    System.arraycopy(loose, 0, storage, 0, STORAGE_SLOTS);
    for (int index = 0; index < draws.size(); index++) {
      PackDraw draw = draws.get(index);
      storage[draw.packSlot()] = null;
      storage[STORAGE_SLOTS + index] = draw.stack();
    }
    return storage;
  }

  /**
   * The current contents of every Backpack the plan draws on, read again and checked against what was planned; null
   * when one moved, opened or changed, so nothing at all is taken.
   */
  static @Nullable Map<Integer, ItemRef[]> packContents(PlayerInventoryRef inventory, ItemRef[] storage,
                                                                CraftingIngredients.BatchPlan plan, List<PackDraw> draws) {
    Map<Integer, ItemRef[]> packs = new LinkedHashMap<>();
    for (int index = 0; index < draws.size(); index++) {
      int cost = plan.costs()[STORAGE_SLOTS + index];
      if (cost <= 0) {
        continue;
      }
      PackDraw draw = draws.get(index);
      ItemRef pack = inventory.item(draw.packSlot());
      if (!BackpackItem.isBackpack(pack) || CraftingBackpacks.isOpen(pack) || !draw.packId().equals(BackpackItem.identityOf(pack))) {
        return null;
      }
      ItemRef[] contents = packs.get(draw.packSlot());
      if (contents == null) {
        try {
          contents = BackpackItem.readContents(pack);
        } catch (IllegalStateException unreadable) {
          return null;
        }
        packs.put(draw.packSlot(), contents);
      }
      ItemRef stack = draw.contentIndex() < contents.length ? contents[draw.contentIndex()] : null;
      if (stack == null || !stack.isSimilar(storage[STORAGE_SLOTS + index]) || stack.amount() < cost) {
        return null;
      }
    }
    return packs;
  }

  static void writePack(ItemRef pack, ItemRef[] contents) {
    BackpackItem.Data data = BackpackItem.dataOf(pack);
    boolean bundle = BackpackItem.modeOf(pack) == BackpackItem.Mode.BUNDLE;
    ItemRef[] remaining = bundle ? BackpackItem.compact(contents) : contents;
    int used = bundle ? BackpackItem.heapWeight(BackpackItem.readHeap(remaining)) : BackpackItem.countStored(remaining);
    BackpackItem.write(pack, BackpackItem.Data.of(data.getId(), BackpackItem.Mode.parse(data.getMode()), data.getCapacity(), used),
        remaining);
  }

  /** One stack inside a carried Backpack a batch may draw on. */
  record PackDraw(int packSlot, String packId, int contentIndex, ItemRef stack) {
  }

  /** The 36 main storage slots in slot order, empty slots as null. */
  static ItemRef[] storageContents(PlayerInventoryRef inventory) {
    ItemRef[] storage = new ItemRef[STORAGE_SLOTS];
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef item = inventory.item(slot);
      storage[slot] = item == null || item.isEmpty() ? null : item;
    }
    return storage;
  }

  /** {@code template} is the recipe's own output, so a stamp on the first crafted item (Masterwork) is not cloned. */
  record PendingBatch(CraftItemEvent event, List<RecipeChoice> choices, ItemRef template, Id result,
                      int resultAmount, int cap, boolean rewardEligible) {
  }

  @ConfigDescription("Shift-click a craft result to pull extra ingredients from your inventory and craft a bigger batch in one action.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Bonus crafted items available at level 1 per shift-craft.", impact = "Higher values allow larger batches even at low levels.")
    int batchCapBase = 32;
    @ConfigDoc(value = "Additional bonus crafted items granted across levels.", impact = "Higher values raise the maximum batch size at full level.")
    double batchCapFactor = 96;
    @ConfigDoc(value = "Skill XP granted per bonus item produced.", impact = "Higher values reward bulk crafting with more XP.")
    double xpPerBatchItem = 0.5;
    @ConfigDoc(value = "Minimum delay in milliseconds between bulk batches.", impact = "Higher values throttle rapid shift-clicks more aggressively.")
    long throttleMs = 250;

    public Config() {
      baseCost = 1;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
