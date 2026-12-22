package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Brewing leading Nether, second ability: crimson or warped fungus turns water into an awkward base that carries Fire
 * Resistance or Slow Falling, and every potion brewed from that base keeps the extra effect.
 */
public final class FungalBase extends PairAbility<FungalBase.Config> {
  static final DataKey<String> EXTRA = DataKey.adapt("fungal_extra", DataCodecs.STRING);
  static final DataKey<Integer> EXTRA_TICKS = DataKey.adapt("fungal_extra_ticks", DataCodecs.INT);
  private static final Id AWKWARD = Id.minecraft("awkward");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final int CRIMSON_TINT = 0xA8323A;
  private static final int WARPED_TINT = 0x2E9C8C;
  private final BrewingRecipe crimson;
  private final BrewingRecipe warped;

  public FungalBase(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("warped_fungus"));
    crimson = recipe("crimson", Id.minecraft("crimson_fungus"), FIRE_RESISTANCE);
    warped = recipe("warped", Id.minecraft("warped_fungus"), SLOW_FALLING);
    registerBrewingRecipe(crimson);
    registerBrewingRecipe(warped);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().extraTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    BrewingRecipe recipe = StandBrews.recipe(this, e);
    PlayerRef brewer = StandBrews.brewer(e);
    if (recipe == null || brewer == null || getActiveLevel(brewer) <= 0) {
      return;
    }
    fire(brewer, null, e.block().center(), false, e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    if (e.isCancelled()) {
      return;
    }
    List<ItemRef> inputs = e.potions();
    List<ItemRef> results = e.results();
    for (int slot = 0; slot < inputs.size() && slot < results.size(); slot++) {
      ItemRef input = inputs.get(slot);
      ItemRef result = results.get(slot);
      String[] carried = carried(input);
      Id extra = carried == null ? null : Id.tryParse(carried[0]);
      if (extra == null || result == null || result.isEmpty() || result.data().has(EXTRA)) {
        continue;
      }
      int ticks = parseTicks(carried[1]);
      carry(result, extra, ticks);
      results.set(slot, result);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AdaptBrewCompleteEvent e = context(AdaptBrewCompleteEvent.class);
    BrewingRecipe recipe = e == null ? null : StandBrews.recipe(this, e);
    Optional<BrewingStandRef> stand = e == null ? Optional.empty() : StandBrews.stand(e);
    if (recipe == null || stand.isEmpty()) {
      return Outcome.MISSED;
    }
    Id extra = recipe == crimson ? FIRE_RESISTANCE : SLOW_FALLING;
    int ticks = byLevel(getConfig().extraTicksByLevel, use.level());
    List<Integer> slots = StandBrews.filled(stand.get(), recipe);
    for (int slot : slots) {
      ItemRef bottle = stand.get().bottle(slot);
      PotionContents base = PotionContents.of(AWKWARD);
      bottle.setPotionContents(BrewingDeclarations.registered()
          ? base.withColor(Rgb.of(recipe == crimson ? CRIMSON_TINT : WARPED_TINT)) : base);
      carry(bottle, extra, ticks);
      ItemVariants.apply(bottle, ItemVariants.SPORE_FLECKED);
      stand.get().setBottle(slot, bottle);
    }
    if (slots.isEmpty()) {
      return Outcome.MISSED;
    }
    cue(use.center(), new FxCue(BrewingDeclarations.Cues.FUNGAL_SPORES, FxArgs.builder()
            .color("color", Rgb.of(recipe == crimson ? CRIMSON_TINT : WARPED_TINT)).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .particle(recipe == crimson ? Particles.CRIMSON_SPORE : Particles.WARPED_SPORE, 12, 0.3D, 0.3D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private static void carry(ItemRef potion, Id extra, int ticks) {
    Optional<PotionContents> contents = potion.potionContents();
    if (contents.isEmpty() || ticks <= 0) {
      return;
    }
    List<EffectInstance> effects = new ArrayList<>(contents.get().customEffects());
    if (effects.stream().noneMatch((EffectInstance effect) -> effect.type().equals(extra))) {
      effects.add(EffectInstance.of(extra, ticks, 0).withParticles(true));
    }
    potion.setPotionContents(contents.get().withCustomEffects(effects));
    potion.data().set(EXTRA, extra.toString());
    potion.data().set(EXTRA_TICKS, ticks);
    BrewingDeclarations.FUNGAL_EXTRA.write(potion, extra + ";" + ticks);
  }

  private static String[] carried(ItemRef input) {
    if (input == null || input.isEmpty()) {
      return null;
    }
    String marked = input.data().get(EXTRA);
    if (marked != null) {
      return new String[]{marked, String.valueOf(input.data().getOrDefault(EXTRA_TICKS, 0))};
    }
    String component = BrewingDeclarations.FUNGAL_EXTRA.read(input).orElse(null);
    int split = component == null ? -1 : component.indexOf(';');
    return split <= 0 ? null : new String[]{component.substring(0, split), component.substring(split + 1)};
  }

  private static int parseTicks(String ticks) {
    try {
      return Integer.parseInt(ticks);
    } catch (NumberFormatException malformed) {
      return 0;
    }
  }

  private BrewingRecipe recipe(String name, Id fungus, Id extra) {
    ItemRef result = Potions.vanilla(Potions.Type.REGULAR, AWKWARD);
    result.setPotionContents(PotionContents.of(AWKWARD).withCustomEffects(List.of(EffectInstance.of(extra, 200, 0).withParticles(true))));
    return new BrewingRecipe(Id.adapt("brewing-fungal-" + name), fungus,
        Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("water")), result, getConfig().brewingTicks, 20);
  }

  @ConfigDescription("Crimson or warped fungus brews an awkward base that carries Fire Resistance or Slow Falling.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the extra effect at levels 1, 2 and 3, in ticks.", impact = "Higher values make the carried effect last longer.")
    int[] extraTicksByLevel = {600, 1200, 1800};
    @ConfigDoc(value = "Brewing time of a fungus base, in ticks.", impact = "Higher values brew the base more slowly.")
    int brewingTicks = 400;
  }
}
