package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsLungeConductor;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Kinetics, third ability: your pets take shots for you with Guardian Instinct from farther away,
 * dashing in as Lunge Conductor dashes.
 */
public final class LungingGuard extends PairAbility<LungingGuard.Config> {
  private final ReachIntercepts reach = new ReachIntercepts(this);

  public LungingGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
    requires(BloodBond.ID, KineticsLungeConductor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(byLevel(getConfig().extraReachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && e.damager() instanceof ProjectileRef
        && getActiveLevel(player) > 0 && PetEvents.level(KineticsLungeConductor.ID, player) > 0) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    reach.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    double distance = PetEvents.guardRadius() + byLevel(getConfig().extraReachByLevel, use.level());
    return e != null && reach.leap(e, distance, getConfig().dashStrength, getConfig().gapMillis)
        ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Your pets intercept shots for you from farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks added to Guardian Instinct's reach at levels 1, 2 and 3.", impact = "Higher values let farther pets take shots.")
    double[] extraReachByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Strength of the pet's dash toward you.", impact = "Higher values make the dash longer.")
    double dashStrength = 1.4D;
    @ConfigDoc(value = "Time between two far intercepts, in milliseconds.", impact = "Lower values let pets take more shots.")
    long gapMillis = 1_000L;
  }
}
