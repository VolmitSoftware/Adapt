package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A dormant golem bows its head and stands still; woken, it lifts it before it moves again. The head is turned in
 * small steps every client eases between, so the pose holds on every client and is saved with the golem.
 */
final class GolemSlump {
  static final float BOWED = 40F;
  static final float COPPER_BOWED = 15F;
  static final int STEPS = 4;
  static final int STEP_TICKS = 2;
  private static final Map<UUID, Object> MOVING = new ConcurrentHashMap<>();

  private GolemSlump() {
  }

  /** The golem's head lowers to its bow over {@code STEPS} steps. */
  static void bow(GolemPlatform platform, MobRef golem) {
    glide(platform, golem, claim(golem), golem.location().pitch(), bowed(GolemBody.of(golem).orElse(null)), 1, Ease.IN_OUT_SINE, null);
  }

  /**
   * How far a golem of {@code body} bows asleep. The copper golem's big head carries its whole top half, so it only
   * nods; the others hang their heads.
   */
  static float bowed(GolemBody body) {
    return body == GolemBody.COPPER ? COPPER_BOWED : BOWED;
  }

  /** The golem's head comes up level, then {@code then} runs. */
  static void lift(GolemPlatform platform, MobRef golem, Runnable then) {
    Object token = claim(golem);
    float from = golem.location().pitch();
    if (Math.abs(from) < 1F) {
      MOVING.remove(golem.uuid(), token);
      then.run();
      return;
    }
    glide(platform, golem, token, from, 0F, 1, Ease.OUT_QUAD, then);
  }

  /** The head's pitch at step {@code step} of {@code STEPS} from {@code from} to {@code to}. */
  static float pitch(float from, float to, int step, Ease ease) {
    return (float) (from + ((to - from) * ease.apply(step / (double) STEPS)));
  }

  private static Object claim(MobRef golem) {
    Object token = new Object();
    MOVING.put(golem.uuid(), token);
    return token;
  }

  private static void glide(GolemPlatform platform, MobRef golem, Object token, float from, float to, int step, Ease ease,
                            Runnable then) {
    if (MOVING.get(golem.uuid()) != token) {
      return;
    }
    if (!golem.isValid()) {
      MOVING.remove(golem.uuid(), token);
      return;
    }
    Loc at = golem.location();
    golem.teleport(at.withRotation(at.yaw(), pitch(from, to, step, ease)), TeleportCause.PLUGIN, true);
    if (step >= STEPS) {
      MOVING.remove(golem.uuid(), token);
      if (then != null) {
        then.run();
      }
      return;
    }
    if (!platform.runEntity(golem, () -> glide(platform, golem, token, from, to, step + 1, ease, then), STEP_TICKS)) {
      MOVING.remove(golem.uuid(), token);
      if (then != null) {
        then.run();
      }
    }
  }
}
