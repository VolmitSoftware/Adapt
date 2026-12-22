package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Short-lived changes to what a mob wants: keep away from something, or lose sight of everything far off. */
public final class MobGoals {
  public static final Id AVOID = Id.adapt("pairs/avoid");
  /** How far past the edge an avoiding mob aims, well inside the 4 blocks it may ever be sent past it. */
  public static final double PAST_EDGE = 1.5D;
  private static final int AVOID_PRIORITY = 0;
  private static final int CLEANUP_GRACE_TICKS = 20;
  private static final int REPATH_TICKS = 10;
  private static final double FLEE_SPEED = 1.2D;
  private static final Map<UUID, Blind> BLIND = new ConcurrentHashMap<>();

  private MobGoals() {
  }

  /**
   * For {@code ticks}, while {@code mob} is within {@code radius} of {@code from} it walks out to just past the edge and
   * stops there; it is never sent more than 4 blocks past it. Bosses ignore it. Where mobs take no Adapt goals (Spigot)
   * it walks out once. False when nothing was set.
   */
  public static boolean avoid(MobRef mob, EntityRef from, double radius, int ticks) {
    if (ticks <= 0 || radius <= 0D || !mob.isValid() || mob.isDead() || TargetRules.isBoss(mob)) {
      return false;
    }
    MobGoalsRef goals = goals(mob);
    if (goals == null) {
      Loc edge = edge(mob, from, radius);
      return edge != null && mob.pathTo(edge, FLEE_SPEED);
    }
    goals.removeAll(AVOID);
    goals.add(AVOID_PRIORITY, new Avoid(mob, from, radius, AdaptApi.clock().tick() + ticks));
    AdaptApi.scheduler().runEntity(mob, () -> {
      MobGoalsRef current = mob.isValid() ? goals(mob) : null;
      if (current != null) {
        current.removeAll(AVOID);
      }
    }, (long) ticks + CLEANUP_GRACE_TICKS);
    return true;
  }

  /**
   * For {@code ticks}, {@code mob} drops its target and cannot take one farther than {@code maxTargetRange}. A second
   * call keeps the later end and takes the new range. Bosses ignore it.
   */
  public static boolean blind(MobRef mob, int ticks, double maxTargetRange) {
    if (ticks <= 0 || !mob.isValid() || mob.isDead() || TargetRules.isBoss(mob)) {
      return false;
    }
    long until = AdaptApi.clock().tick() + ticks;
    BLIND.merge(mob.uuid(), new Blind(until, Math.max(0D, maxTargetRange)),
        (Blind old, Blind next) -> new Blind(Math.max(old.until(), next.until()), next.range()));
    mob.setTarget(null);
    return true;
  }

  /** True while a {@link #blind} holds the mob. */
  public static boolean blinded(MobRef mob) {
    return active(mob.uuid()) != null;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup((UUID player) -> { }, BLIND::clear));
  }

  private static @Nullable MobGoalsRef goals(MobRef mob) {
    try {
      return mob.goals();
    } catch (IllegalStateException spigot) {
      // Spigot registers no goal factory; mob.goals() throws there.
      return null;
    }
  }

  private static @Nullable Blind active(UUID mob) {
    Blind blind = BLIND.get(mob);
    if (blind != null && blind.until() <= AdaptApi.clock().tick()) {
      BLIND.remove(mob, blind);
      return null;
    }
    return blind;
  }

  /** Just past the edge of the ring, on the line from {@code from} through the mob; null in another world. */
  static @Nullable Loc edge(EntityRef mob, EntityRef from, double radius) {
    Loc at = mob.location();
    Loc centre = from.location();
    if (!at.sameWorld(centre)) {
      return null;
    }
    Vec3 away = new Vec3(at.x() - centre.x(), 0D, at.z() - centre.z());
    if (away.lengthSquared() < 1.0E-6D) {
      away = Vec3.fromRotation(at.yaw(), 0F).withY(0D);
    }
    Vec3 step = away.normalize().multiply(radius + PAST_EDGE);
    return new Loc(at.world(), centre.x() + step.x(), at.y(), centre.z() + step.z(), at.yaw(), at.pitch());
  }

  private record Blind(long until, double range) {
  }

  private static final class Avoid implements AdaptGoal {
    private final MobRef mob;
    private final EntityRef from;
    private final double radius;
    private final long until;
    private int repath;

    private Avoid(MobRef mob, EntityRef from, double radius, long until) {
      this.mob = mob;
      this.from = from;
      this.radius = radius;
      this.until = until;
    }

    @Override
    public Id key() {
      return AVOID;
    }

    @Override
    public Set<GoalFlag> flags() {
      return EnumSet.of(GoalFlag.MOVE);
    }

    @Override
    public boolean shouldActivate() {
      if (AdaptApi.clock().tick() >= until || !mob.isValid() || mob.isDead() || !from.isValid()) {
        return false;
      }
      Loc at = mob.location();
      Loc centre = from.location();
      return at.sameWorld(centre) && at.distanceSquared(centre) < radius * radius;
    }

    @Override
    public void start() {
      repath = 0;
    }

    @Override
    public void tick() {
      if (--repath > 0) {
        return;
      }
      repath = REPATH_TICKS;
      Loc edge = edge(mob, from, radius);
      if (edge != null) {
        mob.pathTo(edge, FLEE_SPEED);
      }
    }

    @Override
    public void stop() {
      mob.stopPathing();
    }
  }

  /** Vetoes far targets for blinded mobs and drops them with the mob. */
  public static final class Watch {
    @Handle(priority = EventPriority.HIGH)
    public void on(EntityTargetEvent e) {
      LivingRef target = e.target();
      if (target == null || !(e.entity() instanceof MobRef mob)) {
        return;
      }
      Blind blind = active(mob.uuid());
      if (blind == null) {
        return;
      }
      Loc at = mob.location();
      Loc to = target.location();
      if (!at.sameWorld(to) || at.distanceSquared(to) > blind.range() * blind.range()) {
        e.setCancelled(true);
      }
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(EntityDeathEvent e) {
      BLIND.remove(e.entity().uuid());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(EntityRemoveEvent e) {
      BLIND.remove(e.entity().uuid());
    }
  }
}
