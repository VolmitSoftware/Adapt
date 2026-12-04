package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Blocking, first ability: some melee hits from a mob on your blood trail, struck from in front, are
 * stopped by the shield in your off hand without raising it, and each adds an Apex Predator stack on that mob.
 */
public final class CorneredQuarry extends PairAbility<CorneredQuarry.Config> {
  public CorneredQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().stopChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker)
        || getActiveLevel(player) <= 0 || !BlockingShields.isShield(player.inventory().offHand())
        || !HunterKit.trailed(player, attacker) || !inFront(player, attacker)) {
      return;
    }
    fire(player, attacker, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef attacker = use.target();
    if (e == null || attacker == null
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().stopChanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    if (apex != null) {
      long now = System.currentTimeMillis();
      int stacks = apex.ramps.stacks(player.uuid(), attacker.uuid(), apex.getDecayMillis(), now);
      int ramped = Math.min(apex.getRampCap(apex.getActiveLevel(player)), stacks + 1);
      apex.ramps.set(player.uuid(), attacker.uuid(), ramped, now);
      apex.reticle(player, attacker, ramped);
    }
    cue(player.eyeLocation(), new FxCue(HunterFidelity.CUE_CORNERED_QUARRY, FxArgs.builder().vector("direction", attacker.location().position().subtract(player.location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 5, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean inFront(PlayerRef player, LivingRef attacker) {
    Vec3 to = attacker.location().position().subtract(player.location().position()).withY(0D);
    Vec3 look = player.location().direction().withY(0D);
    return to.lengthSquared() > 1.0E-6D && look.lengthSquared() > 1.0E-6D && to.normalize().dot(look.normalize()) > 0D;
  }

  @ConfigDescription("Some front hits from a trailed mob are stopped by your off-hand shield and feed Apex Predator.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a front melee hit from a trailed mob is stopped at levels 1, 2 and 3.", impact = "Higher values stop more hits.")
    double[] stopChanceByLevel = {1D / 3D, 0.5D, 2D / 3D};
  }
}
