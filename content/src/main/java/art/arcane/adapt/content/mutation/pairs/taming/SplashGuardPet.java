package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

/**
 * Taming leading Brewing, third ability: a pet near you leaps into a harmful splash potion thrown at you and takes it
 * in your place, as Guardian Instinct takes shots, with the effect cut short on the pet.
 */
public final class SplashGuardPet extends PairAbility<SplashGuardPet.Config> {
  public SplashGuardPet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !harmful(e)) {
      return;
    }
    for (LivingRef hit : e.affected().keySet()) {
      if (hit instanceof PlayerRef player && hit != e.potion().shooter() && getActiveLevel(player) > 0
          && PetEvents.bondLevel(player) > 0) {
        fire(player, null, player.location(), false, e);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    PlayerRef player = use.player();
    LivingRef pet = TamePets.nearest(player, byLevel(getConfig().reachByLevel, use.level()), (LivingRef candidate) -> true);
    if (e == null || pet == null) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    double kept = 1D - byLevel(getConfig().cutByLevel, use.level());
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      LivingRef living = hit.getKey();
      if (living == player || living == pet) {
        continue;
      }
      splash(living, e, hit.getValue());
    }
    if (kept > 0D) {
      splash(pet, e, kept);
    }
    TamePets.leap(pet, player.location().add(0, 1, 0), getConfig().leapStrength);
    fx(pet.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player).burst(Particles.SPLASH, 12, 0.5D);
    return Outcome.INSTANT;
  }

  private static void splash(LivingRef living, PotionSplashEvent e, double intensity) {
    for (EffectInstance effect : e.effects()) {
      int ticks = (int) Math.round(effect.durationTicks() * intensity);
      if (ticks > 0) {
        living.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      }
    }
  }

  private static boolean harmful(PotionSplashEvent e) {
    for (EffectInstance effect : e.effects()) {
      if (AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.HARMFUL) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("A pet near you leaps into a harmful splash thrown at you and takes it, shortened.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest pet that leaps in, at levels 1, 2 and 3, in blocks.", impact = "Higher values let farther pets help.")
    double[] reachByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of the splash's effect time taken off the pet, at levels 1, 2 and 3.", impact = "Higher values spare the pet more; 1 spares it fully.")
    double[] cutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Strength of the pet's leap.", impact = "Higher values make the leap longer.")
    double leapStrength = 0.8D;
  }
}
