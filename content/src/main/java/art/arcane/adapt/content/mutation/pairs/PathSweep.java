package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * The collision pass of a dash, slide or charge: each tick one box from the mover's (or its mount's) last server
 * position to the current one, widened by a radius, and each creature inside it handed to {@code strike} once.
 */
public final class PathSweep {
  private final PlayerRef mover;
  private final double radius;
  private final int maxTicks;
  private final int maxTargets;
  private final BiPredicate<PlayerRef, LivingRef> strike;
  private final Set<UUID> seen = new HashSet<>();
  private final WorldRef world;
  private Vec3 last;
  private int ticks;
  private int targets;
  private volatile boolean ended;
  private TaskHandle task;

  private PathSweep(PlayerRef mover, double radius, int maxTicks, int maxTargets,
                    BiPredicate<PlayerRef, LivingRef> strike) {
    this.mover = mover;
    this.radius = Math.max(0D, radius);
    this.maxTicks = maxTicks;
    this.maxTargets = maxTargets;
    this.strike = strike;
    this.world = mover.world();
    this.last = body().location().position();
  }

  /**
   * Sweeps now and on each of the next {@code maxTicks} ticks. {@code strike} returns whether the creature counted
   * toward {@code maxTargets}. Ends early at that count, on the mover's death, logout or world change, or on cancel.
   * The mover and its mount are never passed; players, pets and claimed creatures are, so {@code strike} filters them.
   */
  public static Subscription track(PlayerRef mover, double radius, int maxTicks, int maxTargets,
                                   BiPredicate<PlayerRef, LivingRef> strike) {
    PathSweep sweep = new PathSweep(mover, radius, maxTicks, maxTargets, strike);
    if (!sweep.step()) {
      return Subscription.NONE;
    }
    sweep.task = AdaptApi.scheduler().repeatEntity(mover, () -> {
      if (!sweep.step()) {
        sweep.end();
      }
    }, 1L, 1L, sweep::end);
    return sweep::end;
  }

  private EntityRef body() {
    EntityRef vehicle = mover.vehicle();
    return vehicle != null ? vehicle : mover;
  }

  /** One sweep; false once the pass is over. */
  private boolean step() {
    if (ended || !mover.isOnline() || mover.isDead() || !mover.world().uid().equals(world.uid())) {
      return false;
    }
    EntityRef body = body();
    Loc at = body.location();
    Vec3 now = at.position();
    Box box = new Box(Math.min(last.x(), now.x()), Math.min(last.y(), now.y()), Math.min(last.z(), now.z()),
        Math.max(last.x(), now.x()), Math.max(last.y(), now.y()) + body.height(), Math.max(last.z(), now.z()))
        .expand(radius);
    last = now;
    for (EntityRef entity : world.entitiesIn(box, (EntityRef candidate) -> candidate instanceof LivingRef)) {
      if (targets >= maxTargets) {
        return false;
      }
      LivingRef living = (LivingRef) entity;
      if (living.uuid().equals(mover.uuid()) || living.uuid().equals(body.uuid()) || living.isDead()
          || !seen.add(living.uuid())) {
        continue;
      }
      if (strike.test(mover, living)) {
        targets++;
      }
    }
    return targets < maxTargets && ticks++ < maxTicks;
  }

  private void end() {
    ended = true;
    TaskHandle handle = task;
    if (handle != null) {
      handle.cancel();
    }
  }
}
