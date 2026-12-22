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
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.item.MaxDurability;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EquipmentSlotGroup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;


public class CraftingMasterwork extends SimpleAdaptation<CraftingMasterwork.Config> {
  public static final Id ID = Id.adapt("crafting/masterwork");
  public static final PlayerPreference<CommonPreferences.Toggle> DURABILITY = CommonPreferences.toggle("durability", Text.key("adapt.crafting.preferences.craftingmasterwork.durability"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> ENCHANTMENTS = CommonPreferences.toggle("enchantments", Text.key("adapt.crafting.preferences.craftingmasterwork.enchantments"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> ATTRIBUTES = CommonPreferences.toggle("attributes", Text.key("adapt.crafting.preferences.craftingmasterwork.attributes"), CommonPreferences.Toggle.ON);

  private static final byte MASTERWORK_FLAG = 1;
  private static final byte ATTRIBUTE_FLAG = 2;
  private static final byte ENCHANT_FLAG = 4;
  private static final byte CONVERTED_FLAG = 8;
  private static final Set<String> BENEFICIAL_ENCHANTMENTS = Set.of(
      "protection",
      "fire_protection",
      "feather_falling",
      "blast_protection",
      "projectile_protection",
      "respiration",
      "aqua_affinity",
      "depth_strider",
      "sharpness",
      "smite",
      "bane_of_arthropods",
      "knockback",
      "fire_aspect",
      "looting",
      "sweeping_edge",
      "efficiency",
      "unbreaking",
      "fortune"
  );

  private static final Id ATTRIBUTE_KEY = Id.adapt("masterwork_bonus");
  private static final Id PET_ARMOR = Id.minecraft("wolf_armor");
  public static final DataKey<Byte> MASTERWORK_KEY = DataKey.adapt("masterwork_roll", DataCodecs.BYTE);
  private static final DataKey<Integer> REFORGES_KEY = DataKey.adapt("masterwork_reforges", DataCodecs.INT);
  private static final DataKey<Integer> BONUS_KEY = DataKey.adapt("masterwork_durability", DataCodecs.INT);
  private static final DataKey<UUID> MAKER_KEY = DataKey.adapt("masterwork_maker", DataCodecs.UUID_STRING);
  private static final DataKey<Integer> RESERVE_KEY = DataKey.adapt("masterwork_reserve", DataCodecs.INT);
  private final Map<UUID, ShiftBatch> shiftBatches = new ConcurrentHashMap<>();
  private final Set<UUID> pendingSingleMasterworks = ConcurrentHashMap.newKeySet();
  private final Set<UUID> pendingSingleMisses = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Integer> missStreaks = playerState();

  public CraftingMasterwork() {
    super(ID);
    needs(PlatformNeed.emulatedFeature(EngineFeature.ITEM_STACK_LIMITS));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_ingot"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_chestplate"))
        .key("challenge_crafting_masterwork_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_chestplate"))
            .key("challenge_crafting_masterwork_500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_crafting_masterwork_50", "crafting.masterwork.pieces-forged", 50, 400);
    registerMilestone("challenge_crafting_masterwork_500", "crafting.masterwork.pieces-forged", 500, 1500);
  }

  @Override
  public void unregister() {
    shiftBatches.clear();
    pendingSingleMasterworks.clear();
    pendingSingleMisses.clear();
    super.unregister();
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    missStreaks.remove(player.uuid());
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, DURABILITY, ENCHANTMENTS, ATTRIBUTES);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getRollChance(level), 0), 1);
    statLore(v, Format.pc(getBonusPercent(level), 0), 2);
    statLore(v, Format.pc(clampChance(getConfig().enchantmentChance), 0), 3);
    v.addLore(TextFormat.LIGHT_PURPLE + "~ " + TextFormat.GRAY + Text.key("adapt.crafting.masterwork.lore4").resolve());
  }

  static double masterworkChance(double base, double factor, double max, double levelPercent) {
    return clampChance(Math.min(max, base + (levelPercent * factor)));
  }

  static double bonusPercent(double base, double factor, double levelPercent) {
    return Math.max(0.0D, base + (levelPercent * factor));
  }

  static double rolledBonusPercent(double maximum, double minimumFraction, double randomUnit) {
    double safeMaximum = Math.max(0.0D, maximum);
    double safeMinimumFraction = Math.max(0.0D, Math.min(1.0D, minimumFraction));
    double safeRandomUnit = Math.max(0.0D, Math.min(1.0D, randomUnit));
    double minimum = safeMaximum * safeMinimumFraction;
    return minimum + ((safeMaximum - minimum) * safeRandomUnit);
  }

  static int bonusDurability(int baseMaxDurability, double bonusPercent) {
    return Math.max(1, (int) Math.round(Math.max(1, baseMaxDurability) * bonusPercent));
  }

  static double clampChance(double chance) {
    return Math.max(0.0D, Math.min(1.0D, chance));
  }

  /** Masterwork: whether the next roll after {@code misses} missed rolls in a row is the one forced through. */
  static boolean pityDue(int misses, int every) {
    return every > 0 && misses + 1 >= every;
  }

  /** Masterwork: the missed rolls in a row after one more committed roll. */
  static int nextMisses(int misses, boolean landed) {
    return landed ? 0 : misses + 1;
  }

  public double getRollChance(int level) {
    return masterworkChance(getConfig().rollChanceBase, getConfig().rollChanceFactor, getConfig().rollChanceMax, getLevelPercent(level));
  }

  public double getBonusPercent(int level) {
    return bonusPercent(getConfig().bonusPercentBase, getConfig().bonusPercentFactor, getLevelPercent(level));
  }


  @Handle(priority = EventPriority.HIGHEST)
  public void on(CraftItemEvent e) {
    PlayerRef p = e.player();
    UUID playerId = p.uuid();
    shiftBatches.remove(playerId);
    pendingSingleMasterworks.remove(playerId);
    pendingSingleMisses.remove(playerId);
    if (e.action() == InventoryAction.NOTHING || e.action() == InventoryAction.CLONE_STACK) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    if (e.recipeKind() != CraftItemEvent.RecipeKind.SHAPED && e.recipeKind() != CraftItemEvent.RecipeKind.SHAPELESS) {
      return;
    }

    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || result.type().isAir()) {
      return;
    }

    if (!isGear(result)) {
      return;
    }

    boolean tool = isTool(result.type());
    ShiftBatch batch = null;
    if (e.click() == ClickKind.SHIFT_LEFT || e.click() == ClickKind.SHIFT_RIGHT) {
      Id recipeKey = e.recipeKey();
      if (recipeKey == null) {
        return;
      }
      ShiftBatch createdBatch = new ShiftBatch(new ShiftBatchSpec(result.type(), recipeKey, level), result);
      batch = createdBatch;
      shiftBatches.put(playerId, createdBatch);
      AdaptApi.scheduler().runGlobal(() -> shiftBatches.remove(playerId, createdBatch), 1);
    }

    boolean rolls = result.data().get(MASTERWORK_KEY) == null;
    ItemRef forged = forge(p, result, level, tool);
    boolean masterwork = forged != result;
    if (batch != null) {
      batch.expectMasterwork(masterwork);
      if (rolls) {
        batch.markRolled();
      }
    } else if (masterwork) {
      pendingSingleMasterworks.add(playerId);
      AdaptApi.scheduler().runGlobal(() -> pendingSingleMasterworks.remove(playerId), 1);
    } else if (rolls && masterworked(p)) {
      pendingSingleMisses.add(playerId);
      AdaptApi.scheduler().runGlobal(() -> pendingSingleMisses.remove(playerId), 1);
    }
    if (forged != result) {
      e.setCurrentItem(forged);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PrepareItemCraftEvent e) {
    PlayerRef p = e.player();

    ShiftBatch batch = shiftBatches.get(p.uuid());
    ItemRef result = e.result();
    if (batch == null || !batch.matches(e.recipeKind(), e.recipeKey(), result)) {
      return;
    }

    ItemRef prepared = batch.getPreparedResult();
    if (prepared == null && batch.isAwaitingNextResult()) {
      ItemRef baseResult = batch.createBaseResult(result.amount());
      boolean tool = isTool(baseResult.type());
      boolean rolls = baseResult.data().get(MASTERWORK_KEY) == null;
      prepared = forge(p, baseResult, batch.getLevel(), tool);
      batch.cachePreparedResult(prepared, prepared != baseResult);
      if (rolls) {
        batch.markRolled();
      }
    }
    if (prepared != null) {
      e.setResult(prepared.copy());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemCraftedEvent e) {
    PlayerRef p = e.player();
    ItemRef crafted = e.crafted();
    ShiftBatch batch = shiftBatches.get(p.uuid());
    boolean expectedMasterwork;
    boolean rolled;
    if (batch != null && batch.matchesType(crafted)) {
      rolled = batch.consumeRolled();
      expectedMasterwork = batch.consumeExpectedMasterwork();
      batch.awaitNextResult();
    } else {
      boolean missed = pendingSingleMisses.remove(p.uuid());
      expectedMasterwork = pendingSingleMasterworks.remove(p.uuid());
      rolled = expectedMasterwork || missed;
    }

    Byte flags = crafted == null || crafted.isEmpty() ? null : crafted.data().get(MASTERWORK_KEY);
    boolean landed = expectedMasterwork && flags != null && (flags & MASTERWORK_FLAG) != 0;
    if (rolled && masterworked(p)) {
      missStreaks.put(p.uuid(), nextMisses(missStreaks.getOrDefault(p.uuid(), 0), landed));
    }
    if (!landed) {
      return;
    }

    addStat(p, "crafting.masterwork.pieces-forged", 1);
    Mutations.landed(this, p);
    if (batch == null || batch.claimEffect()) {
      playForgeEffect(p, (flags & ATTRIBUTE_FLAG) != 0, (flags & ENCHANT_FLAG) != 0);
    }
  }

  /** Marks a tool, weapon or armor result with its crafter before it is taken; a piece already marked keeps its mark. */
  @Handle(priority = EventPriority.HIGH)
  public void stampCrafter(PrepareItemCraftEvent e) {
    ItemRef result = e.result();
    if (stampable(e.player(), result)) {
      ItemRef stamped = result.copy();
      Forging.stamp(stamped, e.player());
      e.setResult(stamped);
    }
  }

  /** Marks a smithing table result made by a crafter, as a crafted result is. */
  @Handle(priority = EventPriority.HIGHEST)
  public void stampCrafter(PrepareResultEvent e) {
    ItemRef result = e.result();
    if (e.kind() == InventoryKind.SMITHING && stampable(e.player(), result)) {
      ItemRef stamped = result.copy();
      Forging.stamp(stamped, e.player());
      e.setResult(stamped);
    }
  }

  private boolean stampable(PlayerRef player, @Nullable ItemRef result) {
    return result != null && !result.isEmpty() && !result.type().isAir() && isGear(result)
        && Forging.crafter(result) == null && hasCrafting(player);
  }

  private boolean hasCrafting(PlayerRef player) {
    if (getSkill() == null) {
      return false;
    }
    for (Adaptation<?> adaptation : getSkill().getAdaptations()) {
      if (adaptation.getActiveLevel(player) > 0) {
        return true;
      }
    }
    return false;
  }

  /** Who crafted {@code item}, from the mark a crafted tool, weapon or armor result carries; null without one. */
  public static @Nullable UUID crafter(ItemRef item) {
    return Forging.crafter(item);
  }

  /** Who made {@code item} a masterwork, by craft or reforge; null when it never became one. */
  public static @Nullable UUID maker(ItemRef item) {
    return item == null || item.isEmpty() ? null : item.data().get(MAKER_KEY);
  }

  /** The masterwork durability reserve left on {@code item}; 0 without one. */
  public static int reserve(ItemRef item) {
    Integer reserve = item == null || item.isEmpty() ? null : item.data().get(RESERVE_KEY);
    return reserve == null ? 0 : Math.max(0, reserve);
  }

  /** Lowers the reserve by {@code amount}, in place; false and unchanged when less than that is left. */
  public static boolean spendReserve(ItemRef item, int amount) {
    int reserve = reserve(item);
    if (amount <= 0 || reserve < amount) {
      return false;
    }
    updateReserve(item, reserve - amount);
    return true;
  }

  /** Reserve is consumable, unlike the rolled durability bonus. Keep its line visible on both item backends. */
  private static void updateReserve(ItemRef item, int amount) {
    List<String> lore = new ArrayList<>(item.lore());
    Integer previous = item.data().get(RESERVE_KEY);
    if (previous != null) {
      lore.remove(reserveLine(previous));
    }
    lore.add(reserveLine(amount));
    item.setLore(lore);
    item.data().set(RESERVE_KEY, amount);
  }

  private static String reserveLine(int amount) {
    return TextFormat.GOLD + Text.key("adapt.crafting.masterwork.reserve")
        .withMarkup("amount", TextFormat.GRAY + String.valueOf(amount)).resolve();
  }

  /** The bonus durability Masterwork put on {@code item}; 0 without a masterwork roll. */
  public static int bonusDurability(ItemRef item) {
    return item == null || item.isEmpty() ? 0 : bonusDurabilityOf(item);
  }

  /**
   * Runs the player's Masterwork roll once on {@code result}, in place, for results Masterwork's own craft handler
   * does not see. True when it became a masterwork; false when the roll missed, Masterwork does not run for the
   * player, the item does not wear or it was already rolled.
   */
  public boolean rollCraft(PlayerRef player, ItemRef result) {
    int level = getActiveLevel(player);
    if (level <= 0 || result == null || result.isEmpty() || items().maxDurability(result.type()) <= 0) {
      return false;
    }
    boolean rolls = result.data().get(MASTERWORK_KEY) == null;
    boolean landed = rolls && rolled(player, level) && forgeInto(player, result, level, isTool(result.type()), isGear(result));
    if (rolls && masterworked(player)) {
      missStreaks.put(player.uuid(), nextMisses(missStreaks.getOrDefault(player.uuid(), 0), landed));
    }
    return landed;
  }

  private boolean rolled(PlayerRef player, int level) {
    double strength = Mutations.strength(this, player);
    return ThreadLocalRandom.current().nextDouble() < clampChance(getRollChance(level) * strength)
        || masterworked(player) && pityDue(missStreaks.getOrDefault(player.uuid(), 0), getConfig().masterworkPityEvery);
  }

  private ItemRef forge(PlayerRef player, ItemRef result, int level, boolean tool) {
    if (result.data().get(MASTERWORK_KEY) != null || !rolled(player, level)) {
      return result;
    }
    ItemRef forged = result.copy();
    forgeInto(player, forged, level, tool, true);
    return forged;
  }

  private boolean forgeInto(PlayerRef player, ItemRef forged, int level, boolean tool, boolean gear) {
    double strength = Mutations.strength(this, player);
    int baseMax = Math.max(1, items().maxDurability(forged.type()));
    double rolledPercent = rolledBonusPercent(
        getBonusPercent(level) * strength,
        getConfig().bonusRollMinimumFraction,
        ThreadLocalRandom.current().nextDouble()
    );
    int bonus = preferenceEnabled(player, DURABILITY) ? bonusDurability(baseMax, rolledPercent) : 0;
    MaxDurability.set(forged, baseMax + bonus);

    boolean gotAttribute = gear && level >= getMaxLevel()
        && ThreadLocalRandom.current().nextDouble() < clampChance(getConfig().attributeChance * strength)
        && preferenceEnabled(player, ATTRIBUTES) && applyAttribute(forged, tool);
    boolean gotEnchant = ThreadLocalRandom.current().nextDouble() < clampChance(getConfig().enchantmentChance * strength)
        && preferenceEnabled(player, ENCHANTMENTS) && applyBeneficialEnchant(forged);

    List<String> lore = new ArrayList<>(forged.lore());
    lore.add(bonusLine(bonus));
    if (gotAttribute) {
      lore.add(edgeLine());
    }
    if (!stamp(forged, new CraftingDeclarations.Masterwork(bonus, gotAttribute, 0))) {
      forged.setLore(lore);
    }
    byte flags = MASTERWORK_FLAG;
    if (gotAttribute) {
      flags |= ATTRIBUTE_FLAG;
    }
    if (gotEnchant) {
      flags |= ENCHANT_FLAG;
    }
    forged.data().set(MASTERWORK_KEY, flags);
    forged.data().set(BONUS_KEY, bonus);
    forged.data().set(MAKER_KEY, player.uuid());
    updateReserve(forged, bonus);
    return true;
  }

  /** Which part of a masterwork piece a reforge keeps. */
  public enum ReforgeLock {
    NONE, DURABILITY, EDGE
  }

  /**
   * {@code gear} reforged with the player's Masterwork: the bonus durability rerolls and, at full level, the Masterwork
   * Edge rerolls, unless {@code lock} keeps one of them. Remaining durability is kept, enchantments are never added or
   * taken. Plain gear reforges once to gain a bonus and never again. Null when Masterwork does not run for the player,
   * the item is not gear or it was plain gear already reforged.
   */
  public ItemRef reforge(PlayerRef player, ItemRef gear, ReforgeLock lock, DoubleSupplier random) {
    return reforge(player, gear, lock, random, Bias.NONE);
  }

  /**
   * How a reforge leans: {@code floor} lifts the durability roll to at least that point of its range (1 is the top),
   * and {@code edge} makes the Masterwork Edge roll land where the Edge may be rolled at all.
   */
  public record Bias(double floor, boolean edge) {
    public static final Bias NONE = new Bias(0D, false);

    /** The stronger lean of the two. */
    public Bias and(Bias other) {
      return new Bias(Math.max(floor, other.floor), edge || other.edge);
    }
  }

  /** {@link #reforge(PlayerRef, ItemRef, ReforgeLock, DoubleSupplier)} leaning by {@code bias}. */
  public ItemRef reforge(PlayerRef player, ItemRef gear, ReforgeLock lock, DoubleSupplier random, Bias bias) {
    int level = getActiveLevel(player);
    boolean tool = isTool(gear.type());
    if (level <= 0 || !isGear(gear) || items().maxDurability(gear.type()) <= 0
        || (flags(gear) & CONVERTED_FLAG) != 0) {
      return null;
    }
    double strength = Mutations.strength(this, player);
    ItemRef reforged = gear.copy();
    int baseMax = Math.max(1, items().maxDurability(reforged.type()));
    int oldMax = MaxDurability.of(reforged);
    byte flags = flags(reforged);
    boolean masterwork = (flags & MASTERWORK_FLAG) != 0;
    int oldBonus = masterwork ? bonusDurabilityOf(reforged) : 0;
    boolean hadEdge = (flags & ATTRIBUTE_FLAG) != 0;

    double rolledPercent = rolledBonusPercent(getBonusPercent(level) * strength, getConfig().bonusRollMinimumFraction,
        Math.max(clampChance(bias.floor()), random.getAsDouble()));
    int bonus = lock == ReforgeLock.DURABILITY && masterwork ? oldBonus
        : preferenceEnabled(player, DURABILITY) ? bonusDurability(baseMax, rolledPercent) : 0;
    boolean edgeRoll = random.getAsDouble() < clampChance(getConfig().attributeChance * strength) || bias.edge();
    boolean edge = lock == ReforgeLock.EDGE ? hadEdge
        : level >= getMaxLevel() && edgeRoll && preferenceEnabled(player, ATTRIBUTES);

    int remaining = Math.max(1, oldMax - reforged.damage());
    int newMax = Math.max(1, oldMax - oldBonus) + bonus;
    MaxDurability.set(reforged, newMax);
    if (MaxDurability.perStack()) {
      reforged.setDamage(Math.max(0, newMax - Math.min(remaining, newMax)));
    }
    if (hadEdge && !edge) {
      reforged.removeAttributeModifier(tool ? Attributes.ATTACK_DAMAGE : Attributes.ARMOR, ATTRIBUTE_KEY);
    } else if (edge && !hadEdge) {
      applyAttribute(reforged, tool);
    }

    List<String> lore = new ArrayList<>(reforged.lore());
    if (masterwork) {
      lore.remove(bonusLine(oldBonus));
    }
    if (hadEdge) {
      lore.remove(edgeLine());
    }
    lore.add(bonusLine(bonus));
    if (edge) {
      lore.add(edgeLine());
    }
    if (!stamp(reforged,
        new CraftingDeclarations.Masterwork(bonus, edge, reforges(gear) + 1))) {
      reforged.setLore(lore);
    }
    byte reforgedFlags = (byte) (MASTERWORK_FLAG | (flags & ENCHANT_FLAG) | (edge ? ATTRIBUTE_FLAG : 0)
        | (masterwork ? 0 : CONVERTED_FLAG));
    reforged.data().set(MASTERWORK_KEY, reforgedFlags);
    reforged.data().set(BONUS_KEY, bonus);
    reforged.data().set(REFORGES_KEY, reforges(gear) + 1);
    reforged.data().set(MAKER_KEY, player.uuid());
    updateReserve(reforged, lock == ReforgeLock.DURABILITY && masterwork ? reserve(gear) : bonus);
    return reforged;
  }

  /** A piece's Masterwork bonus: its bonus durability as a share of the base durability, and whether it has the Edge. */
  public record Bonus(double durabilityShare, boolean edge) {
  }

  /** The Masterwork bonus of {@code gear}, or null when it has none. */
  public static @Nullable Bonus bonus(ItemRef gear) {
    if (gear == null || gear.isEmpty() || (flags(gear) & MASTERWORK_FLAG) == 0) {
      return null;
    }
    int baseMax = items().maxDurability(gear.type());
    if (baseMax <= 0) {
      return null;
    }
    return new Bonus(bonusDurabilityOf(gear) / (double) baseMax, (flags(gear) & ATTRIBUTE_FLAG) != 0);
  }

  /**
   * A copy of {@code gear} without its Masterwork bonus, keeping its enchantments and remaining durability, and marked
   * so a reforge never rolls it a new one; null when it has no bonus.
   */
  public static @Nullable ItemRef strip(ItemRef gear) {
    if (bonus(gear) == null) {
      return null;
    }
    ItemRef stripped = gear.copy();
    int oldMax = MaxDurability.of(stripped);
    int oldBonus = bonusDurabilityOf(stripped);
    int newMax = Math.max(1, oldMax - oldBonus);
    int remaining = Math.max(1, oldMax - stripped.damage());
    byte flags = flags(stripped);
    MaxDurability.set(stripped, newMax);
    if (MaxDurability.perStack()) {
      stripped.setDamage(Math.max(0, newMax - Math.min(remaining, newMax)));
    }
    List<String> lore = new ArrayList<>(stripped.lore());
    lore.remove(bonusLine(oldBonus));
    if ((flags & ATTRIBUTE_FLAG) != 0) {
      stripped.removeAttributeModifier(isTool(stripped.type()) ? Attributes.ATTACK_DAMAGE : Attributes.ARMOR, ATTRIBUTE_KEY);
      lore.remove(edgeLine());
    }
    boolean component = CraftingDeclarations.MASTERWORK.remove(stripped);
    Integer remainingReserve = stripped.data().get(RESERVE_KEY);
    if (remainingReserve != null) {
      lore.remove(reserveLine(remainingReserve));
      stripped.data().remove(RESERVE_KEY);
    }
    if (!component || remainingReserve != null) {
      stripped.setLore(lore);
    }
    stripped.data().set(MASTERWORK_KEY, (byte) ((flags & ENCHANT_FLAG) | CONVERTED_FLAG));
    stripped.data().remove(BONUS_KEY);
    return stripped;
  }

  /**
   * A copy of {@code gear} carrying {@code bonus}, scaled to its own base durability; null when it is not tool or armor
   * gear with durability, or already has a Masterwork bonus.
   */
  public @Nullable ItemRef apply(ItemRef gear, Bonus bonus) {
    if (gear == null || gear.isEmpty() || bonus(gear) != null || !isGear(gear) || items().maxDurability(gear.type()) <= 0) {
      return null;
    }
    ItemRef applied = gear.copy();
    boolean tool = isTool(applied.type());
    int baseMax = items().maxDurability(applied.type());
    int oldMax = MaxDurability.of(applied);
    int remaining = Math.max(1, oldMax - applied.damage());
    int extra = (int) Math.round(Math.max(0D, bonus.durabilityShare()) * baseMax);
    int newMax = oldMax + extra;
    MaxDurability.set(applied, newMax);
    if (MaxDurability.perStack()) {
      applied.setDamage(Math.max(0, newMax - Math.min(remaining, newMax)));
    }
    List<String> lore = new ArrayList<>(applied.lore());
    lore.add(bonusLine(extra));
    if (bonus.edge()) {
      applyAttribute(applied, tool);
      lore.add(edgeLine());
    }
    if (!stamp(applied,
        new CraftingDeclarations.Masterwork(extra, bonus.edge(), reforges(applied)))) {
      applied.setLore(lore);
    }
    byte flags = flags(applied);
    applied.data().set(MASTERWORK_KEY, (byte) (MASTERWORK_FLAG | (flags & (ENCHANT_FLAG | CONVERTED_FLAG))
        | (bonus.edge() ? ATTRIBUTE_FLAG : 0)));
    applied.data().set(BONUS_KEY, extra);
    return applied;
  }

  /** A seed fixed by the piece and its reforge count, so the same piece always offers the same rolls. */
  public static long reforgeSeed(ItemRef gear) {
    return Objects.hash(gear.type().toString(), reforges(gear), flags(gear), MaxDurability.of(gear),
        gear.enchantments());
  }

  /** The Masterwork Edge line and bonus durability of a piece, for a reforge preview. */
  public static String describe(ItemRef gear) {
    int bonus = bonusDurabilityOf(gear);
    return (flags(gear) & ATTRIBUTE_FLAG) != 0 ? bonusLine(bonus) + " " + edgeLine() : bonusLine(bonus);
  }

  /**
   * The bonus durability Masterwork rolled onto a piece, as recorded on it; for a piece rolled before that record, all
   * durability above the base. 0 without a Masterwork roll.
   */
  private static int bonusDurabilityOf(ItemRef gear) {
    if ((flags(gear) & MASTERWORK_FLAG) == 0) {
      return 0;
    }
    Integer recorded = gear.data().get(BONUS_KEY);
    return recorded != null ? Math.max(0, recorded)
        : Math.max(0, MaxDurability.of(gear) - items().maxDurability(gear.type()));
  }

  private static int reforges(ItemRef gear) {
    Integer count = gear.data().get(REFORGES_KEY);
    return count == null ? 0 : count;
  }

  private static byte flags(ItemRef gear) {
    Byte flags = gear.data().get(MASTERWORK_KEY);
    return flags == null ? 0 : flags;
  }

  private static String bonusLine(int bonus) {
    return TextFormat.AQUA + Text.key("adapt.crafting.masterwork.bonus").withMarkup("bonus", TextFormat.GRAY + String.valueOf(bonus)).resolve();
  }

  private static String edgeLine() {
    return TextFormat.LIGHT_PURPLE + Text.key("adapt.crafting.masterwork.attribute_tag").resolve();
  }

  private boolean applyAttribute(ItemRef item, boolean tool) {
    Id attribute = tool ? Attributes.ATTACK_DAMAGE : Attributes.ARMOR;
    double amount = tool ? getConfig().attackDamageBonus : getConfig().armorBonus;
    EquipmentSlotGroup slot = tool ? EquipmentSlotGroup.MAINHAND
        : PET_ARMOR.equals(item.type()) ? EquipmentSlotGroup.BODY : EquipmentSlotGroup.ARMOR;
    item.setAttributeModifier(attribute, new AttributeMod(ATTRIBUTE_KEY, amount, AttributeOperation.ADD_VALUE), slot);
    return true;
  }

  private boolean applyBeneficialEnchant(ItemRef item) {
    List<Id> candidates = new ArrayList<>();
    for (Id enchantment : AdaptApi.platform().host().registries().ids(RegistryKind.ENCHANTMENT)) {
      if (!enchantment.isMinecraft()
          || !BENEFICIAL_ENCHANTMENTS.contains(enchantment.path())
          || !items().canEnchant(enchantment, item)
          || conflictsWithExisting(item, enchantment)) {
        continue;
      }
      candidates.add(enchantment);
    }
    if (candidates.isEmpty()) {
      return false;
    }

    Id selected = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    item.setEnchantment(selected, Math.max(1, items().enchantmentMinLevel(selected)));
    return true;
  }

  private boolean conflictsWithExisting(ItemRef item, Id candidate) {
    for (Id existing : item.enchantments().keySet()) {
      if (items().enchantmentsConflict(existing, candidate)) {
        return true;
      }
    }
    return false;
  }

  private void playForgeEffect(PlayerRef p, boolean gotAttribute, boolean gotEnchant) {
    float chimePitch = gotAttribute ? 1.9F : gotEnchant ? 1.65F : 1.4F;
    cue(p.location().add(0, 1, 0), new FxCue(CraftingPairCues.MASTERWORK_ROLL, FxArgs.builder().flag("attribute", gotAttribute)
            .flag("enchant", gotEnchant).number("pitch", chimePitch).vector("direction", p.location().direction()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .burst(Particles.CRIT, 8, 0.2D)
            .particle(Particles.ENCHANT, 10, 0, 0.3D, 0, 0.4D, 0.4D)
            .chord(Sounds.BLOCK_ANVIL_USE, 0.5F, 1.3F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, chimePitch));
  }

  /** A tool, an armor piece, or wolf armor: the one pet body armor that wears down. */
  private static boolean isGear(ItemRef item) {
    return isTool(item.type()) || Armor.is(item) || PET_ARMOR.equals(item.type());
  }

  public static boolean isTool(Id type) {
    String name = type.path().toUpperCase(Locale.ROOT);
    return name.endsWith("_PICKAXE") || name.endsWith("_AXE") || name.endsWith("_SHOVEL")
        || name.endsWith("_HOE") || name.endsWith("_SWORD");
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  /**
   * Writes the masterwork component and gives the item its tier glint, bronze, silver or gold for a plain roll, an edge
   * and a reforge; false where components are not registered, so the caller writes lore instead.
   */
  public static boolean stamp(ItemRef item, CraftingDeclarations.Masterwork masterwork) {
    if (!CraftingDeclarations.MASTERWORK.write(item, masterwork)) {
      return false;
    }
    int tier = masterwork.reforges() > 0 ? 3 : masterwork.edge() ? 2 : 1;
    ItemVariants.apply(item, ItemVariants.MASTERWORK.get(tier - 1));
    return true;
  }

  @ConfigDescription("Each crafted tool and armor piece independently rolls variable bonus durability, a minor beneficial enchantment, and a full-level attribute bonus.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Chance to roll a masterwork piece at level 1.", impact = "Higher values roll bonus durability more often at low levels.")
    double rollChanceBase = 0.2;
    @ConfigDoc(value = "Additional masterwork roll chance gained across levels.", impact = "Higher values scale the roll chance more steeply.")
    double rollChanceFactor = 0.55;
    @ConfigDoc(value = "Maximum masterwork roll chance at full level.", impact = "Higher values raise the ceiling on the roll chance.")
    double rollChanceMax = 0.75;
    @ConfigDoc(value = "Fraction of base durability granted as a bonus at level 1.", impact = "Higher values grant more bonus durability even at low levels.")
    double bonusPercentBase = 0.1;
    @ConfigDoc(value = "Additional bonus durability fraction gained across levels.", impact = "Higher values scale the durability bonus more steeply.")
    double bonusPercentFactor = 0.4;
    @ConfigDoc(value = "Minimum fraction of the level-scaled durability bonus rolled by a masterwork piece.", impact = "Higher values make masterwork durability rolls more consistent and closer to their maximum.")
    double bonusRollMinimumFraction = 0.5;
    @ConfigDoc(value = "Chance for a masterwork piece to gain one compatible level-one beneficial enchantment.", impact = "Higher values add minor beneficial enchantments to masterwork gear more often.")
    double enchantmentChance = 0.1;
    @ConfigDoc(value = "Chance for a minor attribute bonus at full level.", impact = "Higher values roll the extra attribute bonus more often.")
    double attributeChance = 0.15;
    @ConfigDoc(value = "Attack damage granted by a masterwork tool attribute bonus.", impact = "Higher values make masterwork tools hit harder.")
    double attackDamageBonus = 1.0;
    @ConfigDoc(value = "Armor granted by a masterwork armor attribute bonus.", impact = "Higher values make masterwork armor more protective.")
    double armorBonus = 1.0;
    @ConfigDoc(value = "Masterwork: a roll that would miss for this many committed crafts in a row is forced through instead.", impact = "Lower values guarantee a Masterwork piece sooner; 0 turns the guarantee off.")
    int masterworkPityEvery = 5;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }

  static final class ShiftBatch {
    private final ShiftBatchSpec spec;
    private final ItemRef baseResult;
    private ItemRef preparedResult;
    private boolean awaitingNextResult;
    private boolean expectedMasterwork;
    private boolean effectClaimed;
    private boolean rolled;

    ShiftBatch(ShiftBatchSpec spec, ItemRef baseResult) {
      this.spec = spec;
      this.baseResult = baseResult.copy();
    }

    int getLevel() {
      return spec.level();
    }

    boolean matches(CraftItemEvent.RecipeKind kind, Id recipeKey, ItemRef result) {
      if (result == null || result.isEmpty() || !result.type().equals(spec.resultType())) {
        return false;
      }
      if (kind != CraftItemEvent.RecipeKind.SHAPED && kind != CraftItemEvent.RecipeKind.SHAPELESS) {
        return false;
      }
      return spec.recipeKey().equals(recipeKey);
    }

    boolean matchesType(ItemRef item) {
      return item != null && !item.isEmpty() && item.type().equals(spec.resultType());
    }

    ItemRef createBaseResult(int amount) {
      ItemRef created = baseResult.copy();
      created.setAmount(amount);
      return created;
    }

    void awaitNextResult() {
      preparedResult = null;
      awaitingNextResult = true;
    }

    boolean isAwaitingNextResult() {
      return awaitingNextResult;
    }

    void cachePreparedResult(ItemRef result, boolean masterwork) {
      preparedResult = result.copy();
      awaitingNextResult = false;
      expectedMasterwork = masterwork;
    }

    ItemRef getPreparedResult() {
      return preparedResult == null ? null : preparedResult.copy();
    }

    void expectMasterwork(boolean masterwork) {
      expectedMasterwork = masterwork;
    }

    boolean consumeExpectedMasterwork() {
      boolean expected = expectedMasterwork;
      expectedMasterwork = false;
      return expected;
    }

    void markRolled() {
      rolled = true;
    }

    /** Whether the result now committed was rolled; each roll is reported for one crafted result only. */
    boolean consumeRolled() {
      boolean was = rolled;
      rolled = false;
      return was;
    }

    boolean claimEffect() {
      if (effectClaimed) {
        return false;
      }
      effectClaimed = true;
      return true;
    }
  }

  record ShiftBatchSpec(Id resultType, Id recipeKey, int level) {
  }
}
