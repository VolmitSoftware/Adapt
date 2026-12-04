package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.AgilityCatReflexes;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Agility, first ability: your running pets dodge as Cat Reflexes dodges for you, and Guardian
 * Instinct's leaps reach you from farther away.
 */
public final class LightFootedPack extends PairAbility<LightFootedPack.Config> {
  private static final int AFTERIMAGE_TICKS = 8;
  private final ReachIntercepts reach = new ReachIntercepts(this);

  public LightFootedPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    requires(AgilityCatReflexes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().missChanceByLevel, level), 0), 1);
    statLore(v, "x" + Format.f(byLevel(getConfig().reachMultiplierByLevel, level), 2), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef)) {
      return;
    }
    PlayerRef owner = PetEvents.owner(e.entity());
    if (owner != null && moving((LivingRef) e.entity()) && getActiveLevel(owner) > 0
        && PetEvents.level(AgilityCatReflexes.ID, owner) > 0) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void onShotAtYou(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef) {
      int level = getActiveLevel(player);
      if (level > 0) {
        reach.leap(e, PetEvents.guardRadius() * byLevel(getConfig().reachMultiplierByLevel, level), getConfig().leapStrength,
            getConfig().gapMillis);
      }
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    reach.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef pet = use.target();
    if (e == null || pet == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().missChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    GuardFx.layer(pet, LayerSpec.of(TamingDeclarations.LAYER_AFTERIMAGE).forTicks(AFTERIMAGE_TICKS));
    Vec3 shot = e.damager().velocity().withY(0);
    if (shot.lengthSquared() > 1.0E-4D) {
      Vec3 side = new Vec3(-shot.z(), 0D, shot.x()).normalize().multiply(getConfig().nudge);
      pet.setVelocity(pet.velocity().add(side.withY(0.15D)));
    }
    cue(pet.location().add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_SIDESTEP,
            FxArgs.builder().vector("direction",
                shot.lengthSquared() > 1.0E-4D ? new Vec3(-shot.z(), 0D, shot.x()) : pet.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.CLOUD, 4, 0.2D));
    return Outcome.INSTANT;
  }

  private boolean moving(LivingRef pet) {
    Vec3 velocity = pet.velocity();
    return Math.sqrt((velocity.x() * velocity.x()) + (velocity.z() * velocity.z())) >= getConfig().runSpeed;
  }

  @ConfigDescription("Running pets dodge shots, and Guardian Instinct reaches farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a shot at a running pet misses, at levels 1, 2 and 3.", impact = "Higher values make pets dodge more.")
    double[] missChanceByLevel = {0.15D, 0.25D, 0.35D};
    @ConfigDoc(value = "Multiplier on Guardian Instinct's reach at levels 1, 2 and 3.", impact = "Higher values let farther pets take shots.")
    double[] reachMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Horizontal speed in blocks per tick from which a pet counts as running.", impact = "Lower values let slower pets dodge.")
    double runSpeed = 0.12D;
    @ConfigDoc(value = "Sideways push a dodging pet gets.", impact = "Higher values move the pet farther aside.")
    double nudge = 0.4D;
    @ConfigDoc(value = "Strength of a far intercept's leap.", impact = "Higher values make the leap longer.")
    double leapStrength = 1.2D;
    @ConfigDoc(value = "Time between two far intercepts, in milliseconds.", impact = "Lower values let pets take more shots.")
    long gapMillis = 1_000L;
  }
}
