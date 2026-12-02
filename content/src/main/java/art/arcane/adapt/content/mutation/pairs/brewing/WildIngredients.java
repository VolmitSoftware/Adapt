package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Brewing leading Herbalism, first ability: small flowers brew their suspicious stew effect into awkward potions.
 * Higher levels unlock more flowers; a flower not yet unlocked brews nothing and the bottles stay awkward.
 */
public final class WildIngredients extends PairAbility<WildIngredients.Config> {
  private static final Id AWKWARD = Id.minecraft("awkward");
  private static final List<Flower> FLOWERS = List.of(
      new Flower("poppy", "night_vision"), new Flower("cornflower", "jump_boost"),
      new Flower("allium", "fire_resistance"), new Flower("lily_of_the_valley", "poison"),
      new Flower("oxeye_daisy", "regeneration"), new Flower("azure_bluet", "blindness"),
      new Flower("red_tulip", "weakness"), new Flower("wither_rose", "wither"));
  private final List<BrewingRecipe> recipes = new ArrayList<>();

  public WildIngredients(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("poppy"));
    for (Flower flower : FLOWERS) {
      ItemRef result = Potions.vanilla(Potions.Type.REGULAR, AWKWARD);
      if (BrewingDeclarations.registered()) {
        result = Potions.vanilla(Potions.Type.REGULAR, BrewingDeclarations.tincture(flower.flower()));
      } else {
        result.setPotionContents(PotionContents.of(AWKWARD).withCustomEffects(List.of(EffectInstance.of(flower.effect(), 600, 0))));
      }
      BrewingRecipe recipe = new BrewingRecipe(Id.adapt("brewing-wild-" + flower.flower().path().replace('_', '-')),
          flower.flower(), Potions.vanilla(Potions.Type.REGULAR, AWKWARD), result, 400, 20);
      recipes.add(recipe);
      registerBrewingRecipe(recipe);
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().flowersByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().baseTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    PlayerRef brewer = StandBrews.recipe(this, e) == null ? null : StandBrews.brewer(e);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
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
    int index = recipes.indexOf(recipe);
    boolean unlocked = index >= 0 && index < byLevel(getConfig().flowersByLevel, use.level());
    int ticks = lingering(use.player(), byLevel(getConfig().baseTicksByLevel, use.level()));
    for (int slot : StandBrews.filled(stand.get(), recipe)) {
      ItemRef bottle = stand.get().bottle(slot);
      bottle.setPotionContents(unlocked ? PotionContents.of(AWKWARD).withCustomEffects(
          List.of(EffectInstance.of(FLOWERS.get(index).effect(), ticks, 0))) : PotionContents.of(AWKWARD));
      if (unlocked) {
        ItemVariants.apply(bottle, ItemVariants.PETALS);
      }
      stand.get().setBottle(slot, bottle);
    }
    if (!unlocked) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.PETAL_BURST), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.SPORE_BLOSSOM_AIR, 10, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  private static int lingering(PlayerRef player, int ticks) {
    BrewingLingering lingering = PairAbility.owned(BrewingLingering.ID, BrewingLingering.class);
    int level = lingering == null || !lingering.isEnabled() ? 0 : Brews.parentLevel(lingering, player);
    if (level <= 0) {
      return ticks;
    }
    double factor = lingering.getLevelPercent(level);
    return (int) Math.round(lingering.getDurationBoost(factor) + (ticks * lingering.getPercentBoost(factor)));
  }

  private record Flower(Id flower, Id effect) {
    Flower(String flower, String effect) {
      this(Id.minecraft(flower), Id.minecraft(effect));
    }
  }

  @ConfigDescription("Small flowers brew their suspicious stew effect into awkward potions.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Flowers unlocked at levels 1, 2 and 3, out of 8.", impact = "Higher values brew more kinds of flower.")
    int[] flowersByLevel = {2, 4, 8};
    @ConfigDoc(value = "Length of a flower brew at levels 1, 2 and 3, in ticks.", impact = "Higher values brew longer flower potions.")
    int[] baseTicksByLevel = {600, 900, 1200};
  }
}
