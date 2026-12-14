package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.LivingRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Eases an entity's scale along a curve. Clients that can draw the curve get it once and blend it every frame; for
 * everyone else the transient step modifier moves every tick, and the entity's synced data is touched each tick so the
 * attribute goes out every tick instead of every tracker interval. Landing writes the end scale into the persistent
 * golem scale modifier, so a tween cut short by a restart leaves the scale it started from.
 */
public final class ScaleTween {
  /** Longest tween a client blends; a longer one only steps the attribute. */
  public static final int MAX_TICKS = 254;
  private static final Map<UUID, ScaleTween> RUNNING = new ConcurrentHashMap<>();

  private final LivingRef entity;
  private final double to;
  private final float[] curve;
  private final double rest;
  private boolean everyoneBlends;
  private volatile int tick;
  private volatile boolean stopped;
  private volatile boolean landed;
  private Runnable finish;

  private ScaleTween(LivingRef entity, double from, double to, int ticks, Ease ease, double rest) {
    this.entity = entity;
    this.to = GolemScale.clampScale(to);
    this.curve = curve(from, to, ticks, ease);
    this.rest = rest;
  }

  /**
   * Eases {@code entity}'s scale from {@code from} to {@code to} over {@code ticks} server ticks along {@code ease},
   * replacing any tween already on it. Call it on the entity's thread.
   */
  public static ScaleTween start(LivingRef entity, double from, double to, int ticks, Ease ease) {
    Objects.requireNonNull(entity, "entity");
    Objects.requireNonNull(ease, "ease");
    GolemAttribute scale = GolemScale.scaleOf(entity);
    ScaleTween tween = new ScaleTween(entity, from, to, Math.max(0, ticks), ease, scale == null ? 1D : rest(scale));
    ScaleTween before = RUNNING.put(entity.uuid(), tween);
    if (before != null) {
      before.stopped = true;
    }
    if (scale == null || ticks <= 0) {
      tween.land();
      return tween;
    }
    if (ticks <= MAX_TICKS) {
      tween.everyoneBlends = Engine.bridge().fx().scaleTween(entity, tween.curve);
    }
    tween.show(tween.curve[0]);
    tween.next();
    return tween;
  }

  /** The entity's scale attribute now, or 1 without one. */
  public static double current(LivingRef entity) {
    GolemAttribute scale = GolemScale.scaleOf(entity);
    return scale == null ? 1D : scale.value();
  }

  /** The tween easing {@code entity}'s scale, or null. */
  public static @Nullable ScaleTween running(LivingRef entity) {
    return entity == null ? null : RUNNING.get(entity.uuid());
  }

  /** The scale at every tick from 0 to {@code ticks}, held to the scale limits; overshoot in {@code ease} is kept. */
  static float[] curve(double from, double to, int ticks, Ease ease) {
    double start = GolemScale.clampScale(from);
    double end = GolemScale.clampScale(to);
    int length = Math.max(0, ticks);
    float[] scales = new float[length + 1];
    for (int index = 0; index <= length; index++) {
      double share = length == 0 ? 1D : (double) index / length;
      scales[index] = (float) GolemScale.clampScale(start + ((end - start) * ease.apply(share)));
    }
    scales[length] = (float) end;
    return scales;
  }

  /** Runs once on the entity's thread when the tween lands; never when it is cancelled or replaced. */
  public ScaleTween onFinish(Runnable action) {
    Objects.requireNonNull(action, "action");
    if (landed) {
      action.run();
    } else {
      finish = action;
    }
    return this;
  }

  /** Where the curve stands now: the {@code from} of a tween that takes over from this one. */
  public double scale() {
    return landed ? to : curve[Math.min(tick, curve.length - 1)];
  }

  public boolean active() {
    return !stopped && !landed && entity.isValid();
  }

  /** Stops where it stands; the scale stays there until another tween starts or the step is cleared. */
  public void cancel() {
    if (stopped || landed) {
      return;
    }
    stopped = true;
    RUNNING.remove(entity.uuid(), this);
    float held = curve[Math.min(tick, curve.length - 1)];
    Engine.bridge().fx().scaleTween(entity, new float[]{held, held});
  }

  private void next() {
    if (!AdaptApi.scheduler().runEntity(entity, this::step, 1L, this::retire)) {
      retire();
    }
  }

  private void step() {
    if (stopped) {
      return;
    }
    if (!entity.isValid()) {
      retire();
      return;
    }
    tick++;
    if (tick >= curve.length - 1) {
      land();
      return;
    }
    show(curve[tick]);
    next();
  }

  private void show(double scale) {
    GolemAttribute attribute = GolemScale.scaleOf(entity);
    if (attribute == null) {
      return;
    }
    GolemScale.setStepModifier(attribute, scale - rest);
    nudge();
  }

  private void land() {
    if (stopped) {
      return;
    }
    landed = true;
    tick = curve.length - 1;
    RUNNING.remove(entity.uuid(), this);
    GolemAttribute attribute = GolemScale.scaleOf(entity);
    if (attribute != null) {
      GolemScale.setModifier(attribute, GolemScale.modifierAmount(to));
      GolemScale.clearStepModifier(attribute);
      nudge();
    }
    Runnable action = finish;
    finish = null;
    if (action != null) {
      action.run();
    }
  }

  private void retire() {
    stopped = true;
    RUNNING.remove(entity.uuid(), this);
  }

  /** Marks the entity's synced data dirty with no visible change, so its tracker sends the attribute this tick. */
  private void nudge() {
    if (everyoneBlends) {
      return;
    }
    boolean silent = entity.isSilent();
    entity.setSilent(!silent);
    entity.setSilent(silent);
  }

  /** The scale without the transient step. */
  private static double rest(GolemAttribute scale) {
    double step = 0D;
    for (AttributeMod modifier : scale.modifiers()) {
      if (GolemScale.RITUAL_KEY.equals(modifier.key())) {
        step += modifier.amount();
      }
    }
    return scale.value() - step;
  }
}
