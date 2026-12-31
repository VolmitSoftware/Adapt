package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Blocking, first ability: a frontal melee hit from the creature you are ramping with Apex Predator is
 * stopped by the shield in your off hand without raising it, with a chance that grows with the stacks you hold on it.
 * A stopped hit wears the shield as a block does and adds a stack.
 */
public final class CorneredQuarry extends PairAbility<CorneredQuarry.Config> {
  public CorneredQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(ApexPredator.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perStackByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker)
        || getActiveLevel(player) <= 0 || player.isBlocking() || !shieldHolds(player.inventory().offHand())
        || !inCone(player, attacker)) {
      return;
    }
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null) {
      return;
    }
    int stacks = apex.ramps.stacks(player.uuid(), attacker.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
    if (stacks > 0 && ThreadLocalRandom.current().nextDouble() < chance(getActiveLevel(player), stacks, attacker)) {
      fire(player, attacker, null, Mutations.farmed(player, attacker), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef attacker = use.target();
    if (e == null || attacker == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setCancelled(true);
    ShieldAbility.Guard.blockedFromArc(this, player, e);
    HunterRamp.raise(player, attacker, getConfig().stacksPerStop);
    Loc side = FxAnchors.shield(player, Hand.OFF_HAND);
    cue(side, new FxCue(HunterFidelity.CUE_CORNERED_QUARRY, FxArgs.builder()
            .vector("direction", attacker.location().position().subtract(player.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 5, 0.3D));
    addStat(player, "hunter.cornered-quarry.stops", 1);
    return Outcome.QUIET;
  }

  /** Chance a hit from {@code attacker} is stopped at {@code stacks} Apex stacks on it. */
  double chance(int level, int stacks, LivingRef attacker) {
    boolean versusPlayer = attacker instanceof PlayerRef;
    double perStack = versusPlayer ? byLevel(getConfig().playerPerStackByLevel, level) : byLevel(getConfig().perStackByLevel, level);
    double cap = versusPlayer ? getConfig().playerCap : byLevel(getConfig().capByLevel, level);
    return Math.min(cap, perStack * stacks);
  }

  private boolean inCone(PlayerRef player, LivingRef attacker) {
    Vec3 to = attacker.location().position().subtract(player.location().position()).withY(0D);
    Vec3 look = player.location().direction().withY(0D);
    return to.lengthSquared() > 1.0E-6D && look.lengthSquared() > 1.0E-6D
        && to.normalize().dot(look.normalize()) >= Math.cos(Math.toRadians(getConfig().coneDegrees * 0.5D));
  }

  /** A shield with more than its last durability point left, as a block needs. */
  private static boolean shieldHolds(ItemRef shield) {
    return BlockingShields.isShield(shield) && (shield.isUnbreakable() || shield.maxDamage() - shield.damage() > 1);
  }

  @ConfigDescription("Front hits from the creature you are ramping are stopped by your off-hand shield, more often the more Apex Predator stacks you hold on it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per Apex stack on the attacker that a front hit is stopped, at levels 1, 2 and 3.", impact = "Higher values stop more hits as the ramp climbs.")
    double[] perStackByLevel = {0.06D, 0.08D, 0.10D};
    @ConfigDoc(value = "Most chance a hit from a creature is stopped, at levels 1, 2 and 3.", impact = "Higher values let a full ramp stop nearly every hit.")
    double[] capByLevel = {0.6D, 0.7D, 0.8D};
    @ConfigDoc(value = "Chance per Apex stack that a front hit from a player is stopped, at levels 1, 2 and 3.", impact = "Higher values make the shield stronger in duels.")
    double[] playerPerStackByLevel = {0.03D, 0.04D, 0.05D};
    @ConfigDoc(value = "Most chance a hit from a player is stopped.", impact = "Higher values let a full ramp stop more of a player's hits.")
    double playerCap = 0.3D;
    @ConfigDoc(value = "Width of the front cone a hit must come from, in degrees.", impact = "Wider cones stop hits from further around you.")
    double coneDegrees = 90D;
    @ConfigDoc(value = "Apex Predator stacks each stopped hit adds on the attacker.", impact = "Higher values climb the ramp faster.")
    int stacksPerStop = 1;
  }
}
