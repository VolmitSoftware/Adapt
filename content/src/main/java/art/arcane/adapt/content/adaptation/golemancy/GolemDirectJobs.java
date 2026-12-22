package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Walks a bound golem through caller-supplied cells while its brain is held, then hands control back. */
public final class GolemDirectJobs {
  static final long STEP_TICKS = 10L;
  static final int STUCK_STEPS = 20;
  private static final Set<UUID> DRIVING = ConcurrentHashMap.newKeySet();

  private GolemDirectJobs() {
  }

  /** Caller steps for {@link #drive}. All calls run on the golem's thread. */
  public interface GolemDirectJob {
    /** The next cell to work, or null when the job is done. Called again after every {@link #act}. */
    @Nullable BlockRef next(GolemHandle golem);

    /** Works the cell once the golem stands within {@link #reach()} of it. */
    void act(GolemHandle golem, BlockRef cell);

    default double reach() {
      return 2.5D;
    }

    /** The job ends once the owner is offline, in another world or farther than this. */
    default double ownerRange() {
      return 32D;
    }

    /** Called once when the job ends for any reason. */
    default void finished(GolemHandle golem) {
    }
  }

  /**
   * Holds the golem's brain and walks it through {@code job} until the job runs out of cells, a cell stays out of reach,
   * the owner leaves range or the golem retires; then releases the brain so it resumes its mode. Cells in unloaded chunks
   * end the job instead of loading them. False when the golem cannot start or already runs a direct job.
   */
  public static boolean drive(GolemHandle golem, GolemDirectJob job) {
    MobRef body = golem.entity();
    if (golem.isRetired() || golem.isDormant() || body == null || !body.isValid() || job == null || !DRIVING.add(golem.id())) {
      return false;
    }
    Optional<GolemBrain> brain = GolemancyRuntime.brain(body);
    brain.ifPresent((GolemBrain held) -> held.holdNavigation(true));
    Run run = new Run(golem, body, job, brain);
    run.schedule(0L);
    return true;
  }

  /** True while {@code golem} runs a direct job. */
  public static boolean driving(GolemHandle golem) {
    return DRIVING.contains(golem.id());
  }

  private static final class Run {
    private final GolemHandle golem;
    private final MobRef body;
    private final GolemDirectJob job;
    private final Optional<GolemBrain> brain;
    private @Nullable BlockRef cell;
    private int stuck;
    private boolean ended;

    private Run(GolemHandle golem, MobRef body, GolemDirectJob job, Optional<GolemBrain> brain) {
      this.golem = golem;
      this.body = body;
      this.job = job;
      this.brain = brain;
    }

    private void schedule(long delay) {
      if (!AdaptApi.scheduler().runEntity(body, this::step, delay, this::end)) {
        end();
      }
    }

    private void step() {
      if (ended) {
        return;
      }
      if (golem.isRetired() || golem.isDormant() || !body.isValid() || !ownerNear()) {
        end();
        return;
      }
      if (cell == null) {
        cell = job.next(golem);
        stuck = 0;
        if (cell == null) {
          end();
          return;
        }
      }
      BlockRef target = cell;
      if (!target.world().isChunkLoaded(target.x() >> 4, target.z() >> 4)) {
        end();
        return;
      }
      if (GolemWorkMotion.walkTo(golem, target, job.reach())) {
        job.act(golem, target);
        cell = null;
        schedule(0L);
        return;
      }
      stuck++;
      if (stuck > STUCK_STEPS) {
        end();
        return;
      }
      schedule(STEP_TICKS);
    }

    private boolean ownerNear() {
      PlayerRef owner = AdaptApi.platform().host().player(golem.owner());
      if (owner == null || !owner.isOnline()) {
        return false;
      }
      Loc here = body.location();
      double range = job.ownerRange();
      return here.distanceSquared(owner.location()) <= range * range;
    }

    private void end() {
      if (ended) {
        return;
      }
      ended = true;
      DRIVING.remove(golem.id());
      brain.ifPresent((GolemBrain held) -> held.holdNavigation(false));
      job.finished(golem);
    }
  }
}
