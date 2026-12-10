package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.projectile.ProjectileCooperativeKeys;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.data.DataValue;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntToDoubleFunction;
import java.util.function.ToIntFunction;

/**
 * Pearl Rebound's bounce: a plain pearl tagged at launch bounces once off the first block it hits, steered toward the
 * thrower's crosshair, instead of teleporting there.
 */
public final class RiftPearlBounce {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final Id ENDER_PEARL_DAMAGE = Id.minecraft("ender_pearl");
  private static final Id TEAR_EDGE = Id.adapt("tear_edge");
  /** The pearl bolt's style: an ender pearl flying as one bolt. */
  public static final Id PEARL_BOLT = Id.adapt("pearl_bolt");
  public static final double PEARL_DRAG = 0.01D;
  private static final double PEARL_DAMAGE = 5D;
  private static final Map<Id, PearlLanding> LANDINGS = new ConcurrentHashMap<>();
  private static final Map<Id, ToIntFunction<PlayerRef>> EXTRA_BOUNCES = new ConcurrentHashMap<>();
  /** The pearl each Blinkstrider thrower has in the air: the thrown pearl, its rebound or the bolt it became. */
  private static final Map<UUID, EntityRef> IN_FLIGHT = new ConcurrentHashMap<>();

  private final IntToDoubleFunction aimBias;
  private final DoubleSupplier speed;
  private final Consumer<PlayerRef> onRebound;
  private final DataKey<Byte> reboundedKey = DataKey.adapt("rift_pearl_rebounded", DataCodecs.BYTE);
  private final DataKey<Integer> reboundLevelKey = DataKey.adapt("rift_pearl_rebound_level", DataCodecs.INT);
  private final DataKey<Integer> banksLeftKey = DataKey.adapt("rift_pearl_banks_left", DataCodecs.INT);
  private final DataKey<Byte> bankedKey = DataKey.adapt("rift_pearl_banked", DataCodecs.BYTE);

  /**
   * {@code aimBias} maps the tagged level to the crosshair steering share; {@code onRebound} runs on the thrower's
   * thread after each bounce while the owner passed to {@link #hit} is still active for them.
   */
  public RiftPearlBounce(IntToDoubleFunction aimBias, DoubleSupplier speed,
                         Consumer<PlayerRef> onRebound) {
    this.aimBias = aimBias;
    this.speed = speed;
    this.onRebound = onRebound;
  }

  /** The thrower of a plain, unclaimed ender pearl, or null. */
  public PlayerRef thrower(ProjectileRef pearl) {
    if (!pearl.type().equals(ENDER_PEARL) || !(pearl.shooter() instanceof PlayerRef p)) {
      return null;
    }
    return RiftPearls.isUnclaimedPearl(pearl, reboundLevelKey.id(), reboundedKey.id(), banksLeftKey.id(), bankedKey.id()) ? p : null;
  }

  /**
   * Marks the pearl to bounce {@code banks} times at {@code level}. Where bolts are real the pearl becomes one bolt
   * that banks off each face in place, steered toward the crosshair, and teleports the thrower where it finally lands.
   * A pearl already tagged keeps its tag, so a rebound pearl spawned mid-flight does not start over.
   */
  public void tag(SimpleAdaptation<?> owner, ProjectileRef pearl, PlayerRef p, int level, int banks) {
    if (pearl.data().get(reboundLevelKey) != null) {
      return;
    }
    pearl.data().set(reboundLevelKey, level);
    if (banks > 1) {
      pearl.data().set(banksLeftKey, banks - 1);
    }
    if (BoltPort.current().available()) {
      AdaptApi.scheduler().runEntity(pearl, () -> {
        if (pearl.isValid() && !pearl.isDead()) {
          bolt(owner, pearl, p, level, banks, PEARL_DRAG);
        }
      }, 1L);
    }
  }

  /**
   * Turns a thrown pearl into one bolt with {@code bounces} banks plus what pair abilities add, keeping its speed;
   * each bank steers toward the crosshair at this level's bias, and the last hit teleports the thrower there as a
   * pearl would. False where bolts are not real or the pearl could not be adopted.
   */
  public boolean bolt(SimpleAdaptation<?> owner, ProjectileRef pearl, PlayerRef p, int level, int bounces,
                      double drag) {
    int extra = 0;
    for (ToIntFunction<PlayerRef> contribution : EXTRA_BOUNCES.values()) {
      extra += Math.max(0, contribution.applyAsInt(p));
    }
    UUID thrower = p.uuid();
    BoltSpec spec = BoltSpec.builder(PEARL_BOLT)
        .gravity(0.03D)
        .drag(Math.max(0D, drag))
        .bounces(Math.max(0, bounces + extra))
        .trail(TEAR_EDGE)
        .lifetimeTicks(400)
        .onHit((BoltHit hit) -> boltHit(owner, thrower, level, hit))
        .build();
    Optional<Bolt> adopted = BoltPort.current().adopt(pearl, spec);
    adopted.ifPresent((Bolt bolt) -> IN_FLIGHT.computeIfPresent(thrower,
        (UUID id, EntityRef held) -> held.uuid().equals(pearl.uuid()) ? bolt.entity() : held));
    return adopted.isPresent();
  }

  /** Remembers {@code pearl} as the pearl {@code thrower} has in the air. */
  static void flying(UUID thrower, EntityRef pearl) {
    IN_FLIGHT.values().removeIf((EntityRef held) -> !held.isValid() || held.isDead());
    IN_FLIGHT.put(thrower, pearl);
  }

  /** Takes the pearl {@code thrower} has in the air; null once it landed or when none flies. */
  static @Nullable EntityRef takeFlying(UUID thrower) {
    EntityRef pearl = IN_FLIGHT.remove(thrower);
    return pearl != null && pearl.isValid() && !pearl.isDead() ? pearl : null;
  }

  /** Teleports {@code p} to {@code arrival} as a landing pearl does, with the pearl's landing damage. */
  static void arrive(PlayerRef p, Loc arrival) {
    p.teleport(arrival, TeleportCause.ENDER_PEARL).thenAccept((Boolean moved) -> {
      if (Boolean.TRUE.equals(moved)) {
        AdaptApi.scheduler().runEntity(p, () -> {
          p.setFallDistance(0F);
          p.damage(PEARL_DAMAGE, ENDER_PEARL_DAMAGE);
        });
      }
    });
  }

  private void boltHit(SimpleAdaptation<?> owner, UUID throwerId, int level, BoltHit hit) {
    PlayerRef p = AdaptApi.platform().host().player(throwerId);
    if (p == null || !p.isOnline() || p.isDead()) {
      hit.bolt().remove();
      return;
    }
    if (!hit.last()) {
      boolean rewarded = hit.bounce() == 0 || !owner.masterworked(p);
      Vec3 reflected = hit.velocity().lengthSquared() <= 1.0E-6D ? new Vec3(0D, 1D, 0D) : hit.velocity().normalize();
      Vec3 aim = p.eyeLocation().direction();
      Vec3 steered = RiftPearlRebound.reboundDirection(reflected, aim.lengthSquared() <= 1.0E-6D ? reflected
          : aim.normalize(), reflected, aimBias.applyAsDouble(level));
      hit.bolt().steer(steered.multiply(Math.max(hit.velocity().length(), speed.getAsDouble())));
      RiftPearlRebound.bounceFx(owner, p, hit.at());
      AdaptApi.scheduler().runEntity(p, () -> {
        if (rewarded && owner.getActiveLevel(p) > 0) {
          onRebound.accept(p);
        }
      });
      return;
    }
    Loc destination = hit.at();
    if (hit.velocity().lengthSquared() > 1.0E-6D) {
      destination = destination.add(hit.velocity().normalize().multiply(-0.35D));
    }
    for (PearlLanding landing : LANDINGS.values()) {
      Loc moved = landing.land(p, hit, destination);
      if (moved != null) {
        destination = moved;
      }
    }
    hit.bolt().remove();
    Loc arrival = destination.withRotation(p.location().yaw(), p.location().pitch());
    AdaptApi.scheduler().runEntity(p, () -> {
      if (!p.isOnline() || p.isDead() || !arrival.sameWorld(p.location())) {
        return;
      }
      arrive(p, arrival);
    });
  }

  /** Reads or moves where a pearl bolt lands: return the new spot, or null to leave it. */
  public interface PearlLanding {
    @Nullable Loc land(PlayerRef thrower, BoltHit hit, Loc destination);
  }

  /** Listens to pearl bolt landings under {@code source}; a later call with the same source replaces it. */
  public static void onLanding(Id source, PearlLanding landing) {
    LANDINGS.put(source, landing);
  }

  /** Adds banks to every pearl bolt the player throws; contributions add up. */
  public static void contributeBounces(Id source, ToIntFunction<PlayerRef> extra) {
    EXTRA_BOUNCES.put(source, extra);
  }

  /** Bounces a tagged pearl that hit a block; the hit is cancelled and a new pearl is thrown back. */
  public void hit(SimpleAdaptation<?> owner, ProjectileHitEvent e) {
    ProjectileRef pearl = e.projectile();
    if (!pearl.type().equals(ENDER_PEARL) || !(pearl.shooter() instanceof PlayerRef p)) {
      return;
    }

    if (e.hitBlock() == null || e.hitFace() == null) {
      return;
    }

    Integer level = pearl.data().get(reboundLevelKey);
    if (!RiftPearlRebound.shouldRebound(
        level,
        pearl.data().hasAny(reboundedKey.id()),
        RiftPearls.isUnclaimedPearl(pearl, reboundLevelKey.id(), reboundedKey.id(), banksLeftKey.id(), bankedKey.id())
    )) {
      return;
    }

    BlockFace face = e.hitFace();
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz()).normalize();
    Vec3 incoming = pearl.velocity();
    if (incoming.lengthSquared() <= 1.0E-6D) {
      incoming = normal.multiply(-1D);
    }

    Vec3 reflected = reflect(incoming, normal);
    if (reflected.lengthSquared() <= 1.0E-6D) {
      reflected = normal;
    }
    reflected = reflected.normalize();

    Integer banksLeft = pearl.data().get(banksLeftKey);
    int nextBanksLeft = banksLeft == null ? 0 : Math.max(0, banksLeft);
    boolean rewarded = !pearl.data().hasAny(bankedKey.id());
    Loc spawnAt = pearl.location().add(normal.multiply(0.35));
    Map<Id, DataValue> modifiers = ProjectileCooperativeKeys.snapshotCooperative(pearl.data());
    e.setCancelled(true);
    pearl.remove();

    Vec3 finalReflected = reflected;
    AdaptApi.scheduler().runEntity(p, () -> finishRebound(owner, p, spawnAt, normal, finalReflected, level, nextBanksLeft,
        rewarded, modifiers));
  }

  /** A pearl with {@code banksLeft} above 0 stays tagged at {@code level} and banks again. */
  private boolean launchReboundPearl(SimpleAdaptation<?> owner, PlayerRef p, UUID playerId, Loc spawnAt, Vec3 velocity,
                                     int level, int banksLeft, Map<Id, DataValue> modifiers) {
    EntityRef pearl = null;
    try {
      pearl = spawnAt.world().spawn(ENDER_PEARL, spawnAt, (EntityRef ignored) -> {
      });
      if (!(pearl instanceof ProjectileRef projectile)) {
        throw new IllegalStateException("No ender pearl was spawned");
      }
      projectile.setShooter(p);
      ProjectileCooperativeKeys.restore(projectile.data(), modifiers);
      if (banksLeft > 0) {
        projectile.data().set(reboundLevelKey, level);
        projectile.data().set(bankedKey, (byte) 1);
        if (banksLeft > 1) {
          projectile.data().set(banksLeftKey, banksLeft - 1);
        } else {
          projectile.data().remove(banksLeftKey);
        }
      } else {
        projectile.data().remove(banksLeftKey);
        projectile.data().set(reboundedKey, (byte) 1);
      }
      projectile.setVelocity(velocity);
      IN_FLIGHT.computeIfPresent(playerId, (UUID id, EntityRef held) -> projectile);
      RiftPearlRebound.bounceFx(owner, p, spawnAt);
      return true;
    } catch (RuntimeException error) {
      if (pearl != null && pearl.isValid()) {
        pearl.remove();
      }
      AdaptApi.log().error("Rift Pearl Rebound failed to create or configure a pearl for " + playerId
          + " at " + spawnAt + ".", null);
      AdaptApi.log().error("RiftPearlBounce failed", error);
      return false;
    }
  }

  private void finishRebound(SimpleAdaptation<?> owner, PlayerRef p, Loc spawnAt, Vec3 normal, Vec3 reflected, int level,
                             int banksLeft, boolean rewarded, Map<Id, DataValue> modifiers) {
    if (!p.isOnline()) {
      return;
    }

    double bias = aimBias.applyAsDouble(level);
    Vec3 aim = p.eyeLocation().direction();
    if (aim.lengthSquared() <= 1.0E-6D) {
      aim = reflected;
    }
    aim = aim.normalize();

    Vec3 velocity = RiftPearlRebound.reboundDirection(reflected, aim, normal, bias).multiply(speed.getAsDouble());
    UUID playerId = p.uuid();
    if (!AdaptApi.scheduler().runAt(spawnAt, () -> completeReboundSpawn(owner, p, playerId, spawnAt, velocity, level, banksLeft,
        rewarded, modifiers))) {
      AdaptApi.log().error("Rift Pearl Rebound could not schedule pearl creation for " + playerId
          + " at " + spawnAt + ".", null);
    }
  }

  private void completeReboundSpawn(SimpleAdaptation<?> owner, PlayerRef p, UUID playerId, Loc spawnAt, Vec3 velocity,
                                    int level, int banksLeft, boolean rewarded, Map<Id, DataValue> modifiers) {
    if (!owner.isRuntimeRegistered()) {
      return;
    }
    if (!launchReboundPearl(owner, p, playerId, spawnAt, velocity, level, banksLeft, modifiers)) {
      return;
    }
    if (!rewarded) {
      return;
    }
    if (!AdaptApi.scheduler().runEntity(p, () -> rewardRebound(owner, p))) {
      AdaptApi.log().warn("Rift Pearl Rebound created a pearl but could not schedule rewards for " + playerId + ".");
    }
  }

  private void rewardRebound(SimpleAdaptation<?> owner, PlayerRef p) {
    if (!p.isOnline() || !owner.isRuntimeRegistered() || owner.getActiveLevel(p) <= 0) {
      return;
    }
    onRebound.accept(p);
  }

  private static Vec3 reflect(Vec3 velocity, Vec3 normal) {
    double dot = velocity.dot(normal);
    return velocity.subtract(normal.multiply(2D * dot));
  }
}
