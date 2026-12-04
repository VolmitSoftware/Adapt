package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The brews the brewing skill's potion adaptations unlock. An upgrade that unlocks several of them registers the very
 * recipe objects those adaptations built, so the brewing stand matches one recipe whichever of them the brewer holds.
 */
public final class BrewingBrews {
  public static final List<String> HOSTILE = List.of("adapt:brewing/blindness", "adapt:brewing/darkness", "adapt:brewing/decay",
      "adapt:brewing/fatigue", "adapt:brewing/hunger", "adapt:brewing/nausea");
  public static final List<String> DEFENSIVE = List.of("adapt:brewing/absorption", "adapt:brewing/healthboost",
      "adapt:brewing/resistance", "adapt:brewing/saturation");
  public static final List<String> HASTE = List.of("adapt:brewing/haste");

  private BrewingBrews() {
  }

  /** Every recipe the named adaptations of {@code skill} registered, in the order the names are given. */
  public static List<BrewingRecipe> recipesOf(Skill<?> skill, List<String> adaptations) {
    if (skill == null) {
      return List.of();
    }
    List<BrewingRecipe> recipes = new ArrayList<>();
    for (String name : adaptations) {
      original(skill, name).ifPresent((Adaptation<?> adaptation) -> recipes.addAll(adaptation.getBrewingRecipes()));
    }
    return List.copyOf(recipes);
  }

  /** The first recipe of each named adaptation, which is its base strength brew. */
  public static List<BrewingRecipe> baseRecipesOf(Skill<?> skill, List<String> adaptations) {
    if (skill == null) {
      return List.of();
    }
    List<BrewingRecipe> recipes = new ArrayList<>();
    for (String name : adaptations) {
      original(skill, name).map(Adaptation::getBrewingRecipes)
          .filter((List<BrewingRecipe> brewed) -> !brewed.isEmpty())
          .ifPresent((List<BrewingRecipe> brewed) -> recipes.add(brewed.get(0)));
    }
    return List.copyOf(recipes);
  }

  /** The effects the recipes' results carry. */
  public static List<EffectInstance> effectsOf(List<BrewingRecipe> recipes) {
    List<EffectInstance> effects = new ArrayList<>();
    for (BrewingRecipe recipe : recipes) {
      effects.addAll(BrewResults.effects(recipe.result()));
    }
    return effects;
  }

  public static Set<Id> effectTypesOf(List<BrewingRecipe> recipes) {
    Set<Id> types = new LinkedHashSet<>();
    for (EffectInstance effect : effectsOf(recipes)) {
      types.add(effect.type());
    }
    return types;
  }

  /**
   * The level {@code adaptation} acts at for a stand {@code owner}: the active level, masterwork bonus included, when it
   * can be read where the stand is, and never less than the learned level.
   */
  public static int standOwnerLevel(SimpleAdaptation<?> adaptation, UUID owner) {
    PlayerRef player = AdaptApi.platform().host().player(owner);
    return Math.max(adaptation.ownerLevel(owner), player == null ? 0 : adaptation.getActiveLevel(player));
  }

  /** The player who threw a splash they brewed that carries {@code effect}, or null. */
  public static @Nullable PlayerRef ownSplash(PotionSplashEvent e, Id effect) {
    if (e.isCancelled() || e.effects().stream().noneMatch((EffectInstance carried) -> carried.type().equals(effect))) {
      return null;
    }
    return Brews.brewerThrew(e.potion(), e.item());
  }

  /** True when the player drinks a potion they brewed that carries {@code effect}. */
  public static boolean ownDrink(PlayerItemConsumeEvent e, Id effect) {
    return !e.isCancelled() && Brews.brewedBy(e.item(), e.player())
        && BrewResults.effects(e.item()).stream().anyMatch((EffectInstance carried) -> carried.type().equals(effect));
  }

  /** True when the splash reached {@code entity}. */
  public static boolean reached(PotionSplashEvent e, LivingRef entity) {
    for (LivingRef living : e.affected().keySet()) {
      if (living.uuid().equals(entity.uuid())) {
        return true;
      }
    }
    return false;
  }

  /**
   * The first effect a recipe's result gives, as brewed, or null when it gives none.
   */
  public static @Nullable EffectInstance resultEffect(BrewingRecipe recipe) {
    List<EffectInstance> effects = BrewResults.effects(recipe.result());
    return effects.isEmpty() ? null : effects.getFirst();
  }

  /**
   * Rewrites every bottle in the finished stand that carries {@code brewed} exactly as the recipe gives it to carry
   * {@code into} in its place, keeping the base potion, name and colour. A rewritten bottle no longer matches, so a
   * bottle left in the stand is never rewritten twice.
   */
  public static void rewriteBottles(AdaptBrewCompleteEvent e, EffectInstance brewed, EffectInstance into) {
    Optional<BrewingStandRef> stand = e.block().brewingStand();
    if (stand.isEmpty()) {
      return;
    }
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef bottle = stand.get().bottle(slot);
      Optional<PotionContents> contents = bottle.isEmpty() ? Optional.empty() : bottle.potionContents();
      if (contents.isEmpty()) {
        continue;
      }
      List<EffectInstance> effects = new ArrayList<>(BrewResults.effects(contents.get()));
      boolean matched = false;
      for (int i = 0; i < effects.size(); i++) {
        EffectInstance effect = effects.get(i);
        if (effect.type().equals(brewed.type()) && effect.amplifier() == brewed.amplifier()
            && effect.durationTicks() == brewed.durationTicks()) {
          effects.set(i, into);
          matched = true;
        }
      }
      if (matched) {
        bottle.setPotionContents(contents.get().withCustomEffects(effects));
        stand.get().setBottle(slot, bottle);
      }
    }
  }

  private static Optional<Adaptation<?>> original(Skill<?> skill, String name) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation.getId().toString().equals(name)) {
        return Optional.of(adaptation);
      }
    }
    return Optional.empty();
  }
}
