package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Brewing leading Enchanting, first ability: an enchanted book brewed into a finished potion is spent, and the bottles
 * gain the effect matching its enchantment for the potion's whole length. From the top level a book carrying two
 * matching enchantments adds both, and a book at its enchantment's maximum adds the effect one level higher.
 */
public final class EnchantedVials extends PairAbility<EnchantedVials.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final int INGREDIENT_SLOT = 3;
  private static final List<Potions.Type> BOTTLES = List.of(Potions.Type.REGULAR, Potions.Type.SPLASH,
      Potions.Type.LINGERING);
  private static final List<String> BASES = List.of("swiftness", "long_swiftness", "strong_swiftness", "strength",
      "long_strength", "strong_strength", "regeneration", "long_regeneration", "strong_regeneration", "fire_resistance",
      "long_fire_resistance", "night_vision", "long_night_vision", "water_breathing", "long_water_breathing", "leaping",
      "long_leaping", "strong_leaping", "invisibility", "long_invisibility", "slow_falling", "long_slow_falling",
      "healing", "strong_healing", "harming", "strong_harming", "poison", "long_poison", "strong_poison", "weakness",
      "long_weakness", "slowness", "long_slowness", "strong_slowness", "turtle_master", "long_turtle_master",
      "strong_turtle_master");
  private static final Map<Id, Id> GIFTS = Map.of(
      Id.minecraft("sharpness"), Id.minecraft("strength"),
      Id.minecraft("protection"), Id.minecraft("resistance"),
      Id.minecraft("feather_falling"), Id.minecraft("slow_falling"),
      Id.minecraft("respiration"), Id.minecraft("water_breathing"),
      Id.minecraft("fire_protection"), Id.minecraft("fire_resistance"),
      Id.minecraft("efficiency"), Id.minecraft("haste"),
      Id.minecraft("depth_strider"), Id.minecraft("dolphins_grace"));

  public EnchantedVials(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bookshelf"));
    for (Potions.Type type : BOTTLES) {
      for (String base : BASES) {
        ItemRef potion = Potions.vanilla(type, Id.minecraft(base));
        registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-vial-" + type.name().toLowerCase() + "-"
            + base.replace('_', '-')), BOOK, potion, potion.copy(), 400, 20));
      }
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(level >= getConfig().secondBookFromLevel ? getConfig().mostAddedEffects : 1), 1);
    statLore(v, level >= getConfig().topBookAmplifierFromLevel ? "I / II" : "I", 2);
  }

  /**
   * A stand takes no book by itself, so a book gets in only as the ingredient clicked into an empty slot: that book
   * is the one that brews, and one with nothing to give is refused there.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(InventoryClickEvent e) {
    ItemRef book = e.cursor();
    if (e.viewKind() != InventoryKind.BREWING || e.clickedKind() != InventoryKind.BREWING || e.rawSlot() != INGREDIENT_SLOT
        || book == null || !BOOK.equals(book.type())) {
      return;
    }
    Optional<BlockRef> stand = e.player().openContainerBlock();
    if (stand.isEmpty() || !stand.get().brewingStand().map((BrewingStandRef inside) -> inside.ingredient().isEmpty()).orElse(false)) {
      return;
    }
    int level = getActiveLevel(e.player());
    if (level > 0 && gifts(book, level).isEmpty()) {
      e.setCancelled(true);
    }
  }

  /** The stand used the book up before anyone could take its gift, so a brew that gave nothing hands the book back. */
  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    if (StandBrews.recipe(this, e) == null) {
      return;
    }
    ItemRef book = e.ingredient();
    if (book == null || !BOOK.equals(book.type()) || book.amount() != 1) {
      return;
    }
    PlayerRef brewer = StandBrews.brewer(e);
    boolean given = brewer != null && getActiveLevel(brewer) > 0
        && fire(brewer, null, e.block().center(), false, new Vial(e, book));
    if (!given) {
      StandBrews.stand(e).ifPresent((BrewingStandRef stand) -> giveBack(e.block(), stand, book));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vial vial = context(Vial.class);
    BrewingRecipe recipe = vial == null ? null : StandBrews.recipe(this, vial.event());
    Optional<BrewingStandRef> stand = vial == null ? Optional.empty() : StandBrews.stand(vial.event());
    List<Gift> gifts = vial == null ? List.of() : gifts(vial.book(), use.level());
    if (recipe == null || stand.isEmpty() || gifts.isEmpty()) {
      return Outcome.MISSED;
    }
    int bottles = 0;
    int added = 0;
    for (int slot : StandBrews.filled(stand.get(), recipe)) {
      ItemRef bottle = stand.get().bottle(slot);
      List<EffectInstance> effects = Brews.effects(bottle);
      Set<Id> present = new HashSet<>();
      int longest = 0;
      for (EffectInstance effect : effects) {
        present.add(effect.type());
        longest = Math.max(longest, Brews.instant(effect.type()) ? 0 : effect.durationTicks());
      }
      int ticks = longest > 0 ? longest : getConfig().instantPotionTicks;
      List<EffectInstance> custom = new ArrayList<>(bottle.potionContents().orElseThrow().customEffects());
      List<String> written = new ArrayList<>(gifts.size());
      for (Gift gift : gifts) {
        if (present.add(gift.effect())) {
          custom.add(EffectInstance.of(gift.effect(), ticks, gift.amplifier()).withParticles(true));
          written.add(gift.effect().toString());
        }
      }
      if (written.isEmpty()) {
        continue;
      }
      Brews.setEffects(bottle, custom);
      BrewingDeclarations.VIAL_ENCHANT.write(bottle, String.join(",", written));
      stand.get().setBottle(slot, bottle);
      bottles++;
      added = Math.max(added, written.size());
    }
    if (bottles == 0) {
      return Outcome.MISSED;
    }
    FxArgs args = FxArgs.builder().integer("bottles", bottles).integer("gifts", added)
        .color("potion", BrewFx.color(gifts.getFirst().effect())).build();
    cue(use.center(), new FxCue(BrewingDeclarations.Cues.VIAL_GLINT, args), FxPriority.TRANSITION, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.ENCHANT, getConfig().fallbackGlyphs, 0D, 0.6D, 0D, 0.3D, 1D)
            .sound(Id.minecraft("block.enchantment_table.use"), 0.6F, 1.2F));
    return Outcome.QUIET;
  }

  private static void giveBack(BlockRef block, BrewingStandRef stand, ItemRef book) {
    if (stand.ingredient().isEmpty()) {
      stand.setIngredient(book);
    } else {
      block.world().dropItemNaturally(block.center().position(), book);
    }
  }

  private record Vial(AdaptBrewCompleteEvent event, ItemRef book) {
  }

  /** One effect a book adds, at the level it adds it. */
  record Gift(Id effect, int amplifier) {
  }

  /**
   * The effects {@code book} adds at {@code level}: its matching enchantments, highest first, one effect each, as
   * many as the level allows. A book at its enchantment's maximum adds amplifier II from the top-book level, except
   * for the effects held at I.
   */
  List<Gift> gifts(ItemRef book, int level) {
    List<Map.Entry<Id, Integer>> matching = new ArrayList<>();
    for (Map.Entry<Id, Integer> entry : book.storedEnchantments().entrySet()) {
      if (GIFTS.containsKey(entry.getKey()) && entry.getValue() > 0) {
        matching.add(entry);
      }
    }
    matching.sort(Comparator.comparingInt((Map.Entry<Id, Integer> entry) -> entry.getValue()).reversed()
        .thenComparing((Map.Entry<Id, Integer> entry) -> entry.getKey().toString()));
    int most = level >= getConfig().secondBookFromLevel ? getConfig().mostAddedEffects : 1;
    List<Gift> gifts = new ArrayList<>(most);
    Set<Id> seen = new HashSet<>();
    for (Map.Entry<Id, Integer> entry : matching) {
      Id effect = GIFTS.get(entry.getKey());
      if (gifts.size() >= most || !seen.add(effect)) {
        continue;
      }
      boolean top = level >= getConfig().topBookAmplifierFromLevel
          && entry.getValue() >= AdaptApi.platform().host().registries().enchantmentMaxLevel(entry.getKey())
          && !getConfig().heldAtLevelOne.contains(effect.toString());
      gifts.add(new Gift(effect, top ? 1 : 0));
    }
    return gifts;
  }

  @ConfigDescription("An enchanted book brewed into your potions adds its matching effect for the potion's whole length.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks an added effect lasts on a potion with no lasting effect of its own, such as Healing.", impact = "Higher values give instant potions a longer added effect.")
    int instantPotionTicks = 1800;
    @ConfigDoc(value = "Mutation level from which a book with two matching enchantments adds both effects.", impact = "Lower values give the second added effect sooner.")
    int secondBookFromLevel = 3;
    @ConfigDoc(value = "Most effects one brew adds to a bottle.", impact = "Higher values stack more added effects on one potion.")
    int mostAddedEffects = 2;
    @ConfigDoc(value = "Mutation level from which a book at its enchantment's maximum adds the effect at level II.", impact = "Lower values give stronger added effects sooner.")
    int topBookAmplifierFromLevel = 3;
    @ConfigDoc(value = "Effects that are always added at level I, whatever the book.", impact = "Removing an id lets a top book add it at level II.")
    List<String> heldAtLevelOne = List.of("minecraft:resistance");
    @ConfigDoc(value = "Enchant glyph particles a plain client sees drift into the stand.", impact = "Higher values draw a thicker swirl.")
    int fallbackGlyphs = 24;
  }
}
