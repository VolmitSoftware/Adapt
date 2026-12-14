package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a golem acts out its work with its own vanilla animations: it turns to the job and winds up, and the act waits for
 * the wind-up to come down; it hands its cargo into a chest as an item that arcs from it into the open lid.
 */
public final class GolemActing {
  static final int TOSS_TICKS = 8;
  private static final int TICK_MILLIS = 50;
  private static final int IRON_LEAD = 8;
  private static final int LEAD = 4;
  private static final int HOLD = 3;
  private static final double LEAN = 0.9D;
  private static final long WOUND_MILLIS = 1_000L;
  private static final double TOSS_SIZE = 0.4D;
  private static final double TOSS_ARC = 0.55D;
  private static final double TOSS_REACH = 32D;
  private static final double CHEST_HEIGHT = 0.65D;
  private static final double AHEAD = 0.35D;
  private static final double GONE = 0.001D;
  private static final Map<UUID, Long> WOUND = new ConcurrentHashMap<>();

  private GolemActing() {
  }

  /**
   * Ticks before the act a golem of {@code body} starts its wind-up. The iron golem's swing of both arms rises for five
   * ticks and comes down level about eight ticks in, so it starts that much early; the others turn and swing on the act.
   */
  static int lead(GolemBody body) {
    return body == GolemBody.IRON ? IRON_LEAD : LEAD;
  }

  /** The first whole number of brain pulses of {@code pulseTicks} that covers {@code ticks}. */
  static int onPulse(int ticks, int pulseTicks) {
    int pulse = Math.max(1, pulseTicks);
    return Math.max(1, (ticks + pulse - 1) / pulse) * pulse;
  }

  /**
   * The golem turns to {@code target} and winds up for an act that lands on the first brain pulse its wind-up covers,
   * which this returns in ticks; 0 when it is in no state to show one. An iron golem starts its two-armed swing so it
   * comes down on the act; a frost golem, which has no arms, leans its head back and then forward into the act.
   */
  static int windUp(MobRef golem, Loc target, int pulseTicks) {
    if (!golem.isValid() || !golem.isAware()) {
      return 0;
    }
    GolemBody body = GolemBody.of(golem).orElse(null);
    int lead = lead(body);
    int act = onPulse(lead, pulseTicks);
    if (body == GolemBody.FROST) {
      lean(golem, target, act);
    } else {
      face(golem, target, act + HOLD);
    }
    if (body == GolemBody.IRON) {
      AdaptApi.scheduler().runEntity(golem, () -> {
        if (golem.isValid() && golem.isAware() && AccentPort.current().play(golem, AccentPort.Accent.ARMS_RAISED)) {
          WOUND.put(golem.uuid(), AdaptApi.clock().millis());
        }
      }, act - lead);
    }
    return act;
  }

  /** Looks above {@code target} until a tick before {@code act}, then below it through the act, then at it. */
  private static void lean(MobRef golem, Loc target, int act) {
    Loc feet = golem.location();
    double reach = Math.max(1D, Math.hypot(target.x() - feet.x(), target.z() - feet.z()));
    Loc back = target.add(0D, reach * LEAN, 0D);
    Loc forward = target.add(0D, -reach * LEAN, 0D);
    golem.lookAt(back);
    int[] tick = {0};
    TaskHandle[] task = new TaskHandle[1];
    task[0] = AdaptApi.scheduler().repeatEntity(golem, () -> {
      int now = ++tick[0];
      if (now > act + HOLD + HOLD || !golem.isValid()) {
        if (task[0] != null) {
          task[0].cancel();
        }
        return;
      }
      golem.lookAt(now < act - 1 ? back : now <= act + HOLD ? forward : target);
    }, 1L, 1L, null);
  }

  /** Whether an iron golem's swing for the act landing now has already started, and forgets it. */
  public static boolean wound(MobRef golem) {
    Long at = WOUND.remove(golem.uuid());
    return at != null && AdaptApi.clock().millis() - at <= WOUND_MILLIS;
  }

  /** Keeps {@code golem} looking at {@code target} for {@code ticks}, through its own look control. */
  public static void face(MobRef golem, Loc target, int ticks) {
    if (!golem.isValid()) {
      return;
    }
    golem.lookAt(target);
    int[] left = {Math.max(1, ticks)};
    TaskHandle[] task = new TaskHandle[1];
    task[0] = AdaptApi.scheduler().repeatEntity(golem, () -> {
      if (--left[0] <= 0 || !golem.isValid()) {
        if (task[0] != null) {
          task[0].cancel();
        }
        return;
      }
      golem.lookAt(target);
    }, 1L, 1L, null);
  }

  /**
   * The golem turns to {@code container} and one of {@code item} leaves its chest and arcs into it, landing on the first brain pulse its
   * flight covers, which this returns in ticks; 0 when none plays. Only a look: the items themselves move once, when
   * the golem deposits.
   */
  static int toss(MobRef golem, BlockRef container, ItemRef item, int pulseTicks) {
    Adaptation<?> owner = GolemancyRuntime.protectionPolicy().orElse(null);
    if (owner == null || item == null || item.isEmpty() || !golem.isValid()) {
      return 0;
    }
    Loc feet = golem.location();
    Loc lid = new Loc(feet.world(), container.x() + 0.5D, container.y() + 0.6D, container.z() + 0.5D);
    if (!lid.sameWorld(feet)) {
      return 0;
    }
    int act = onPulse(TOSS_TICKS, pulseTicks);
    face(golem, lid, act + HOLD);
    ItemRef shown = item.copyWithAmount(1);
    AdaptApi.scheduler().runEntity(golem, () -> {
      if (!golem.isValid()) {
        return;
      }
      Loc at = golem.location();
      Vec3 toward = lid.position().subtract(at.position());
      Vec3 flat = new Vec3(toward.x(), 0D, toward.z());
      Vec3 ahead = flat.length() < 1.0E-3D ? Vec3.ZERO : flat.normalize().multiply(AHEAD);
      Loc from = at.add(ahead).add(0D, golem.height() * CHEST_HEIGHT, 0D);
      Vec3 path = lid.position().subtract(from.position());
      AdaptApi.scheduler().runAt(from, () -> fly(owner, from, path, shown, TOSS_TICKS));
    }, act - TOSS_TICKS);
    return act;
  }

  private static void fly(Adaptation<?> owner, Loc from, Vec3 path, ItemRef item, int ticks) {
    DisplayRig rig = DisplayRig.open(owner, from, TOSS_REACH, ticks + 10, FxKind.AESTHETIC, null, GolemRigs::everyone);
    ItemDisplayRef part = rig == null ? null : rig.item(item, tossPose(0, ticks, path), Billboard.FIXED, null);
    if (rig == null || part == null) {
      if (rig != null) {
        rig.close();
      }
      return;
    }
    RigTimeline flight = RigTimeline.on(rig, 1).length(ticks);
    flight.motion(part, (int tick) -> tossPose(tick, ticks, path));
    flight.start();
  }

  /**
   * The tossed item at {@code tick} of {@code ticks}, from the golem toward {@code path}: it pops out to full size over
   * two ticks, rides a low arc turning a quarter, and shrinks away over the last two as it drops into the chest.
   */
  static Transform tossPose(int tick, int ticks, Vec3 path) {
    double share = Math.min(1D, tick / (double) Math.max(1, ticks));
    Vec3 at = path.multiply(Ease.IN_OUT_SINE.apply(share)).add(0D, TOSS_ARC * Math.sin(Math.PI * share), 0D);
    double size;
    if (tick <= 2) {
      size = TOSS_SIZE * Ease.OUT_QUAD.apply(tick / 2D);
    } else if (tick >= ticks - 2) {
      size = TOSS_SIZE * (1D - Ease.IN_QUAD.apply((tick - (ticks - 2)) / 2D));
    } else {
      size = TOSS_SIZE;
    }
    double scale = Math.max(GONE, size);
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) (Math.PI / 2D * share));
    return new Transform(at, turn, new Vec3(scale, scale, scale), Quat.IDENTITY);
  }
}
