package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.Armor;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Brewing, third ability: an armor piece crafted with a beneficial potion is steeped in it, and when
 * its wearer is hit the piece can give a few seconds of that effect.
 */
public final class SteepedLining extends PairAbility<SteepedLining.Config> {
  static final Id RECIPE = Id.adapt("crafting-steeped-lining");
  private static final DataKey<String> STEEPED = DataKey.adapt("steeped_lining", DataCodecs.STRING);
  private static final Id POTION = Id.minecraft("potion");
  private static final Set<String> BENEFICIAL = Set.of("speed", "haste", "strength", "instant_health", "jump_boost",
      "regeneration", "resistance", "fire_resistance", "water_breathing", "invisibility", "night_vision",
      "health_boost", "absorption", "saturation", "luck", "slow_falling", "conduit_power", "dolphins_grace");
  private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  /** When each worn piece may give its effect again, kept through a quit so a relog does not reset it. */
  private final Map<UUID, long[]> ready = new ConcurrentHashMap<>();

  public SteepedLining(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_chestplate"));
    Set<Id> armor = new LinkedHashSet<>();
    for (String material : List.of("leather", "chainmail", "iron", "golden", "diamond", "netherite")) {
      for (String piece : List.of("helmet", "chestplate", "leggings", "boots")) {
        armor.add(Id.minecraft(material + "_" + piece));
      }
    }
    ItemRef potion = AdaptApi.platform().host().items().create(POTION, 1);
    registerRecipe(RecipeSpec.shapeless(RECIPE, List.of(new Ingredient.AnyOf(armor),
            new Ingredient.Matching(POTION, potion, (ItemRef item) -> beneficial(item) != null)),
        AdaptApi.platform().host().items().create(Id.minecraft("leather_chestplate"), 1)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    ready.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    ready.values().removeIf((long[] until) -> Arrays.stream(until).allMatch((long at) -> at <= now));
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PrepareItemCraftEvent e) {
    if (RECIPE.equals(e.recipeKey())) {
      ItemRef steeped = getActiveLevel(e.player()) > 0 ? steeped(e.matrix()) : null;
      e.setResult(steeped == null ? AdaptApi.platform().host().items().empty() : steeped);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    if (RECIPE.equals(e.recipeKey()) && steeped(e.matrix()) != null && !Refunds.takes(e)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && steepedWorn(player) && getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  private static boolean steepedWorn(PlayerRef player) {
    for (EquipmentSlot slot : WORN) {
      ItemRef piece = player.inventory().armor(slot);
      if (piece != null && !piece.isEmpty() && piece.data().get(STEEPED) != null) {
        return true;
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    long[] cooldowns = ready.computeIfAbsent(player.uuid(), (UUID id) -> new long[WORN.size()]);
    for (int index = 0; index < WORN.size(); index++) {
      ItemRef piece = player.inventory().armor(WORN.get(index));
      EffectInstance effect = piece == null || piece.isEmpty() ? null : FoodMarks.read(piece.data().get(STEEPED));
      if (effect == null || cooldowns[index] > now
          || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
        continue;
      }
      cooldowns[index] = now + getConfig().pieceCooldownMillis;
      player.addEffect(EffectInstance.of(effect.type(), getConfig().effectTicks, effect.amplifier()));
      return Outcome.INSTANT;
    }
    return Outcome.MISSED;
  }

  /** The armor in {@code matrix} steeped in the potion beside it, or null. */
  @Nullable ItemRef steeped(List<ItemRef> matrix) {
    ItemRef armor = null;
    EffectInstance effect = null;
    for (ItemRef cell : matrix) {
      if (cell == null || cell.isEmpty()) {
        continue;
      }
      if (Armor.is(cell)) {
        armor = cell;
      } else {
        effect = beneficial(cell);
      }
    }
    if (armor == null || effect == null) {
      return null;
    }
    ItemRef steeped = armor.copyWithAmount(1);
    steeped.data().set(STEEPED, FoodMarks.write(effect));
    List<String> lore = new ArrayList<>(steeped.lore());
    lore.add(TextFormat.AQUA + effect.type().path().replace('_', ' '));
    steeped.setLore(lore);
    return steeped;
  }

  private static @Nullable EffectInstance beneficial(ItemRef potion) {
    for (EffectInstance effect : FoodMarks.effects(potion)) {
      if (BENEFICIAL.contains(effect.type().path())) {
        return effect;
      }
    }
    return null;
  }

  @ConfigDescription("Armor crafted with a beneficial potion holds a little of it and can give its wearer that effect when hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per hit a steeped piece gives its effect at levels 1, 2 and 3.", impact = "Higher values give the effect more often.")
    double[] chanceByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Ticks of the effect a steeped piece gives.", impact = "Higher values last longer.")
    int effectTicks = 100;
    @ConfigDoc(value = "Milliseconds before the same piece can give its effect again.", impact = "Lower values let pieces trigger more often.")
    long pieceCooldownMillis = 30_000L;
  }
}
