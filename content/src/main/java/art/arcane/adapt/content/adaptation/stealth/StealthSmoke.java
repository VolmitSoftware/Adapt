package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.FieldVolumeRig;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Smoke Pellet's cloud: pulses that blind everything inside the thrower may harm, hide and conceal the players in it,
 * and make mobs drop their aggression on anyone concealed.
 */
public final class StealthSmoke {
  public static final int PULSE_INTERVAL_TICKS = 10;
  private static final int BLIND_TICKS = PULSE_INTERVAL_TICKS + 30;
  private static final int INVISIBILITY_TICKS = PULSE_INTERVAL_TICKS + 30;
  private static final int MAX_TARGET_HANDOFFS_PER_TICK = 24;
  private static final double AGGRO_CLEAR_RADIUS = 64D;
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id WARDEN = Id.minecraft("warden");
  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  private static final double PELLET_SPEED = 1.3D;
  private static final int PELLET_TICKS = 60;
  private static final int LAND_PUFFS = 6;
  private static final Rgb SMOKE_GREY = new Rgb(140, 135, 148);

  private final PulseFx pulseFx;
  private final Adaptation<?> owner;
  private final ConcurrentHashMap<UUID, Long> concealmentLeases = new ConcurrentHashMap<>();
  private final Set<CloudState> clouds = ConcurrentHashMap.newKeySet();
  private final AtomicBoolean closed = new AtomicBoolean();
  private final AtomicLong concealmentSequence = new AtomicLong();

  public StealthSmoke(Adaptation<?> owner) {
    this(owner, (cause, center, radius, left) ->
        StealthFx.smokePulse(Fx.now(owner, center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause), radius));
  }

  /**
   * A cloud whose smoke volumes {@code owner} fills with a drawn smoke screen instead of a bare shell; {@code owner}'s
   * damage rules decide who the cloud may blind.
   */
  public StealthSmoke(Adaptation<?> owner, PulseFx pulseFx) {
    this.owner = owner;
    this.pulseFx = pulseFx;
  }

  public @Nullable Field release(PlayerRef cause, Loc center, double radius, int pulses) {
    return release(cause, center, radius, pulses, FxArgs.EMPTY);
  }

  /**
   * Releases a cloud. Where fields exist it is also a smoke volume that blocks sight and is drawn as drifting smoke,
   * tinted by {@code look}, and the pulses only apply the cloud's rules; the volume is returned so it can be retinted.
   */
  public @Nullable Field release(PlayerRef cause, Loc center, double radius, int pulses, FxArgs look) {
    int lifetime = Math.max(1, pulses) * PULSE_INTERVAL_TICKS;
    Field field = FieldPort.current().open(center, FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius)
        .shape(FieldSpec.Shape.SPHERE, radius).lifetimeTicks(lifetime).owner(cause)
        .blocksSight().args(StealthFx.smokeArgs(look, lifetime)).build()).orElse(null);
    if (field != null) {
      FieldVolumeRig.pack(owner, center, FxKind.FUNCTIONAL, cause,
          PackLook.sized(PackLook.VEIL_SMALL, PackLook.VEIL, PackLook.VEIL_LARGE, radius), null, SMOKE_GREY,
          FieldSpec.Shape.SPHERE, radius, radius, lifetime);
    }
    CloudState cloud = new CloudState(cause, center, radius, pulses, field != null);
    clouds.add(cloud);
    AdaptApi.scheduler().runAt(center, () -> cloudPulse(cloud));
    return field;
  }

  /**
   * The pellet bursting at {@code at} into a cloud of {@code radius}: a smoke ring on the ground and puffs, dusted and
   * sounded by {@code ammo} when it is a block. Plays once per cloud.
   */
  public void land(PlayerRef cause, Loc at, double radius, @Nullable Id ammo) {
    FxCue cue = StealthFx.pelletLand(radius, ammo);
    Id block = cue.args().id("block", null);
    Id sound = cue.args().id("sound", null);
    Fx.cue(owner, at, cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause, (FxEmitter fallback) -> {
      ParticleSpec puff = block == null ? Particles.LARGE_SMOKE
          : Particles.blockCrack(AdaptApi.platform().host().items().blockState(block));
      fallback.ring(puff, radius * 0.4D, LAND_PUFFS, 0.1D);
      if (sound != null) {
        fallback.sound(sound, 0.5F, 0.8F);
      } else {
        fallback.sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.5F, 0.65F);
      }
    });
    StealthFx.pack(owner, at, cause, PackLook.VEIL_SMALL, SMOKE_GREY, Math.max(0.5D, radius * 0.4D), 6, null);
  }

  /**
   * Lobs a pellet of {@code item} from the player's eye along {@code direction} as a real thrown entity and runs
   * {@code landed} where it strikes; false where thrown entities do not exist, and the caller places the cloud itself.
   */
  public static boolean lob(PlayerRef thrower, ItemRef item, Vec3 direction, Consumer<Loc> landed) {
    if (!ThrownPort.current().available()) {
      return false;
    }
    Id style = GUNPOWDER.equals(item.type()) ? AdaptIds.EntityStyles.THROWN_PELLET : AdaptIds.EntityStyles.THROWN_ITEM;
    AtomicBoolean burst = new AtomicBoolean();
    Consumer<ThrownHit> hit = (ThrownHit struck) -> {
      if (burst.compareAndSet(false, true)) {
        AdaptApi.scheduler().runAt(struck.at(), () -> landed.accept(struck.at()));
      }
    };
    return ThrownPort.current().throwItem(thrower, item.copyWithAmount(1), thrower.eyeLocation(),
        direction.normalize().multiply(PELLET_SPEED), ThrownSpec.builder(style).spin(30D).lifetimeTicks(PELLET_TICKS)
            .onHit(hit).build()).isPresent();
  }

  public boolean isConcealed(PlayerRef player) {
    return concealmentLeases.containsKey(player.uuid());
  }

  /** Stops mobs from targeting a concealed player and drops their aggression. */
  public void onTarget(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || !isConcealed(player)) {
      return;
    }
    e.setCancelled(true);
    if (e.entity() instanceof MobRef mob) {
      clearAggroOwned(mob, player);
    }
  }

  public void forget(PlayerRef player) {
    concealmentLeases.remove(player.uuid());
  }

  /** Where one of this owner's clouds stands. */
  public record Cloud(Loc center, double radius) {
  }

  /** The cloud of this owner that holds {@code player}, the one whose centre is nearest when several do; null outside all. */
  public @Nullable Cloud cloudAround(PlayerRef player) {
    Loc at = player.location();
    CloudState holding = null;
    double nearest = Double.MAX_VALUE;
    for (CloudState cloud : clouds) {
      if (!cloud.center.world().equals(at.world())) {
        continue;
      }
      double distance = cloud.center.distanceSquared(at);
      if (distance <= cloud.radius * cloud.radius && distance < nearest) {
        holding = cloud;
        nearest = distance;
      }
    }
    return holding == null ? null : new Cloud(holding.center, holding.radius);
  }

  static boolean currentConcealmentLease(Long currentLease, long expectedLease) {
    return currentLease != null && currentLease == expectedLease;
  }

  /** Shows one pulse of a cloud; {@code pulsesLeft} counts down to 1. */
  public interface PulseFx {
    void pulse(PlayerRef cause, Loc center, double radius, int pulsesLeft);
  }

  public void close() {
    closed.set(true);
    concealmentLeases.clear();
    clouds.clear();
  }

  private void cloudPulse(CloudState cloud) {
    Loc center = cloud.center;
    if (closed.get() || cloud.pulsesLeft <= 0) {
      clouds.remove(cloud);
      return;
    }

    if (!cloud.volume) {
      pulseFx.pulse(cloud.cause, center, cloud.radius, cloud.pulsesLeft);
    }

    for (EntityRef nearby : StealthCore.nearbyEntities(center, cloud.radius, entity -> true)) {
      if (!(nearby instanceof LivingRef target)) {
        continue;
      }
      if (target instanceof PlayerRef player) {
        if (player.gameMode() == GameMode.SPECTATOR) {
          continue;
        }
        renewConcealment(player);
      }
      enqueueTarget(cloud, target, true);
    }
    double aggroRadius = Math.max(cloud.radius, AGGRO_CLEAR_RADIUS);
    for (EntityRef nearby : StealthCore.nearbyEntities(center, aggroRadius, entity -> entity instanceof MobRef)) {
      if (nearby instanceof MobRef mob) {
        enqueueTarget(cloud, mob, false);
      }
    }
    startTargetDispatch(cloud);

    cloud.pulsesLeft--;
    if (cloud.pulsesLeft > 0) {
      AdaptApi.scheduler().runAt(center, () -> cloudPulse(cloud), PULSE_INTERVAL_TICKS);
    } else {
      AdaptApi.scheduler().runAt(center, () -> clouds.remove(cloud), PULSE_INTERVAL_TICKS);
    }
  }

  private void enqueueTarget(CloudState cloud, LivingRef target, boolean cloudOccupant) {
    UUID targetId = target.uuid();
    if (!cloud.pendingIds.add(targetId)) {
      return;
    }
    cloud.pending.add(new TargetWork(target, cloudOccupant));
  }

  private void startTargetDispatch(CloudState cloud) {
    if (cloud.dispatching.compareAndSet(false, true)) {
      dispatchTargets(cloud);
    }
  }

  private void dispatchTargets(CloudState cloud) {
    if (closed.get()) {
      cloud.pending.clear();
      cloud.pendingIds.clear();
      cloud.dispatching.set(false);
      return;
    }

    for (int index = 0; index < MAX_TARGET_HANDOFFS_PER_TICK; index++) {
      TargetWork work = cloud.pending.poll();
      if (work == null) {
        finishTargetDispatch(cloud);
        return;
      }
      LivingRef target = work.target();
      cloud.pendingIds.remove(target.uuid());
      AdaptApi.scheduler().runEntity(target, () -> processTargetOwned(cloud, work));
    }
    if (!cloud.pending.isEmpty()) {
      AdaptApi.scheduler().runAt(cloud.center, () -> dispatchTargets(cloud), 1);
      return;
    }
    finishTargetDispatch(cloud);
  }

  private void finishTargetDispatch(CloudState cloud) {
    cloud.dispatching.set(false);
    if (!cloud.pending.isEmpty() && cloud.dispatching.compareAndSet(false, true)) {
      AdaptApi.scheduler().runAt(cloud.center, () -> dispatchTargets(cloud), 1);
    }
  }

  private void processTargetOwned(CloudState cloud, TargetWork work) {
    LivingRef target = work.target();
    if (closed.get() || !target.isValid() || target.isDead() || !target.world().equals(cloud.center.world())) {
      return;
    }
    if (work.cloudOccupant()) {
      if (target instanceof PlayerRef player && player.gameMode() == GameMode.SPECTATOR) {
        return;
      }
      Loc targetLocation = target.location();
      if (targetLocation.distanceSquared(cloud.center) > cloud.radius * cloud.radius) {
        return;
      }
      if (target.uuid().equals(cloud.cause.uuid()) || owner.canDamageTarget(cloud.cause, target)) {
        target.addEffect(EffectInstance.of(BLINDNESS, BLIND_TICKS, 0).withParticles(false).withIcon(false));
      }
      if (target instanceof PlayerRef player) {
        renewConcealment(player);
        applyInvisibilityOwned(player);
      }
    }
    if (target instanceof MobRef mob) {
      LivingRef currentTarget = mob.target();
      if (work.cloudOccupant()) {
        clearAggroOwned(mob, currentTarget);
      } else if (currentTarget instanceof PlayerRef player && isConcealed(player)) {
        clearAggroOwned(mob, player);
      } else if (mob.type().equals(WARDEN)
          && AdaptApi.platform().host().animals().angryAt(mob) instanceof PlayerRef player
          && isConcealed(player)) {
        clearAggroOwned(mob, player);
      }
    }
  }

  private void renewConcealment(PlayerRef player) {
    UUID playerId = player.uuid();
    long lease = concealmentSequence.incrementAndGet();
    concealmentLeases.put(playerId, lease);
    boolean scheduled = AdaptApi.scheduler().runEntity(player, () -> {
      Long currentLease = concealmentLeases.get(playerId);
      if (currentConcealmentLease(currentLease, lease)) {
        concealmentLeases.remove(playerId, currentLease);
      }
    }, INVISIBILITY_TICKS);
    if (!scheduled) {
      concealmentLeases.remove(playerId, lease);
    }
  }

  private void applyInvisibilityOwned(PlayerRef player) {
    EffectInstance current = player.effect(StealthFx.hide());
    if (current != null && current.durationTicks() > INVISIBILITY_TICKS + 5) {
      StealthVeil.concealEquipment(player, INVISIBILITY_TICKS);
      return;
    }
    StealthVeil.apply(player, INVISIBILITY_TICKS, 0);
  }

  /** Mobs within {@code radius} that hunt the player drop their aggression, as in a Smoke Pellet cloud; returns every mob there. */
  public static Set<UUID> shakeOff(PlayerRef player, double radius) {
    Set<UUID> mobs = new HashSet<>();
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      mobs.add(mob.uuid());
      AdaptApi.scheduler().runEntity(mob, () -> {
        LivingRef current = mob.target();
        if (current != null && current.uuid().equals(player.uuid())) {
          clearAggroOwned(mob, player);
        }
      });
    }
    return mobs;
  }

  /** Whether a mob within {@code radius} is targeting the player. */
  public static boolean hunted(PlayerRef player, double radius) {
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      LivingRef target = ((MobRef) entity).target();
      if (target != null && target.uuid().equals(player.uuid())) {
        return true;
      }
    }
    return false;
  }

  /** Makes the mob drop its target and aggression; a warden also forgets its anger at {@code currentTarget}. */
  public static void clearAggroOwned(MobRef mob, LivingRef currentTarget) {
    AdaptApi.platform().host().animals().forgetAggro(mob);
    if (mob.type().equals(WARDEN) && currentTarget != null) {
      AdaptApi.platform().host().animals().clearAnger(mob, currentTarget);
    }
  }

  private static final class CloudState {
    private final PlayerRef cause;
    private final Loc center;
    private final double radius;
    private final ConcurrentLinkedQueue<TargetWork> pending = new ConcurrentLinkedQueue<>();
    private final Set<UUID> pendingIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean dispatching = new AtomicBoolean();
    private final boolean volume;
    private int pulsesLeft;

    private CloudState(PlayerRef cause, Loc center, double radius, int pulsesLeft, boolean volume) {
      this.volume = volume;
      this.cause = cause;
      this.center = center;
      this.radius = radius;
      this.pulsesLeft = pulsesLeft;
    }
  }

  private record TargetWork(LivingRef target, boolean cloudOccupant) {
  }
}
