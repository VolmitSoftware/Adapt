package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.platform.entity.MobRef;

import java.util.List;

/** Which of a player's golems the Axes and Golemancy abilities may call on. */
final class AxesGolems {
  private AxesGolems() {
  }

  /** Whether the golem has a live body. */
  static boolean alive(GolemHandle golem) {
    MobRef body = golem.entity();
    return body != null && body.isValid() && !body.isDead();
  }

  /** The golem's health as a share of its maximum, 0 when it has none. */
  static double healthShare(MobRef body) {
    double max = body.maxHealth();
    return max <= 0D ? 0D : body.health() / max;
  }

  /**
   * Whether the golem answers a squad call: it follows its owner or carries a Guardian Core, and is not on a job in
   * Work mode with a worker core.
   */
  static boolean answers(GolemHandle golem) {
    if (!alive(golem) || !golem.body().fights()) {
      return false;
    }
    List<GolemCoreType> cores = golem.state().cores();
    boolean guardian = cores.contains(GolemCoreType.GUARDIAN);
    boolean worker = false;
    for (GolemCoreType core : cores) {
      worker |= core != GolemCoreType.BLANK && core != GolemCoreType.GUARDIAN;
    }
    GolemMode mode = golem.mode();
    if (mode == GolemMode.WORK && worker) {
      return false;
    }
    return mode == GolemMode.FOLLOW || guardian;
  }
}
