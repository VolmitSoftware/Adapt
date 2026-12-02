package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiPredicate;

/**
 * The damage bonus of Chronos time fields. Enemies a field holds take more damage from every source while it holds
 * them and for a short linger after it ends or they leave it. A projectile that was inside a field at any point of its
 * flight hits an enemy of that field harder, once. Overlapping fields never stack: each bonus is the largest single
 * field's, and the two bonuses multiply when such a projectile hits a held enemy.
 */
public final class ChronosFieldDamage {
  /** How long one sighting by a pulsing field counts as being inside it, covering the gap to its next pulse. */
  public static final long SIGHTING_MILLIS = 1_000L;
  private static final long PROJECTILE_MARK_MILLIS = 60_000L;
  private static final long SWEEP_INTERVAL_MILLIS = 1_000L;
  private static final int MAX_MARKED = 8_192;

  private static final Set<Zone> ZONES = ConcurrentHashMap.newKeySet();
  private static final Map<UUID, Map<Zone, Long>> HELD = new ConcurrentHashMap<>();
  private static final Map<UUID, ProjectileMark> PROJECTILES = new ConcurrentHashMap<>();
  private static final AtomicLong NEXT_SWEEP = new AtomicLong();
  private static final ThreadLocal<long[]> LAST_DISPATCH = ThreadLocal.withInitial(() -> new long[] {0L});

  private ChronosFieldDamage() {
  }

  /** A field's bonuses as fractions (0.25 is +25%) and how long the taken bonus outlasts the field. */
  public record Bonus(double taken, double projectile, long lingerMillis) {
    public static Bonus of(double taken, double projectile, int lingerTicks) {
      return new Bonus(fraction(taken), fraction(projectile), Math.max(0L, Math.min(1_200L, lingerTicks)) * 50L);
    }

    private static double fraction(double value) {
      return Double.isFinite(value) ? Math.max(0D, Math.min(10D, value)) : 0D;
    }
  }

  /** One field's reach in space and time; the ability ends it early or stretches it as the field changes. */
  public static final class Zone {
    private final UUID owner;
    private final Loc center;
    private final double radiusSquared;
    private final Bonus bonus;
    private final BiPredicate<UUID, EntityRef> shielded;
    private volatile long endsAt;

    private Zone(UUID owner, Loc center, double radius, long endsAt, Bonus bonus,
                 BiPredicate<UUID, EntityRef> shielded) {
      this.owner = owner;
      this.center = center;
      this.radiusSquared = radius * radius;
      this.endsAt = endsAt;
      this.bonus = bonus;
      this.shielded = shielded;
    }

    /** Moves the end out to {@code endsAt} when that is later. */
    public void extendTo(long endsAt) {
      this.endsAt = Math.max(this.endsAt, endsAt);
    }

    /** Ends the field at {@code now} if it was still running. */
    public void end(long now) {
      this.endsAt = Math.min(this.endsAt, now);
    }

    private boolean holds(long now) {
      return now < endsAt;
    }

    private boolean contains(Loc location) {
      return location != null && location.sameWorld(center) && location.distanceSquared(center) <= radiusSquared;
    }

    private boolean targets(EntityRef target) {
      return !target.uuid().equals(owner) && !shielded.test(owner, target);
    }
  }

  private record ProjectileMark(Zone zone, long markedAt) {
  }

  /**
   * A field of {@code owner}'s at {@code center} running until {@code endsAt}; {@code shielded} names the targets the
   * field leaves alone, given its owner.
   */
  public static Zone open(UUID owner, Loc center, double radius, long endsAt, Bonus bonus,
                          BiPredicate<UUID, EntityRef> shielded) {
    sweep();
    Zone zone = new Zone(owner, center, radius, endsAt, bonus, shielded);
    if (bonus.projectile() > 0D) {
      ZONES.add(zone);
    }
    return zone;
  }

  /** {@code entity}, already checked as an enemy of the field, is inside until it leaves or the field ends. */
  public static void enter(Zone zone, EntityRef entity, long now) {
    hold(zone, entity, Long.MAX_VALUE, now);
  }

  /** A pulsing field saw {@code entity}, already checked as an enemy of the field, inside it at {@code now}. */
  public static void seen(Zone zone, EntityRef entity, long now) {
    hold(zone, entity, now + SIGHTING_MILLIS, now);
  }

  /** {@code entity} left the field at {@code now}; its linger starts there. */
  public static void leave(Zone zone, EntityRef entity, long now) {
    if (entity instanceof ProjectileRef) {
      return;
    }
    Map<Zone, Long> held = HELD.get(entity.uuid());
    if (held != null) {
      held.computeIfPresent(zone, (Zone ignored, Long until) -> Math.min(until, now));
    }
  }

  private static void hold(Zone zone, EntityRef entity, long until, long now) {
    if (entity instanceof ProjectileRef projectile) {
      markProjectile(zone, projectile, now);
      return;
    }
    if (zone.bonus.taken() <= 0D || !zone.holds(now)) {
      return;
    }
    sweep();
    UUID id = entity.uuid();
    if (HELD.size() >= MAX_MARKED && !HELD.containsKey(id)) {
      return;
    }
    HELD.compute(id, (UUID ignored, Map<Zone, Long> held) -> {
      Map<Zone, Long> marks = held == null ? new ConcurrentHashMap<>() : held;
      marks.merge(zone, until, Math::max);
      return marks;
    });
  }

  private static void markProjectile(Zone zone, ProjectileRef projectile, long now) {
    if (zone.bonus.projectile() <= 0D) {
      return;
    }
    UUID id = projectile.uuid();
    if (PROJECTILES.size() >= MAX_MARKED && !PROJECTILES.containsKey(id)) {
      return;
    }
    PROJECTILES.merge(id, new ProjectileMark(zone, now), (ProjectileMark kept, ProjectileMark fresh) ->
        fresh.zone.bonus.projectile() > kept.zone.bonus.projectile() ? fresh : kept);
  }

  /** Scales a hit by the field bonuses on its target and on the projectile behind it; skips fixed ability strikes. */
  public static void handle(EntityDamageEvent e) {
    if (e instanceof EntityDamageByEntityEvent hit && AbilityDamage.fixed(hit)) {
      return;
    }
    apply(e, System.currentTimeMillis());
  }

  /** As {@link #handle} at {@code now}; each platform hit is scaled once however many fields' handlers see it. */
  static void apply(EntityDamageEvent e, long now) {
    if (e.isCancelled() || e.damage() <= 0D) {
      return;
    }
    long[] last = LAST_DISPATCH.get();
    if (last[0] == e.dispatchId()) {
      return;
    }
    last[0] = e.dispatchId();
    EntityRef damager = e instanceof EntityDamageByEntityEvent hit ? hit.damager() : null;
    double multiplier = multiplier(e.entity(), damager, now);
    if (multiplier > 1D) {
      e.setDamage(e.damage() * multiplier);
    }
  }

  /** The damage factor for a hit on {@code target} by {@code damager} at {@code now}; spends a projectile's mark. */
  static double multiplier(EntityRef target, @Nullable EntityRef damager, long now) {
    double taken = takenBonus(target, now);
    double projectile = damager instanceof ProjectileRef shot ? projectileBonus(shot, target, now) : 0D;
    return (1D + taken) * (1D + projectile);
  }

  private static double takenBonus(EntityRef target, long now) {
    Map<Zone, Long> held = HELD.get(target.uuid());
    if (held == null) {
      return 0D;
    }
    double best = 0D;
    for (Map.Entry<Zone, Long> mark : held.entrySet()) {
      Zone zone = mark.getKey();
      long until = Math.min(mark.getValue(), zone.endsAt) + zone.bonus.lingerMillis();
      if (now < until && !target.uuid().equals(zone.owner)) {
        best = Math.max(best, zone.bonus.taken());
      }
    }
    return best;
  }

  private static double projectileBonus(ProjectileRef projectile, EntityRef target, long now) {
    double best = 0D;
    ProjectileMark mark = PROJECTILES.remove(projectile.uuid());
    if (mark != null && now - mark.markedAt <= PROJECTILE_MARK_MILLIS && mark.zone.targets(target)) {
      best = mark.zone.bonus.projectile();
    }
    if (ZONES.isEmpty()) {
      return best;
    }
    Loc at = projectile.location();
    for (Zone zone : ZONES) {
      if (zone.bonus.projectile() > best && zone.holds(now) && zone.contains(at) && zone.targets(target)) {
        best = zone.bonus.projectile();
      }
    }
    return best;
  }

  /** Drops what is known about {@code entityId}, for an entity that left the world. */
  public static void forget(UUID entityId) {
    HELD.remove(entityId);
    PROJECTILES.remove(entityId);
  }

  /** Drops spent fields and marks; cheap to call often, works at most once a second. */
  private static void sweep() {
    long now = System.currentTimeMillis();
    long due = NEXT_SWEEP.get();
    if (now < due || !NEXT_SWEEP.compareAndSet(due, now + SWEEP_INTERVAL_MILLIS)) {
      return;
    }
    sweep(now);
  }

  static void sweep(long now) {
    ZONES.removeIf((Zone zone) -> !zone.holds(now));
    for (UUID id : HELD.keySet()) {
      HELD.computeIfPresent(id, (UUID ignored, Map<Zone, Long> held) -> {
        held.entrySet().removeIf((Map.Entry<Zone, Long> mark) ->
            now >= Math.min(mark.getValue(), mark.getKey().endsAt) + mark.getKey().bonus.lingerMillis());
        return held.isEmpty() ? null : held;
      });
    }
    PROJECTILES.values().removeIf((ProjectileMark mark) -> now - mark.markedAt > PROJECTILE_MARK_MILLIS);
  }
}
