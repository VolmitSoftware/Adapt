package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.crafting.LedgerWorkbench;
import art.arcane.adapt.content.adaptation.crafting.upgraded.ArtisansLedger;
import art.arcane.adapt.content.adaptation.crafting.upgraded.FieldWorkshop;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Crafting, first ability: eight arrows around a tip crop make eight tipped arrows at a crafting
 * table, the effect set by the crop and its length by the crafter's level. With Field Workshop and an Artisan's Ledger
 * carried, a sneaking right-click with the crop crafts up to a stack of them anywhere.
 */
public final class Fieldfletch extends PairAbility<Fieldfletch.Config> {
  static final String RECIPE_PREFIX = "herbalism-fieldfletch-";
  static final List<String> CROPS = List.of("poisonous_potato", "sweet_berries", "glow_berries", "nether_wart",
      "chorus_fruit");
  static final Id TIPPED = Id.minecraft("tipped_arrow");
  private static final Id ARROW = Id.minecraft("arrow");
  private static final DataKey<String> TIP = DataKey.adapt("fieldfletch_tip", DataCodecs.STRING);
  /** Vanilla tipped arrows give an eighth of their contents' duration on hit. */
  private static final int ARROW_DURATION_SHARE = 8;
  private static final int TICKS_PER_SECOND = 20;
  private static final int HIGHEST_AMPLIFIER = 1;
  private static final double MOST_LEVITATION_SECONDS = 4D;
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int ARROWS_PER_CRAFT = 8;

  private final ThreadLocal<String> asked = new ThreadLocal<>();
  private final Map<UUID, Fletched> pending = new ConcurrentHashMap<>();
  private final List<Subscription> hooks;

  public Fieldfletch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    for (String crop : CROPS) {
      registerRecipe(RecipeSpec.shaped(recipe(crop), List.of("AAA", "ACA", "AAA"),
          Map.of('A', Ingredient.of(ARROW), 'C', Ingredient.of(Id.minecraft(crop))), tipped(crop, 1, false)));
      registerPairItem(crop + "_arrow", () -> tipped(crop, 1, false));
    }
    hooks = List.of(ArtisansLedger.onResult(this::ledgerResult), LedgerWorkbench.addStepResolver(this::steps));
  }

  static Id recipe(String crop) {
    return Id.adapt(RECIPE_PREFIX + crop.replace('_', '-'));
  }

  private static @Nullable String cropOf(@Nullable Id recipe) {
    if (recipe == null || !Id.ADAPT.equals(recipe.namespace()) || !recipe.path().startsWith(RECIPE_PREFIX)) {
      return null;
    }
    String crop = recipe.path().substring(RECIPE_PREFIX.length()).replace('-', '_');
    return CROPS.contains(crop) ? crop : null;
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    hooks.forEach(Subscription::cancel);
    pending.clear();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Tip poison = getConfig().tips.get("poisonous_potato");
    statLore(v, poison == null ? Format.duration(0L, 0) : Format.duration(seconds(poison, level) * 1000L, 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    String crop = cropOf(e.recipeKey());
    if (crop != null) {
      int level = getActiveLevel(e.player());
      e.setResult(level > 0 ? arrows(crop, level) : AdaptApi.platform().host().items().empty());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    String crop = cropOf(e.recipeKey());
    if (crop != null && !e.isCancelled() && e.currentItem() != null && !e.currentItem().isEmpty()
        && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.player().location(), false, new Fletched(crop, e.currentItem().amount()));
    }
  }

  /** Sneak and right-click the air with a tip crop: the Ledger crafts as many arrows of it as you carry, up to a stack. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef held = e.item();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || e.clickedBlock() != null || !player.isSneaking()
        || held == null || held.isEmpty() || !CROPS.contains(held.type().path()) || !held.type().isMinecraft()
        || getActiveLevel(player) <= 0 || HerbalismParts.level(FieldWorkshop.ID, player) <= 0) {
      return;
    }
    String crop = held.type().path();
    int made = ledgerCraft(player, crop);
    if (made > 0) {
      e.setUseItem(UseResult.DENY);
      fire(player, null, player.location(), false, new Fletched(crop, made * ARROWS_PER_CRAFT));
    }
  }

  /** Crafts of {@code crop}'s arrows the Ledger made, most first, down to one. */
  private int ledgerCraft(PlayerRef player, String crop) {
    asked.set(crop);
    try {
      for (int crafts = getConfig().ledgerCrafts; crafts > 0; crafts--) {
        if (ArtisansLedger.craft(player, recipe(crop), crafts)) {
          return crafts;
        }
      }
      return 0;
    } finally {
      asked.remove();
    }
  }

  private List<RecipeView> steps(PlayerRef player, Id result) {
    if (!TIPPED.equals(result) || getActiveLevel(player) <= 0) {
      return List.of();
    }
    String only = asked.get();
    List<RecipeView> steps = new ArrayList<>();
    for (String crop : CROPS) {
      if (only == null || only.equals(crop)) {
        AdaptApi.platform().recipes().recipe(recipe(crop)).ifPresent(steps::add);
      }
    }
    return steps;
  }

  private ItemRef ledgerResult(PlayerRef player, Id result, ItemRef made) {
    String crop = made.data().get(TIP);
    int level = getActiveLevel(player);
    if (!TIPPED.equals(result) || crop == null || !CROPS.contains(crop) || level <= 0) {
      return made;
    }
    ItemRef tipped = arrows(crop, level);
    tipped.setAmount(made.amount());
    return tipped;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    Fletched fletched = pending.remove(e.player().uuid());
    if (fletched != null) {
      play(e.player(), fletched);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Fletched fletched = context(Fletched.class);
    if (fletched == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (player.openMenuInventory() != null) {
      pending.merge(player.uuid(), fletched, Fletched::and);
    } else {
      play(player, fletched);
    }
    return Outcome.QUIET;
  }

  /** Drawn once the crafting screen is closed, so the player sees it. */
  private void play(PlayerRef player, Fletched fletched) {
    Tip tip = getConfig().tips.get(fletched.crop());
    Id effect = tip == null ? null : Id.parse(tip.effect);
    FxArgs.Builder args = FxArgs.builder().id("crop", Id.minecraft(fletched.crop()))
        .integer("count", fletched.arrows());
    if (effect != null) {
      args.id("effect", effect);
    }
    HerbalismFidelity.cue(this, FxAnchors.hand(player, Hand.MAIN_HAND), "fieldfletch", args.build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .dustBurst(5, 0.12D, 0.7F)
            .sound(Id.minecraft("item.ink_sac.use"), 0.5F, 1.3F));
  }

  /** Eight tipped arrows of {@code crop} at {@code level}, with an eighth of the stored length landing on a hit. */
  ItemRef arrows(String crop, int level) {
    return tipped(crop, level, true);
  }

  /** {@link #arrows}; the recipe book's copy, made before the language loads, goes unnamed. */
  private ItemRef tipped(String crop, int level, boolean named) {
    ItemRef arrows = AdaptApi.platform().host().items().create(TIPPED, ARROWS_PER_CRAFT);
    Tip tip = getConfig().tips.get(crop);
    if (tip == null) {
      return arrows;
    }
    Id effect = Id.parse(tip.effect);
    int ticks = (int) Math.round(seconds(tip, level) * TICKS_PER_SECOND * ARROW_DURATION_SHARE);
    int amplifier = Math.min(HIGHEST_AMPLIFIER, Math.max(0, byLevel(tip.amplifierByLevel, level)));
    PotionContents contents = PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, ticks, amplifier)));
    arrows.setPotionContents(named ? contents.withName(Text.key(getLocalizationKey() + ".arrow")
        .withMarkup("effect", readable(effect)).resolve()) : contents);
    arrows.data().set(TIP, crop);
    return arrows;
  }

  /** On-hit seconds of {@code tip} at {@code level}, Levitation held to its cap. */
  private static double seconds(Tip tip, int level) {
    double seconds = Math.max(0D, byLevel(tip.secondsByLevel, level));
    return LEVITATION.equals(Id.parse(tip.effect)) ? Math.min(MOST_LEVITATION_SECONDS, seconds) : seconds;
  }

  private static String readable(Id effect) {
    StringBuilder name = new StringBuilder();
    for (String word : effect.path().split("_")) {
      if (!word.isEmpty()) {
        name.append(name.isEmpty() ? "" : " ").append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
      }
    }
    return name.toString();
  }

  private record Fletched(String crop, int arrows) {
    Fletched and(Fletched later) {
      return new Fletched(later.crop(), arrows + later.arrows());
    }
  }

  /** The effect one crop tips arrows with. */
  public static class Tip {
    @ConfigDoc(value = "Effect the arrows carry, as a namespaced id.", impact = "Change it to tip this crop's arrows with another effect.")
    String effect = "minecraft:poison";
    @ConfigDoc(value = "Effect amplifier at levels 1, 2 and 3; 0 is level I and the highest allowed is 1 (level II).", impact = "Higher values make the effect stronger.")
    int[] amplifierByLevel = {0, 0, 0};
    @ConfigDoc(value = "Seconds the effect lasts on a hit at levels 1, 2 and 3; Levitation stops at 4.", impact = "Higher values make each hit last longer.")
    double[] secondsByLevel = {6D, 8D, 10D};

    Tip() {
    }

    Tip(String effect, int[] amplifierByLevel, double[] secondsByLevel) {
      this.effect = effect;
      this.amplifierByLevel = amplifierByLevel;
      this.secondsByLevel = secondsByLevel;
    }
  }

  private static Map<String, Tip> defaultTips() {
    Map<String, Tip> tips = new LinkedHashMap<>();
    tips.put("poisonous_potato", new Tip("minecraft:poison", new int[] {0, 0, 1}, new double[] {6D, 8D, 10D}));
    tips.put("sweet_berries", new Tip("minecraft:slowness", new int[] {1, 1, 1}, new double[] {6D, 8D, 10D}));
    tips.put("glow_berries", new Tip("minecraft:glowing", new int[] {0, 0, 0}, new double[] {30D, 45D, 60D}));
    tips.put("nether_wart", new Tip("minecraft:weakness", new int[] {0, 0, 0}, new double[] {10D, 15D, 20D}));
    tips.put("chorus_fruit", new Tip("minecraft:levitation", new int[] {0, 0, 0}, new double[] {2D, 3D, 4D}));
    return tips;
  }

  @ConfigDescription("Eight arrows around a poisonous potato, sweet berries, glow berries, nether wart or chorus fruit craft eight tipped arrows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "The effect each tip crop gives its arrows, keyed by the crop's item name.", impact = "Edit an entry to change what that crop tips arrows with.")
    Map<String, Tip> tips = defaultTips();
    @ConfigDoc(value = "Most crafts of eight arrows one sneaking right-click with the Artisan's Ledger makes.", impact = "Higher values craft more arrows per click.")
    int ledgerCrafts = 8;
  }
}
