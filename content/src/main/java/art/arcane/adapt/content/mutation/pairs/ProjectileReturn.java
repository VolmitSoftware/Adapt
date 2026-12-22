package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Sends a projectile back: the same entity, never a copy, and at most once ({@code adapt:returned}). {@link #reverse}
 * aims it at a creature with its damage scaled; {@link #alongPath} flies it back along a recorded path.
 */
public final class ProjectileReturn {
  /** Speed a reversed projectile keeps at the least, in blocks per tick. */
  public static final double MIN_SPEED = 1.0D;

  private static final DataKey<Byte> RETURNED = DataKey.adapt("returned", DataCodecs.BYTE);
  private static final DataKey<Double> FACTOR = DataKey.adapt("returned-factor", DataCodecs.DOUBLE);
  private static final double REACH = 2.0D;
  private static final double HIT_MARGIN = 0.3D;

  private ProjectileReturn() {
  }

  /**
   * Turns {@code projectile} toward {@code target}, credited to {@code player}, its hits dealing {@code damageFactor}
   * times their damage. A trident keeps its thrower. False when it was returned before, is stuck, or the target may
   * not be harmed.
   */
  public static boolean reverse(PairAbility<?> owner, ProjectileRef projectile, PlayerRef player, LivingRef target,
                                double damageFactor) {
    if (!returnable(projectile) || target.isDead() || !target.isValid()
        || !TargetRules.harmable(owner, player, target)) {
      return false;
    }
    Vec3 from = projectile.location().position();
    Vec3 aim = target.location().position().add(0D, target.height() * 0.6D, 0D).subtract(from);
    if (aim.lengthSquared() < 1.0E-6D) {
      return false;
    }
    double speed = Math.max(MIN_SPEED, projectile.velocity().length());
    RangedProjectiles.redirect(projectile, player);
    projectile.setVelocity(aim.normalize().multiply(speed));
    projectile.data().set(RETURNED, (byte) 1);
    projectile.data().set(FACTOR, Math.max(0D, damageFactor));
    return true;
  }

  /**
   * Flies {@code shot} back along {@code reversedPath} over {@code ticks} ticks with gravity off. Each step is checked
   * for blocks (the flight stops at the first one) and creatures: every creature crossed that the shooter may harm,
   * never the shooter or an ally, takes {@code damage} once as ability damage and is handed to {@code onHit}. At the end
   * the projectile drops. False when nothing was started.
   */
  public static boolean alongPath(PairAbility<?> owner, PlayerRef shooter, ProjectileRef shot, List<Loc> reversedPath,
                                  int ticks, double damage, Consumer<LivingRef> onHit) {
    if (!returnable(shot) || reversedPath.isEmpty() || ticks <= 0 || !reversedPath.get(0).sameWorld(shot.location())) {
      return false;
    }
    shot.data().set(RETURNED, (byte) 1);
    shot.setGravity(false);
    shot.setVelocity(Vec3.ZERO);
    Flight flight = new Flight(owner, shooter, shot, List.copyOf(reversedPath),
        Math.max(1, (int) Math.ceil(reversedPath.size() / (double) ticks)), damage, onHit);
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(shot, () -> {
      if (!flight.step()) {
        TaskHandle handle = task.get();
        if (handle != null) {
          handle.cancel();
        }
      }
    }, 1L, 1L, () -> {
    }));
    return true;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Scale());
  }

  private static boolean returnable(ProjectileRef projectile) {
    return projectile.isValid() && !projectile.isDead() && !projectile.isInBlock() && !projectile.data().has(RETURNED);
  }

  /** True when the segment from {@code a} to {@code b} passes through {@code box}. */
  static boolean crosses(Vec3 a, Vec3 b, Box box) {
    double enter = 0D;
    double exit = 1D;
    double[] start = {a.x(), a.y(), a.z()};
    double[] delta = {b.x() - a.x(), b.y() - a.y(), b.z() - a.z()};
    double[] min = {box.minX(), box.minY(), box.minZ()};
    double[] max = {box.maxX(), box.maxY(), box.maxZ()};
    for (int axis = 0; axis < 3; axis++) {
      if (Math.abs(delta[axis]) < 1.0E-9D) {
        if (start[axis] < min[axis] || start[axis] > max[axis]) {
          return false;
        }
        continue;
      }
      double near = (min[axis] - start[axis]) / delta[axis];
      double far = (max[axis] - start[axis]) / delta[axis];
      enter = Math.max(enter, Math.min(near, far));
      exit = Math.min(exit, Math.max(near, far));
      if (enter > exit) {
        return false;
      }
    }
    return true;
  }

  private static final class Flight {
    private final PairAbility<?> owner;
    private final PlayerRef shooter;
    private final ProjectileRef shot;
    private final List<Loc> path;
    private final int stride;
    private final double damage;
    private final Consumer<LivingRef> onHit;
    private final Set<UUID> struck = new HashSet<>();
    private int next;

    Flight(PairAbility<?> owner, PlayerRef shooter, ProjectileRef shot, List<Loc> path, int stride, double damage,
           Consumer<LivingRef> onHit) {
      this.owner = owner;
      this.shooter = shooter;
      this.shot = shot;
      this.path = path;
      this.stride = stride;
      this.damage = damage;
      this.onHit = onHit;
    }

    /** One tick of flight; false once it ended. */
    boolean step() {
      if (!shot.isValid() || !shooter.isOnline() || next >= path.size()) {
        return land();
      }
      for (int moved = 0; moved < stride && next < path.size(); moved++) {
        Loc from = shot.location();
        Loc to = path.get(next++);
        if (!to.sameWorld(from)) {
          return land();
        }
        Vec3 delta = to.position().subtract(from.position());
        double length = delta.length();
        if (length > 1.0E-6D) {
          BlockHit wall = from.world().rayTraceBlockHit(from.position(), delta, length, false);
          if (wall != null) {
            sweep(from.position(), wall.position());
            shot.teleport(Loc.of(from.world(), wall.position()), TeleportCause.PLUGIN);
            return land();
          }
          sweep(from.position(), to.position());
        }
        shot.teleport(to, TeleportCause.PLUGIN);
      }
      return next < path.size() || land();
    }

    private void sweep(Vec3 a, Vec3 b) {
      Box around = new Box(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()),
          Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z())).expand(REACH);
      for (EntityRef entity : shot.world().entitiesIn(around, (EntityRef candidate) -> candidate instanceof LivingRef)) {
        LivingRef living = (LivingRef) entity;
        if (living.isDead() || living.uuid().equals(shooter.uuid()) || struck.contains(living.uuid())
            || TargetRules.isAlly(shooter, living) || !crosses(a, b, living.boundingBox().expand(HIT_MARGIN))
            || !TargetRules.harmable(owner, shooter, living)) {
          continue;
        }
        struck.add(living.uuid());
        AbilityDamage.deal(living, damage, shooter);
        onHit.accept(living);
      }
    }

    private boolean land() {
      if (shot.isValid()) {
        shot.setGravity(true);
        shot.setVelocity(new Vec3(0D, -0.1D, 0D));
      }
      return false;
    }
  }

  /** Scales the damage of reversed projectiles; registered once through {@link #register}. */
  public static final class Scale {
    @Handle(priority = EventPriority.LOW)
    public void on(EntityDamageByEntityEvent e) {
      if (e.damager() instanceof ProjectileRef projectile && projectile.data().has(FACTOR)) {
        e.setDamage(e.damage() * projectile.data().getOrDefault(FACTOR, 1D));
      }
    }
  }
}
