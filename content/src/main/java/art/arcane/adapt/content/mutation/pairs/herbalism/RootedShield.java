package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Herbalism leading Blocking, third ability: on farmland, grass or moss your raised shield takes no knockback and
 * also stops hits from the sides and behind, inside a wider guard arc.
 */
public final class RootedShield extends PairAbility<RootedShield.Config> {
  private static final int RING_TICKS = 40;

  public RootedShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Math.round(byLevel(getConfig().arcDegreesByLevel, level)) + "°", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if ((e.action() == InteractAction.RIGHT_CLICK_AIR || e.action() == InteractAction.RIGHT_CLICK_BLOCK)
        && getActiveLevel(player) > 0 && HerbalismParts.onSoil(player)
        && (BlockingShields.isShield(player.inventory().mainHand()) || BlockingShields.isShield(player.inventory().offHand()))) {
      showRing(player, getActiveLevel(player));
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityKnockbackEvent e) {
    if (e.entity() instanceof PlayerRef player && rooted(player)) {
      e.setKnockback(Vec3.ZERO);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.blockedDamage() > 0D || e.damage() <= 0D || !rooted(player)
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK
        && e.cause() != DamageCause.PROJECTILE)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityRef from = e.damager();
    Vec3 look = player.location().direction();
    Vec3 toward = from.location().position().subtract(player.location().position());
    Vec3 flatLook = new Vec3(look.x(), 0D, look.z()).normalize();
    Vec3 flatToward = new Vec3(toward.x(), 0D, toward.z()).normalize();
    double cos = Math.max(-1D, Math.min(1D, flatLook.x() * flatToward.x() + flatLook.z() * flatToward.z()));
    double degrees = Math.toDegrees(Math.acos(cos));
    if (degrees > byLevel(getConfig().arcDegreesByLevel, use.level()) / 2D) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    showRing(player, use.level());
    HerbalismFidelity.cue(this, player.location(), "roots", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.COMPOSTER, 6, 0.4D));
    return Outcome.INSTANT;
  }

  /** The guarded arc as a ring of roots at the feet, held while the shield stays up. */
  private void showRing(PlayerRef player, int level) {
    LayerPort.current().show(player, LayerSpec.of(HerbalismFidelity.cueId("root_ring"))
        .value((int) Math.round(byLevel(getConfig().arcDegreesByLevel, level))).forTicks(RING_TICKS));
  }

  private boolean rooted(PlayerRef player) {
    return player.isBlocking() && getActiveLevel(player) > 0 && HerbalismParts.onSoil(player);
  }

  @ConfigDescription("On soil, your raised shield takes no knockback and guards a wider arc.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Whole guard arc at levels 1, 2 and 3, in degrees; a shield alone guards 180.", impact = "Higher values stop hits from farther behind; 360 guards every side.")
    double[] arcDegreesByLevel = {240D, 270D, 300D};
  }
}
