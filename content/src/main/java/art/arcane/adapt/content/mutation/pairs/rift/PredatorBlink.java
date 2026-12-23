package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Hunter, first ability: the first melee hit soon after a blink starts the Apex Predator ramp, which
 * carries Predator Focus once Hunter is mutated, partway up, and from level 2 starts a Stalker's Trail blood trail on
 * the target whatever its health.
 */
public final class PredatorBlink extends PairAbility<PredatorBlink.Config> {
  private static final Id CUE = Id.adapt("rift/predator_blink");

  private final Map<UUID, Long> blinkedUntil = playerState();

  public PredatorBlink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().rampShareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().windowMillis, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (RiftBlinkShifts.blinked(e) && getActiveLevel(player) > 0) {
      blinkedUntil.put(player.uuid(), System.currentTimeMillis() + Math.max(0L, getConfig().windowMillis));
    }
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || target.uuid().equals(player.uuid())) {
      return;
    }
    Long until = blinkedUntil.remove(player.uuid());
    if (until == null || System.currentTimeMillis() > until || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    blinkedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    boolean ramped = startRamp(player, target, byLevel(getConfig().rampShareByLevel, use.level()));
    boolean trailed = use.level() >= getConfig().trailLevel && !(target instanceof PlayerRef) && startTrail(player, target);
    if (!ramped && !trailed) {
      return Outcome.MISSED;
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE, FxArgs.builder()
            .vector("direction", player.location().position().subtract(target.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.CRIT, 8, 0D, 0.25D, 0D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  /**
   * Restarts the Apex Predator ramp on {@code target} one step short of {@code share} of its cap, so that this hit,
   * which Apex Predator counts next, lands there.
   */
  private static boolean startRamp(PlayerRef player, LivingRef target, double share) {
    ApexPredator apex = PairAbility.owned(ApexPredator.ID, ApexPredator.class);
    int apexLevel = apex == null || !apex.isEnabled() ? 0 : apex.getActiveLevel(player);
    if (apexLevel <= 0) {
      return false;
    }
    int cap = apex.getRampCap(apexLevel);
    int wanted = Math.max(1, (int) Math.round(Math.max(0D, Math.min(1D, share)) * cap));
    apex.petHit(player, player);
    int stacks = apex.petHit(player, target);
    for (int i = 0; i < cap && stacks < wanted - 1; i++) {
      stacks = apex.petHit(player, target);
    }
    return true;
  }

  private boolean startTrail(PlayerRef player, LivingRef target) {
    StalkersTrail stalker = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    int stalkerLevel = stalker == null || !stalker.isEnabled() ? 0 : stalker.getActiveLevel(player);
    if (stalkerLevel > 0) {
      stalker.wounds.mark(player, target, stalker.getTrailDurationTicks(stalkerLevel),
          stalker.getTrackingRange(stalkerLevel), getConfig().maxTrails);
      return true;
    }
    return false;
  }

  @ConfigDescription("The first hit after a blink starts the Apex Predator ramp partway up and, from level 2, a blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the Apex Predator ramp the first hit after a blink starts at, at levels 1, 2 and 3.", impact = "Higher values open the fight with more bonus damage.")
    double[] rampShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How long after a blink the first hit still counts, in milliseconds.", impact = "Higher values give more time to reach the target.")
    long windowMillis = 2_000L;
    @ConfigDoc(value = "Level from which that hit also starts a Blood Trail whatever the target's health.", impact = "Lower values give the trail sooner.")
    int trailLevel = 2;
    @ConfigDoc(value = "Most trails a hunter's Stalker's Trail keeps when this ability adds one.", impact = "Higher values keep more trails at once.")
    int maxTrails = 64;
  }
}
