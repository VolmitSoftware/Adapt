package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Blocking, second ability: charging with a spear behind a shield keeps Charge Lance's speed, and
 * from level 2 frontal arrows glance off.
 */
public final class ShieldedCharge extends PairAbility<ShieldedCharge.Config> {
  private static final Id CUE_GLANCE = Id.adapt("kinetics/shield_glance");
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  public ShieldedCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_door"));
    requires(KineticsChargeLance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keptByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.entity() instanceof PlayerRef defender && e.damager() instanceof ProjectileRef arrow) {
      glance(defender, arrow, e);
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || !shielded(combat.attacker()) || KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) <= 0) {
      return;
    }
    double speed = KineticsKit.speed(runs, combat.attacker());
    if (speed > 0D) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, new Charge(e, speed));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Charge charge = context(Charge.class);
    if (charge == null) {
      return Outcome.MISSED;
    }
    double kept = (charge.speed() / getConfig().blockingSlow) * byLevel(getConfig().keptByLevel, use.level());
    double restored = KineticsChargeLance.chargeBonus(kept, getConfig().minSpeed, getConfig().speedFactor, getConfig().bonusCap)
        - KineticsChargeLance.chargeBonus(charge.speed(), getConfig().minSpeed, getConfig().speedFactor, getConfig().bonusCap);
    if (restored <= 0D) {
      return Outcome.MISSED;
    }
    charge.hit().setDamage(charge.hit().damage() * (1D + restored));
    return Outcome.INSTANT;
  }

  private void glance(PlayerRef defender, ProjectileRef arrow, EntityDamageByEntityEvent e) {
    int level = getActiveLevel(defender);
    if (level < 2 || !shielded(defender) || !ItemKinds.isSpear(defender.inventory().mainHand())
        || KineticsKit.speed(runs, defender) < getConfig().minChargeSpeed * getConfig().blockingSlow) {
      return;
    }
    Vec3 facing = defender.location().direction().withY(0D);
    Vec3 incoming = arrow.velocity().withY(0D);
    if (facing.lengthSquared() > 1.0E-6D && incoming.lengthSquared() > 1.0E-6D
        && facing.normalize().dot(incoming.normalize()) < -getConfig().frontCone) {
      e.setCancelled(true);
      cue(arrow.location(), KineticsKit.cue(CUE_GLANCE, this), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fx) -> { });
    }
  }

  /**
   * Behind a shield: raising it, or charging the spear (holding its use) with the shield in the off hand. With a spear
   * in the main hand the use key charges the spear, so the off hand shield never rises on its own.
   */
  private static boolean shielded(PlayerRef p) {
    return p.isBlocking() || (p.isHandRaised() && ItemKinds.isSpear(p.activeItem())
        && BlockingShields.isShield(p.inventory().offHand()));
  }

  private record Charge(EntityDamageByEntityEvent hit, double speed) {
  }

  @ConfigDescription("Charging with a spear behind a raised shield keeps Charge Lance's speed; from level 2 frontal arrows glance off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your running speed Charge Lance still counts behind the shield at levels 1, 2 and 3.", impact = "Higher values make shielded charges hit as hard as open ones.")
    double[] keptByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Share of speed a raised shield leaves you, which the charge makes up for.", impact = "Lower values give back more speed.")
    double blockingSlow = 0.2D;
    @ConfigDoc(value = "Least counted speed for a charge bonus, in blocks per tick; as Charge Lance counts it.", impact = "Higher values need a faster charge.")
    double minSpeed = 0.18D;
    @ConfigDoc(value = "Speed bonus per block per tick, as Charge Lance counts it.", impact = "Higher values make speed worth more.")
    double speedFactor = 2D;
    @ConfigDoc(value = "Most speed bonus, as a share of damage.", impact = "Higher values allow harder shielded charges.")
    double bonusCap = 1.25D;
    @ConfigDoc(value = "Least running speed, before the shield slows you, that counts as charging, in blocks per tick.", impact = "Higher values need a faster run for arrows to glance off.")
    double minChargeSpeed = 0.15D;
    @ConfigDoc(value = "How squarely an arrow must come from the front to glance off, from 0 to 1.", impact = "Higher values only stop arrows from straight ahead.")
    double frontCone = 0.5D;
  }
}
