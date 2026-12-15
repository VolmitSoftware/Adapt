package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Nether, third ability: when an explosion throws you, a jump soon after rides the blast further and
 * you land without fall damage.
 */
public final class BlastRider extends PairAbility<BlastRider.Config> {
  private static final Id CUE = Id.adapt("agility/blast_rider");
  private static final Id CUE_LAND = Id.adapt("agility/blast_rider_land");
  private static final long IN_FLIGHT = -1L;
  private record Blast(long tick, Vec3 impulse) {}
  private record Launch(Vec3 velocity, Vec3 impulse) {}

  private final Map<UUID, Blast> blastAt = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, Long> riding = playerState();

  public BlastRider(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().throwByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    if (e.cause() == DamageCause.FALL) {
      Long touchdown = riding.remove(player.uuid());
      if (touchdown != null && (touchdown == IN_FLIGHT || touchdown == AgilityMoves.now())) {
        e.setCancelled(true);
        if (touchdown == IN_FLIGHT) {
          land(player);
        }
      }
      return;
    }
    if ((e.cause() == DamageCause.BLOCK_EXPLOSION || e.cause() == DamageCause.ENTITY_EXPLOSION)
        && getActiveLevel(player) > 0) {
      UUID id = player.uuid();
      // The blast can move a stationary player before their first grounded move event.
      wasOnGround.put(id, player.isOnGround());
      blastAt.put(id, new Blast(AgilityMoves.now(), null));
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityKnockbackEvent e) {
    if (e.cause() == EntityKnockbackEvent.Cause.EXPLOSION && e.entity() instanceof PlayerRef player) {
      // Save the actual impulse after knockback modifiers, before ground friction consumes it.
      blastAt.computeIfPresent(player.uuid(), (id, blast) -> blast.tick() == AgilityMoves.now()
          ? new Blast(blast.tick(), e.knockback().withY(0)) : blast);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    boolean ground = player.isOnGround();
    Boolean before = wasOnGround.put(id, ground);
    if (before == null || before == ground) {
      return;
    }
    if (ground) {
      long touchdown = AgilityMoves.now();
      if (riding.replace(id, IN_FLIGHT, touchdown)) {
        // Paper can post the grounded move before the fall damage on the same tick.
        Runnable expire = () -> riding.remove(id, touchdown);
        if (!AdaptApi.scheduler().runEntity(player, expire, 1L, expire)) {
          expire.run();
        }
        land(player);
      }
      return;
    }
    riding.computeIfPresent(id, (key, touchdown) -> touchdown == IN_FLIGHT ? touchdown : null);
    if (blastAt.containsKey(id) && e.from().sameWorld(e.to())) {
      tryRide(player, e.to().y() - e.from().y());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerJumpEvent e) {
    PlayerRef player = e.player();
    if (!blastAt.containsKey(player.uuid()) || !e.from().sameWorld(e.to())) {
      return;
    }
    tryRide(player, e.to().y() - e.from().y());
  }

  private void tryRide(PlayerRef player, double rise) {
    // Paper can still report the preceding downward velocity during a real jump.
    // Recover only its vertical component, bounded by a normal jump. Never scale a position packet as a push.
    Vec3 current = player.velocity();
    Vec3 velocity = current.withY(Math.max(current.y(), Math.min(.42D, rise)));
    if (velocity.y() <= getConfig().jumpVelocity) {
      return;
    }
    Blast blast = blastAt.remove(player.uuid());
    if (blast != null && AgilityMoves.now() - blast.tick() <= getConfig().windowTicks) {
      fire(player, null, player.location(), false, new Launch(velocity, blast.impulse()));
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    clearFlight(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    clearFlight(e.player());
  }

  private void clearFlight(PlayerRef player) {
    UUID id = player.uuid();
    blastAt.remove(id);
    wasOnGround.remove(id);
    riding.remove(id);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Launch launch = context(Launch.class);
    Vec3 takeoff = launch == null ? player.velocity() : launch.velocity();
    double factor = byLevel(getConfig().throwByLevel, use.level());
    // Add only the bonus part of the throw. Keep the player's existing lateral movement.
    Vec3 bonus = launch == null || launch.impulse() == null ? takeoff : launch.impulse().withY(takeoff.y());
    Vec3 push = takeoff.add(bonus.multiply(factor - 1));
    MotionPush.velocity(player, push);
    riding.put(player.uuid(), IN_FLIGHT);
    cue(player, new FxCue(CUE, FxArgs.builder().id("ability", getId()).vector("direction", push).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  private void land(PlayerRef player) {
    cue(player.location(), FxCue.of(CUE_LAND), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.crack(this, player.location(), 1.3D, 20, FxKind.AESTHETIC, player);
      fx.sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.4F, 1.4F);
    });
  }

  @ConfigDescription("A jump soon after an explosion throws you rides the blast further, and the landing does not hurt.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much the jump multiplies the throw at levels 1, 2 and 3.", impact = "Higher values ride blasts further.")
    double[] throwByLevel = {1.4D, 1.7D, 2D};
    @ConfigDoc(value = "Ticks after the blast a jump still rides it.", impact = "Higher values give more time to jump.")
    long windowTicks = 15L;
    @ConfigDoc(value = "Least upward speed leaving the ground that counts as a jump, in blocks per tick.", impact = "Higher values need a cleaner jump.")
    double jumpVelocity = 0.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
