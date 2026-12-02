package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Rift leading Ranged, second ability: a Rift Blink while drawing a bow keeps the draw, and the arrow loosed soon after
 * landing seeks the creature in your sights like a Heartseeker shot.
 */
public final class BlinkDraw extends PairAbility<BlinkDraw.Config> {
  private static final Id CUE = Id.adapt("rift/blink_draw");

  private static final Id BOW = Id.minecraft("bow");
  private final Map<UUID, Long> drawnUntil = playerState();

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
    if (RiftBlinkShifts.blinked(e) && player.isHandRaised() && holdsBow(player) && getActiveLevel(player) > 0) {
      drawnUntil.put(player.uuid(), System.currentTimeMillis() + Math.max(0L, getConfig().windowMillis));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !BOW.equals(e.bow().type()) || !RangedProjectiles.isArrowLike(arrow)) {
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
        && (target instanceof PlayerRef ? canPVP(player, target.location()) : canPVE(player, target.location()))) {
      fire(player, target, target.location(), false, arrow);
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
    int seekTicks = Math.max(1, getConfig().seekTicks);
    RiftFidelity.outline(use.player(), "blink_draw:" + target.uuid(), target, RiftFidelity.TEAR, seekTicks + 20, true);
    if (!homingBolt(arrow, target, seekTicks)) {
      seek(arrow, target, HeartseekerGuidance.seekSpeed(arrow), seekTicks);
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.FUNCTIONAL, use.player(),
        (FxEmitter cueFx) -> cueFx
        .ring(Particles.CRIT, 0.7D, 10, 0D));
    return Outcome.INSTANT;
  }

  /** Where bolts are real the arrow becomes one homing bolt with a shard trail, flying the same path for everyone. */
  private boolean homingBolt(ProjectileRef arrow, LivingRef target, int seekTicks) {
    if (!BoltPort.current().available()) {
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

  private static boolean holdsBow(PlayerRef player) {
    return isBow(player.inventory().mainHand()) || isBow(player.inventory().offHand());
  }

  private static boolean isBow(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && BOW.equals(item.type());
  }

  @ConfigDescription("A Rift Blink while drawing keeps the draw, and the next arrow seeks the creature in your sights.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the arrow loosed after the blink can lock on at levels 1, 2 and 3, in blocks.", impact = "Higher values lock on to creatures further away.")
    double[] lockRangeByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "How long after the blink the loosed arrow still locks on, in milliseconds.", impact = "Higher values give more time to aim.")
    long windowMillis = 1_000L;
    @ConfigDoc(value = "Longest the arrow steers toward its target, in ticks.", impact = "Higher values follow targets further.")
    int seekTicks = 60;
  }
}
