package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Taming leading Brewing, third ability: a pet near you leaps into a harmful splash potion thrown at you and takes it
 * in your place, as Guardian Instinct takes shots, with the effect cut short on the pet. Where thrown things are
 * drawn, the pet leaps when the potion is thrown, at the point of its flight where it would reach you, so it bursts on
 * the pet in the air.
 */
public final class SplashGuardPet extends PairAbility<SplashGuardPet.Config> {
  private static final Id SPLASH = Id.minecraft("splash_potion");
  private static final Set<String> HARMFUL = Set.of("harming", "poison", "weakness", "slowness", "infested", "oozing",
      "weaving", "wind_charged", "freezing");
  private static final int FLIGHT_TICKS = 40;
  private static final double POTION_GRAVITY = 0.05D;
  private static final double POTION_DRAG = 0.99D;
  public SplashGuardPet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(BloodBond.ID);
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef potion = e.projectile();
    if (e.isCancelled() || !ThrownPort.current().available() || !SPLASH.equals(potion.type())) {
      return;
    }
    AdaptApi.scheduler().runEntity(potion, () -> intercept(potion), 1L);
  }

  /** Follows the potion's flight ahead of time and sends a pet into it short of the first of your players it would reach. */
  private void intercept(ProjectileRef potion) {
    if (!potion.isValid() || !harmful(potion.item())) {
      return;
    }
    List<PlayerRef> guarded = new ArrayList<>();
    for (EntityRef entity : potion.nearbyEntities(getConfig().watchRadius, getConfig().watchRadius, getConfig().watchRadius)) {
      if (entity instanceof PlayerRef player && !player.uuid().equals(potion.shooterId()) && getActiveLevel(player) > 0
          && PetEvents.bondLevel(player) > 0) {
        guarded.add(player);
      }
    }
    if (guarded.isEmpty()) {
      return;
    }
    Vec3 at = potion.location().position();
    Vec3 velocity = potion.velocity();
    List<Vec3> flight = new ArrayList<>();
    for (int tick = 0; tick < FLIGHT_TICKS; tick++) {
      at = at.add(velocity);
      velocity = velocity.multiply(POTION_DRAG).withY((velocity.y() * POTION_DRAG) - POTION_GRAVITY);
      flight.add(at);
      for (PlayerRef player : guarded) {
        Vec3 body = player.location().position().add(0D, player.height() * 0.5D, 0D);
        if (body.subtract(at).lengthSquared() <= getConfig().reachRadius * getConfig().reachRadius) {
          AdaptApi.scheduler().runEntity(player, () -> leap(player, flight, potion.location()));
          return;
        }
      }
    }
  }

  private void leap(PlayerRef player, List<Vec3> flight, Loc world) {
    int level = getActiveLevel(player);
    LivingRef pet = TamePets.nearest(player, byLevel(getConfig().reachByLevel, Math.max(1, level)), (LivingRef candidate) -> true);
    if (pet == null || level <= 0) {
      return;
    }
    int lead = Math.max(0, flight.size() - 1 - getConfig().leadTicks);
    Vec3 point = flight.get(lead);
    Loc spot = world.withPosition(point);
    int ticks = Math.max(1, lead + 1);
    double strength = Math.max(0.4D, Math.min(getConfig().maxLeap, Math.sqrt(point.subtract(pet.location().position())
        .lengthSquared()) / ticks));
    AdaptApi.scheduler().runEntity(pet, () -> {
      GuardFx.cue(this, pet.location().add(0, 0.5D, 0), TamingDeclarations.CUE_SPLASH_LEAP,
          PetFx.span(pet.location().add(0, 0.5D, 0), spot), FxPriority.COMBAT, player, (FxEmitter fx) -> {
          });
      TamePets.leap(pet, spot, strength);
    });
  }

  private static boolean harmful(ItemRef item) {
    Optional<PotionContents> contents = item.potionContents();
    if (contents.isEmpty()) {
      return false;
    }
    Id base = contents.get().potion();
    if (base != null && HARMFUL.contains(base.path().replace("long_", "").replace("strong_", ""))) {
      return true;
    }
    for (EffectInstance effect : contents.get().customEffects()) {
      if (AdaptApi.platform().host().registries().effectCategory(effect.type()) == EffectCategory.HARMFUL) {
        return true;
      }
    }
    return false;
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
    cue(pet.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_SPLASH_GUARD, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.SPLASH, 12, 0.5D));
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
    @ConfigDoc(value = "Radius around a thrown splash potion searched for players it might reach, in blocks.", impact = "Higher values guard against longer throws.")
    double watchRadius = 24D;
    @ConfigDoc(value = "Distance from your body at which a potion's flight counts as reaching you, in blocks.", impact = "Higher values send the pet for nearer misses.")
    double reachRadius = 1.6D;
    @ConfigDoc(value = "Ticks of flight short of you where the pet meets the potion.", impact = "Higher values meet it farther out.")
    int leadTicks = 3;
    @ConfigDoc(value = "Strongest leap a pet makes to meet a potion.", impact = "Higher values let pets reach farther.")
    double maxLeap = 1.4D;
  }
}
