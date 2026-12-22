package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.item.TooltipPart;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Quarter-bottle doses drawn from a potion the player carries. The potion is the active one of a carried Alchemist's
 * Bandolier, else the one in the off hand; when the off hand holds a shield or a clock, the first potion in the hotbar.
 * A bottle gives four doses, then empties. The first dose opens the bottle: the bottle as brewed is stored whole in its
 * data and its visible potion is emptied, so it can no longer be drunk, thrown or brewed for its effects. An opened
 * bottle keeps its name and lists its effects and the doses left; the rest of its stack comes back as brewed when the
 * opened bottle runs dry.
 */
public final class BrewingDoses {
  private static final int QUARTERS = 4;
  private static final DataKey<Integer> USED = DataKey.adapt("brewing_quarters_used", DataCodecs.INT);
  private static final DataKey<String> OPENED = DataKey.adapt("brewing_opened_bottle", DataCodecs.STRING);
  private static final Set<Id> BOTTLES = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final Set<Id> OFF_HAND_TOOLS = Set.of(Id.minecraft("shield"), Id.minecraft("clock"));
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final int HOTBAR = 9;
  private static final DataKey<Integer> METERED = DataKey.adapt("brewing_metered_uses", DataCodecs.INT);
  private static final Set<String> UNREADABLE = ConcurrentHashMap.newKeySet();
  private static final Map<Id, BiConsumer<PlayerRef, List<EffectInstance>>> TAKE_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<Id, DoseListener> DOSE_LISTENERS = new ConcurrentHashMap<>();

  private BrewingDoses() {
  }

  /** The potion a dose would come from, or null when the player carries none in the right place. */
  public static @Nullable Dose find(PlayerRef player) {
    AlchemistsBandolier.Loaded loaded = AlchemistsBandolier.find(player);
    Dose carried = loaded == null ? null : dose(player, loaded);
    if (carried != null) {
      return carried;
    }
    ItemRef offHand = player.inventory().offHand();
    if (offHand != null && !offHand.isEmpty() && OFF_HAND_TOOLS.contains(offHand.type())) {
      return hotbar(player, (ItemRef item, Dose dose) -> true);
    }
    return dose(offHand, player.inventory()::setOffHand);
  }

  /**
   * The first dose whose effects pass {@code match}: the active potion of a carried Alchemist's Bandolier, else the off
   * hand, else the first bottle in the hotbar the player brewed; null when none passes.
   */
  public static @Nullable Dose find(PlayerRef player, Predicate<List<EffectInstance>> match) {
    AlchemistsBandolier.Loaded loaded = AlchemistsBandolier.find(player);
    Dose carried = loaded == null ? null : dose(player, loaded);
    if (carried != null && match.test(carried.effects())) {
      return carried;
    }
    Dose offHand = dose(player.inventory().offHand(), player.inventory()::setOffHand);
    if (offHand != null && match.test(offHand.effects())) {
      return offHand;
    }
    return hotbar(player, (ItemRef item, Dose dose) -> Brews.brewedBy(item, player) && match.test(dose.effects()));
  }

  /** The first dose whose effects pass {@code match} in every loaded Bandolier slot, then the player's own brews in the hotbar. */
  public static @Nullable Dose findCarried(PlayerRef player, Predicate<List<EffectInstance>> match) {
    for (AlchemistsBandolier.Loaded loaded : AlchemistsBandolier.slots(player, (ItemRef potion) -> true, Integer.MAX_VALUE)) {
      Dose dose = dose(player, loaded);
      if (dose != null && match.test(dose.effects())) {
        return dose;
      }
    }
    return hotbar(player, (ItemRef item, Dose dose) -> Brews.brewedBy(item, player) && match.test(dose.effects()));
  }

  /** The first dosable potion {@code potion} accepts in every loaded Bandolier slot, then the off hand, then the hotbar. */
  public static @Nullable Dose findMatching(PlayerRef player, Predicate<ItemRef> potion) {
    for (AlchemistsBandolier.Loaded loaded : AlchemistsBandolier.slots(player, potion, 1)) {
      Dose dose = dose(player, loaded);
      if (dose != null) {
        return dose;
      }
    }
    ItemRef offHand = player.inventory().offHand();
    Dose dose = offHand != null && potion.test(offHand) ? dose(offHand, player.inventory()::setOffHand) : null;
    return dose != null ? dose : hotbar(player, (ItemRef item, Dose found) -> potion.test(item));
  }

  /** The effects one dose of {@code bottle} gives, opened or not; empty when no dose can be drawn from it. */
  public static List<EffectInstance> effects(@Nullable ItemRef bottle) {
    Dose dose = dose(bottle, (ItemRef after) -> {
    });
    return dose == null ? List.of() : dose.effects();
  }

  /**
   * Counts one use against the dose's bottle and takes a quarter every {@code usesPerQuarter} uses; the count lives
   * on the bottle, so swapping bottles never skips a quarter. True when this use took one.
   */
  public static boolean spend(PlayerRef player, Dose dose, int usesPerQuarter) {
    ItemRef bottle = dose.bottle();
    int uses = bottle.data().getOrDefault(METERED, 0) + 1;
    if (uses >= usesPerQuarter) {
      bottle.data().remove(METERED);
      take(player, dose);
      return true;
    }
    bottle.data().set(METERED, uses);
    dose.put().accept(bottle);
    return false;
  }

  /** Takes a quarter and gives its effects to the player, each lasting {@code durationMultiplier} times as long. */
  public static void takeQuiet(PlayerRef player, Dose dose, double durationMultiplier) {
    List<EffectInstance> stretched = new ArrayList<>(dose.effects().size());
    for (EffectInstance effect : dose.effects()) {
      stretched.add(Brews.stretched(effect, durationMultiplier));
    }
    take(player, dose);
    Brews.apply(player, stretched, null);
  }

  /** Tells {@code listener} which effects every quarter taken gives, under {@code source}, replacing its earlier listener. */
  public static void onTake(Id source, BiConsumer<PlayerRef, List<EffectInstance>> listener) {
    TAKE_LISTENERS.put(source, listener);
  }

  /** Tells {@code listener} about every brew {@link #doseTarget} applies to a creature, under {@code source}. */
  public static void onDose(Id source, DoseListener listener) {
    DOSE_LISTENERS.put(source, listener);
  }

  /**
   * Applies a dose's effects to {@code target} by {@link Brews#dose}'s rules and reports what it got to the
   * {@link #onDose} listeners.
   */
  public static void doseTarget(Adaptation<?> gate, PlayerRef player, LivingRef target, List<EffectInstance> effects) {
    if (target.uuid().equals(player.uuid())) {
      return;
    }
    Brews.dose(gate, player, target, effects);
    boolean harmable = gate.canDamageTarget(player, target);
    List<EffectInstance> given = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      if (harmable || !Brews.harmful(effect.type())) {
        given.add(effect);
      }
    }
    for (DoseListener listener : DOSE_LISTENERS.values()) {
      listener.dosed(player, target, given);
    }
  }

  /** Hears every brew the dose path applies to a creature. */
  @FunctionalInterface
  public interface DoseListener {
    void dosed(PlayerRef player, LivingRef target, List<EffectInstance> effects);
  }

  /** Whether {@code item} is a bottle a dose was already drawn from. */
  public static boolean opened(ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(OPENED);
  }

  /** Whether a dose could be drawn from {@code item}. */
  public static boolean dosable(ItemRef item) {
    return dose(item, (ItemRef after) -> {
    }) != null;
  }

  /**
   * Every effect a potion gives, once per type: its base type's effects, then its custom effects. A custom effect
   * replaces a base effect of the same type, as a lengthened potion keeps its base and carries the longer copy.
   */
  public static List<EffectInstance> effects(PotionContents potion) {
    List<EffectInstance> effects = new ArrayList<>();
    if (potion.potion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(potion.potion())) {
        if (potion.customEffects().stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
          effects.add(base);
        }
      }
    }
    effects.addAll(potion.customEffects());
    return effects;
  }

  /** Uses up a quarter of the dose's bottle; the fourth quarter leaves an empty glass bottle. */
  public static void take(PlayerRef player, Dose dose) {
    ItemRef bottle = dose.bottle();
    ItemRef brewed = brewed(bottle);
    if (brewed == null) {
      return;
    }
    int used = bottle.data().getOrDefault(USED, 0) + 1;
    ItemRef after;
    if (used < QUARTERS) {
      if (!bottle.data().has(OPENED)) {
        open(bottle, brewed);
      }
      bottle.data().set(USED, used);
      if (!BrewingDeclarations.DOSES.write(bottle, QUARTERS - used)) {
        label(bottle, brewed, used);
      }
      ItemVariants.apply(bottle, ItemVariants.DOSES.get(Math.max(0, Math.min(ItemVariants.DOSES.size(), QUARTERS - used) - 1)));
      after = bottle;
    } else if (bottle.amount() > 1) {
      after = brewed.copyWithAmount(bottle.amount() - 1);
      if (dose.drinkable()) {
        giveBack(player, AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
      }
    } else {
      after = dose.drinkable() ? AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1)
          : AdaptApi.platform().host().items().empty();
    }
    dose.put().accept(after);
    for (BiConsumer<PlayerRef, List<EffectInstance>> listener : TAKE_LISTENERS.values()) {
      listener.accept(player, dose.effects());
    }
  }

  /** The original custom name, including the name on the saved bottle once opened. */
  public static @Nullable String customName(ItemRef potion) {
    return contents(potion).name();
  }

  /** The name a potion goes by: its custom name, else its vanilla potion name, else its first effect; null if none. */
  public static @Nullable String name(ItemRef potion) {
    ItemRef brewed = brewed(potion);
    PotionContents contents = brewed == null ? null : brewed.potionContents().orElse(null);
    if (contents == null) {
      return null;
    }
    if (contents.name() != null) {
      return contents.name();
    }
    Id base = contents.potion();
    if (base != null && base.namespace().equals("minecraft")) {
      return "<lang:item.minecraft." + brewed.type().path() + ".effect."
          + base.path().replaceFirst("^(long|strong)_", "") + ">";
    }
    List<EffectInstance> effects = effects(contents);
    if (effects.isEmpty()) {
      return null;
    }
    Id effect = effects.getFirst().type();
    return "<lang:effect." + effect.namespace() + "." + effect.path() + ">";
  }

  private static @Nullable Dose dose(PlayerRef player, AlchemistsBandolier.Loaded loaded) {
    return dose(loaded.potion(), (ItemRef after) -> loaded.bandolier().replace(player, loaded, after));
  }

  private static @Nullable Dose hotbar(PlayerRef player, BiPredicate<ItemRef, Dose> accept) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      int hotbarSlot = slot;
      ItemRef item = player.inventory().item(slot);
      Dose dose = dose(item, (ItemRef after) -> player.inventory().setItem(hotbarSlot, after));
      if (dose != null && accept.test(item, dose)) {
        return dose;
      }
    }
    return null;
  }

  private static @Nullable Dose dose(@Nullable ItemRef item, Consumer<ItemRef> put) {
    if (item == null || item.isEmpty() || !BOTTLES.contains(item.type())) {
      return null;
    }
    if (item.potionContents().isEmpty()) {
      return null;
    }
    PotionContents contents = contents(item);
    if (!SkillBrewing.isBrewed(contents)) {
      return null;
    }
    List<EffectInstance> effects = effects(contents);
    return effects.isEmpty() ? null : new Dose(item, effects, put);
  }

  /** The bottle's potion as brewed, read back from stored data once the bottle is opened. */
  private static PotionContents contents(ItemRef bottle) {
    ItemRef brewed = brewed(bottle);
    return brewed == null ? PotionContents.EMPTY : brewed.potionContents().orElse(PotionContents.EMPTY);
  }

  /** A single bottle as brewed: a copy of it until opened, else the stored one; null when that cannot be read. */
  private static @Nullable ItemRef brewed(ItemRef bottle) {
    String stored = bottle.data().get(OPENED);
    if (stored != null) {
      try {
        List<ItemRef> items = AdaptApi.platform().host().items().deserializeItems(Base64.getDecoder().decode(stored));
        if (items.size() == 1 && !items.getFirst().isEmpty()) {
          return items.getFirst();
        }
      } catch (IllegalArgumentException | IllegalStateException unreadable) {
        if (UNREADABLE.add(stored)) {
          AdaptApi.log().warn("An opened potion's stored bottle could not be read, leaving it as is: " + stored);
        }
      }
      return null;
    }
    return bottle.copyWithAmount(1);
  }

  private static void open(ItemRef bottle, ItemRef brewed) {
    PotionContents contents = brewed.potionContents().orElse(PotionContents.EMPTY);
    bottle.data().set(OPENED, Base64.getEncoder().encodeToString(
        AdaptApi.platform().host().items().serializeItems(List.of(brewed.copyWithAmount(1)))));
    bottle.setPotionContents(PotionContents.EMPTY.withColor(contents.color()).withName(name(brewed)));
    bottle.hideTooltip(TooltipPart.POTION_EFFECTS);
  }

  private static void label(ItemRef bottle, ItemRef brewed, int used) {
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<String> lore = new ArrayList<>();
    for (EffectInstance effect : effects(brewed.potionContents().orElse(PotionContents.EMPTY))) {
      Id type = effect.type();
      StringBuilder line = new StringBuilder(registries.effectCategory(type) == EffectCategory.HARMFUL ? "<red>" : "<blue>")
          .append("<lang:effect.").append(type.namespace()).append('.').append(type.path()).append('>');
      if (effect.amplifier() > 0) {
        line.append(" <lang:potion.potency.").append(effect.amplifier()).append('>');
      }
      if (effect.isInfinite()) {
        line.append(" (<lang:effect.duration.infinite>)");
      } else if (effect.durationTicks() > 20) {
        line.append(" (").append(duration(effect.durationTicks() / 20)).append(')');
      }
      lore.add(line.toString());
    }
    lore.add("<gray>" + Text.key("adapt.brewing.doses.left").withMarkup("left", Integer.toString(QUARTERS - used)).withMarkup("total", Integer.toString(QUARTERS)).resolve());
    bottle.setLore(lore);
  }

  private static String duration(int seconds) {
    int hours = seconds / 3600;
    return hours > 0 ? "%d:%02d:%02d".formatted(hours, seconds / 60 % 60, seconds % 60)
        : "%02d:%02d".formatted(seconds / 60, seconds % 60);
  }

  private static void giveBack(PlayerRef player, ItemRef item) {
    List<ItemRef> overflow = player.inventory().addItem(item);
    if (overflow == null) {
      return;
    }
    for (ItemRef rest : overflow) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  /** A potion to draw from: the bottle, the effects one dose gives, and where the bottle goes back after a dose. */
  public record Dose(ItemRef bottle, List<EffectInstance> effects, Consumer<ItemRef> put) {
    boolean drinkable() {
      return bottle.type().equals(Id.minecraft("potion"));
    }
  }
}
