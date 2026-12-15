package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Taming, first ability: your splash and lingering brews never hurt your own pets, and a helpful one
 * lasts longer on them. A splash or cloud round marks the pets it reaches for a moment; the effects and harm that
 * round gives them are then filtered.
 */
public final class PetTonic extends PairAbility<PetTonic.Config> {
  private static final long WINDOW_MILLIS = 250L;
  private final Map<UUID, Dose> doses = new ConcurrentHashMap<>();

  public PetTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cookie"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthMultiplierByLevel, level), 1) + "x", 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      fire(thrower, null, e.potion().location(), false, new Reach(List.copyOf(e.affected().keySet())));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    UUID brewer = e.isCancelled() ? null : Brews.cloudBrewer(e.cloud());
    PlayerRef owner = brewer == null ? null : AdaptApi.platform().host().player(brewer);
    if (owner != null && getActiveLevel(owner) > 0) {
      mark(owner, getActiveLevel(owner), e.affected());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || doses.isEmpty() || e.newEffect() == null
        || (e.cause() != EntityPotionEffectEvent.Cause.POTION_SPLASH
        && e.cause() != EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD)) {
      return;
    }
    Dose dose = dose(e.entity());
    if (dose == null) {
      return;
    }
    if (Brews.harmful(e.modifiedType())) {
      e.setCancelled(true);
      return;
    }
    EffectInstance effect = e.newEffect();
    if (effect.isInfinite() || Brews.instant(effect.type())) {
      return;
    }
    e.setCancelled(true);
    LivingRef pet = e.entity();
    EffectInstance longer = Brews.stretched(effect, byLevel(getConfig().lengthMultiplierByLevel, dose.level()));
    AdaptApi.scheduler().runEntity(pet, () -> Brews.give(pet, longer));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || doses.isEmpty() || e.cause() != DamageCause.MAGIC
        || !(e.entity() instanceof LivingRef living) || dose(living) == null) {
      return;
    }
    e.setCancelled(true);
  }

  @Override
  public Outcome run(BlockUse use) {
    Reach reach = context(Reach.class);
    if (reach == null) {
      return Outcome.MISSED;
    }
    return mark(use.player(), use.level(), reach.reached()) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private int mark(PlayerRef owner, int level, List<LivingRef> reached) {
    long now = System.currentTimeMillis();
    doses.values().removeIf((Dose dose) -> dose.until() < now);
    int marked = 0;
    for (LivingRef living : reached) {
      if (TamePets.isOwnedPet(living, owner.uuid())) {
        doses.put(living.uuid(), new Dose(level, now + WINDOW_MILLIS));
        cue(living, FxCue.of(BrewingDeclarations.Cues.PET_FLICK), FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) ->
            fallback.particle(Particles.SPLASH, 2, 0, 0.44, 0, 0.08, 0.01));
        marked++;
      }
    }
    return marked;
  }

  private Dose dose(LivingRef entity) {
    Dose dose = doses.get(entity.uuid());
    if (dose != null && dose.until() < System.currentTimeMillis()) {
      doses.remove(entity.uuid(), dose);
      return null;
    }
    return dose;
  }

  private record Reach(List<LivingRef> reached) {
  }

  private record Dose(int level, long until) {
  }

  @ConfigDescription("Your splash and lingering brews never hurt your pets, and helpful ones last longer on them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long a helpful brew lasts on your pets, at levels 1, 2 and 3.", impact = "Higher values keep your pets buffed longer.")
    double[] lengthMultiplierByLevel = {1.5D, 2D, 3D};
  }
}
