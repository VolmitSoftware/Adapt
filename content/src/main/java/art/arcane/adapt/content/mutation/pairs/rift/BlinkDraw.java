package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Blink while drawing or sprinting with a bow, or land a pearl with your bow ready. Your next shot homes in on the
 * creature in your sights.
 */
public final class BlinkDraw extends PairAbility<BlinkDraw.Config> {
  private static final Id CUE = Id.adapt("rift/blink_draw");
  private final Map<UUID, Long> drawnUntil = playerState();
  private final Map<UUID, Release> releases = playerState();

  public BlinkDraw(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lockRangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && holdsBow(player) && (RiftMoves.isPearl(e)
        || (RiftBlinkShifts.blinked(e) && (player.isHandRaised() || player.isSprinting())))) {
      drawnUntil.put(player.uuid(), System.currentTimeMillis() + Math.max(0L, getConfig().windowMillis));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, arrow)) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    Release release = releases.get(player.uuid());
    if (release != null && release.tick() == tick && release.launcher().equals(e.bow().type())) {
      if (getActiveLevel(player) > 0 && !RangedHeartseeker.isSeekingProjectile(arrow) && release.target().isValid()
          && !release.target().isDead()) {
        home(arrow, release.target());
      }
      return;
    }
    Long until = drawnUntil.remove(player.uuid());
    int level = getActiveLevel(player);
    if (until == null || System.currentTimeMillis() > until || level <= 0
        || RangedHeartseeker.isSeekingProjectile(arrow) || steersOwnShots(player)) {
      return;
    }
    LivingRef target = HeartseekerGuidance.lockCandidate(player, byLevel(getConfig().lockRangeByLevel, level));
    if (target != null && !isProtectedFriendly(player, target)
        && (target instanceof PlayerRef ? canPVP(player, target.location()) : canPVE(player, target.location()))
        && fire(player, target, target.location(), false, arrow)) {
      releases.put(player.uuid(), new Release(tick, e.bow().type(), target));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    drawnUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef arrow = context(ProjectileRef.class);
    LivingRef target = use.target();
    if (arrow == null || target == null) {
      return Outcome.MISSED;
    }
    RiftFidelity.outline(use.player(), "blink_draw:" + target.uuid(), target, RiftFidelity.TEAR,
        Math.max(1, getConfig().seekTicks) + 20, true);
    home(arrow, target);
    cue(target.location().add(0D, target.height() * 0.5D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(),
        (FxEmitter cueFx) -> RiftCues.ringRig(this, target.location().add(0D, target.height() * 0.5D, 0D), use.player(),
            1.0D, 0.35D));
    return Outcome.INSTANT;
  }

  private void home(ProjectileRef arrow, LivingRef target) {
    int seekTicks = Math.max(1, getConfig().seekTicks);
    if (!homingBolt(arrow, target, seekTicks)) {
      seek(arrow, target, HeartseekerGuidance.seekSpeed(arrow), seekTicks);
    }
  }

  /**
   * Where bolts are real the arrow becomes one homing bolt with a shard trail, flying the same path for everyone. A
   * trident is never replaced, so it only steers.
   */
  private boolean homingBolt(ProjectileRef arrow, LivingRef target, int seekTicks) {
    if (!BoltPort.current().available() || RangedProjectiles.TRIDENT.equals(arrow.type())) {
      return false;
    }
    double base = arrow.damage();
    double damage = Double.isFinite(base) ? base * Math.max(1D, arrow.velocity().length()) : 0D;
    Optional<Bolt> bolt = BoltPort.current().adopt(arrow, BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .gravity(0.05D)
        .damage(damage)
        .lifetimeTicks(Math.max(40, seekTicks + 40))
        .trail(RiftCues.RIFT_SHARD.type())
        .build());
    bolt.ifPresent((Bolt flying) -> flying.home(target, 12D));
    return bolt.isPresent();
  }

  private void seek(ProjectileRef arrow, LivingRef target, double speed, int ticksLeft) {
    AdaptApi.scheduler().runEntity(arrow, () -> {
      if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock() || !target.isValid() || target.isDead()
          || !target.location().sameWorld(arrow.location())) {
        return;
      }
      Vec3 aim = target.location().position().add(0D, target.height() * 0.5D, 0D).subtract(arrow.location().position());
      if (aim.lengthSquared() < 0.0001D) {
        return;
      }
      HeartseekerGuidance.fly(arrow, aim, speed);
      if (ticksLeft > 1) {
        seek(arrow, target, speed, ticksLeft - 1);
      }
    }, 1L);
  }

  /** Trueflight keeps its lock through the blink and steers the shot itself. */
  private static boolean steersOwnShots(PlayerRef player) {
    Trueflight trueflight = PairAbility.owned(Trueflight.ID, Trueflight.class);
    return trueflight != null && trueflight.isEnabled() && trueflight.getActiveLevel(player) > 0;
  }

  private boolean holdsBow(PlayerRef player) {
    return ShotFilter.launcher(getConfig().launchers, player.inventory().mainHand())
        || ShotFilter.launcher(getConfig().launchers, player.inventory().offHand());
  }

  /** The target one release seeks, so every arrow of a crossbow multishot follows it. */
  private record Release(long tick, Id launcher, LivingRef target) {
  }

  @ConfigDescription("Blink while drawing or sprinting with a bow, or land a pearl with your bow ready. Your next shot homes in on the creature in your sights.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the arrow loosed after the blink can lock on at levels 1, 2 and 3, in blocks.", impact = "Higher values lock on to creatures further away.")
    double[] lockRangeByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "How long after the blink the loosed arrow still locks on, in milliseconds.", impact = "Higher values give more time to aim.")
    long windowMillis = 2_500L;
    @ConfigDoc(value = "Longest the arrow steers toward its target, in ticks.", impact = "Higher values follow targets further.")
    int seekTicks = 60;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
  }
}
