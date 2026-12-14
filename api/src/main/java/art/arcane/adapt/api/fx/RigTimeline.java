package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleFunction;

/**
 * Choreography for the parts of one {@link DisplayRig}. Each part follows a {@link Pose}: a {@link Track} of eased
 * keys, or any function of the tick. Every {@code step} ticks the timeline sends each part its pose for that tick and
 * lets the client ease to it over the step, so a key at tick {@code k} is sent at {@code k} and reached a step later.
 * When the server runs below 20 TPS the easing stretches to the measured tick length, at most twice the step.
 *
 * <p>{@link #at Cues} run on their tick; a {@link #hold} stops the clock at its tick until its condition is met;
 * {@link #cancelInto} hands the parts to another timeline that starts from where they stand. The timeline closes the
 * rig once its last pose has arrived. It stops and closes the rig early when the rig closes, the world unloads, every
 * part is gone or the {@link #follow followed} entity is. Build and start it on the rig's region, and keep holds
 * within the lifetime the rig was opened with: the rig closes at its lifetime whatever the timeline is doing.
 */
@ApiStatus.Experimental
public final class RigTimeline {
  /** The default ticks between poses. */
  public static final int STEP = 2;

  private final DisplayRig rig;
  private final int step;
  private final List<DisplayRef> parts = new ArrayList<>();
  private final List<Pose> poses = new ArrayList<>();
  private final TreeMap<Integer, Runnable> cues = new TreeMap<>();
  private final TreeMap<Integer, BooleanSupplier> holds = new TreeMap<>();
  private int length;
  private @Nullable EntityRef followed;
  private @Nullable Runnable finished;
  private boolean started;
  private boolean stopped;
  private @Nullable BooleanSupplier holding;
  private int clock;
  private int posedAt;
  private int eased;
  private int sinceMeasure;
  private long measuredAt;

  private RigTimeline(DisplayRig rig, int step) {
    this.rig = rig;
    this.step = step;
  }

  /** A timeline on {@code rig} posing every {@link #STEP} ticks. */
  public static RigTimeline on(DisplayRig rig) {
    return on(rig, STEP);
  }

  /** A timeline on {@code rig} posing every {@code step} ticks. */
  public static RigTimeline on(DisplayRig rig, int step) {
    return new RigTimeline(rig, Math.max(1, step));
  }

  public DisplayRig rig() {
    return rig;
  }

  /** The tick of the last pose, at least the last key, cue or hold. */
  public int length() {
    return length;
  }

  /** Runs the timeline for at least {@code ticks}. */
  public RigTimeline length(int ticks) {
    length = Math.max(length, ticks);
    return this;
  }

  /** A track of keys for {@code part}, starting from wherever the part stands when the timeline starts. */
  public Track track(DisplayRef part) {
    Track track = new Track();
    motion(part, track);
    return track;
  }

  /** Moves {@code part} along {@code pose}; a null part, as a rig returns past its cap, is skipped. */
  public RigTimeline motion(@Nullable DisplayRef part, Pose pose) {
    if (part != null && pose != null) {
      parts.add(part);
      poses.add(pose);
    }
    return this;
  }

  /** Runs {@code cue} at {@code tick}: a sound, particles or an item swap. */
  public RigTimeline at(int tick, Runnable cue) {
    cues.merge(Math.max(0, tick), cue, (Runnable first, Runnable then) -> () -> {
      first.run();
      then.run();
    });
    return length(tick);
  }

  /** Stops the clock at {@code tick}, the parts standing still, until {@code until} is true; checked every step. */
  public RigTimeline hold(int tick, BooleanSupplier until) {
    holds.put(Math.max(0, tick), until);
    return length(tick);
  }

  /**
   * Stops the clock at {@code tick} until {@code until} completes, also exceptionally; to play something else on a
   * failure, {@link #cancelInto} it from the stage's own completion.
   */
  public RigTimeline hold(int tick, CompletionStage<?> until) {
    CompletableFuture<?> future = until.toCompletableFuture();
    return hold(tick, future::isDone);
  }

  /** Stops the timeline, closing the rig, once {@code entity} is removed, unloaded or out of the rig's world. */
  public RigTimeline follow(EntityRef entity) {
    followed = entity;
    return this;
  }

  /** Runs {@code completion} after the timeline played to its end and closed the rig; not when it stops early. */
  public RigTimeline onFinish(Runnable completion) {
    finished = completion;
    return this;
  }

  /** The timeline's clock, which does not run during a hold. */
  public int tick() {
    return clock;
  }

  /** Whether the clock stands at a hold that has not been met yet. */
  public boolean holding() {
    return holding != null && !stopped;
  }

  public boolean running() {
    return started && !stopped && !rig.closed();
  }

  /** Shows the parts and starts the clock; a second call does nothing. */
  public void start() {
    if (started || stopped) {
      return;
    }
    started = true;
    for (int index = 0; index < parts.size(); index++) {
      if (poses.get(index) instanceof Track track) {
        track.from = parts.get(index).transform();
      }
    }
    rig.reveal();
    measuredAt = AdaptApi.clock().millis();
    advance(0);
  }

  /** Stops the timeline and closes the rig. */
  public void cancel() {
    stopped = true;
    rig.close();
  }

  /**
   * Stops this timeline and starts {@code next}, whose tracks begin where the parts stand, so nothing snaps. On
   * another rig, this rig closes.
   */
  public void cancelInto(RigTimeline next) {
    if (next == this) {
      return;
    }
    stopped = true;
    if (next.rig != rig) {
      rig.close();
    }
    next.start();
  }

  /** The client ticks to ease {@code ticks} server ticks over when each took {@code tickMillis}: from 1 to 2 times. */
  static int stretch(int ticks, double tickMillis) {
    long ease = Math.round(ticks * tickMillis / 50D);
    return (int) Math.max(ticks, Math.min(2L * ticks, ease));
  }

  private void advance(int tick) {
    if (stopped) {
      return;
    }
    if (gone()) {
      cancel();
      return;
    }
    sinceMeasure += tick - clock;
    clock = tick;
    Runnable cue = cues.get(tick);
    if (cue != null) {
      cue.run();
      if (stopped) {
        return;
      }
    }
    if (tick > 0 && (tick % step == 0 || tick == length)) {
      long now = AdaptApi.clock().millis();
      eased = stretch(tick - posedAt, sinceMeasure <= 0 ? 50D : (now - measuredAt) / (double) sinceMeasure);
      measuredAt = now;
      sinceMeasure = 0;
      posedAt = tick;
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), poses.get(index).at(tick), eased);
      }
    }
    BooleanSupplier hold = holds.get(tick);
    if (hold != null && !hold.getAsBoolean()) {
      holding = hold;
      rig.later(step, this::poll);
      return;
    }
    next();
  }

  private void poll() {
    if (stopped) {
      return;
    }
    if (gone()) {
      cancel();
      return;
    }
    if (holding != null && !holding.getAsBoolean()) {
      rig.later(step, this::poll);
      return;
    }
    holding = null;
    measuredAt = AdaptApi.clock().millis();
    sinceMeasure = 0;
    next();
  }

  private void next() {
    if (clock >= length) {
      rig.later(eased + 1, this::finish);
      return;
    }
    int target = Math.min(length, ((clock / step) + 1) * step);
    Integer cue = cues.higherKey(clock);
    Integer hold = holds.higherKey(clock);
    if (cue != null && cue < target) {
      target = cue;
    }
    if (hold != null && hold < target) {
      target = hold;
    }
    int to = target;
    rig.later(to - clock, () -> advance(to));
  }

  private void finish() {
    if (stopped) {
      return;
    }
    stopped = true;
    rig.close();
    if (finished != null) {
      finished.run();
    }
  }

  private boolean gone() {
    WorldRef world = rig.anchor().world();
    if (rig.closed() || world == null || !world.isLoaded()) {
      return true;
    }
    if (followed != null && (!followed.isValid() || !world.equals(followed.world()))) {
      return true;
    }
    for (DisplayRef part : parts) {
      if (part.isValid()) {
        return false;
      }
    }
    return !parts.isEmpty();
  }

  /** Where a part stands at a tick of the timeline. */
  @FunctionalInterface
  public interface Pose {
    Transform at(int tick);

    /** {@code pose} of the share of the way through {@code length} ticks, held at 1 after. */
    static Pose share(int length, DoubleFunction<Transform> pose) {
      double ticks = Math.max(1, length);
      return (int tick) -> pose.apply(Math.min(1D, tick / ticks));
    }
  }

  /**
   * Keys for one part. Translation, scale and rotation each run through their own keys; between two keys of a kind
   * the value moves along the later key's {@link Ease}, and after the last key it stays. Before its first key a value
   * holds where the part stood when the timeline started.
   */
  public final class Track implements Pose {
    private final List<Key> moves = new ArrayList<>();
    private final List<Key> scales = new ArrayList<>();
    private final List<Key> turns = new ArrayList<>();
    private @Nullable Transform from;

    private Track() {
    }

    /** Moves the part to {@code to} by {@code tick}. */
    public Track move(int tick, Vec3 to, Ease ease) {
      return key(moves, tick, to, ease);
    }

    /** Sizes the part to {@code to} by {@code tick}. */
    public Track scale(int tick, Vec3 to, Ease ease) {
      return key(scales, tick, to, ease);
    }

    /** Turns the part to the left rotation {@code to} by {@code tick}, the short way round. */
    public Track turn(int tick, Quat to, Ease ease) {
      return key(turns, tick, to, ease);
    }

    /** Moves, sizes and turns the part to {@code to} by {@code tick}. */
    public Track pose(int tick, Transform to, Ease ease) {
      move(tick, to.translation(), ease);
      scale(tick, to.scale(), ease);
      return turn(tick, to.leftRotation(), ease);
    }

    @Override
    public Transform at(int tick) {
      Transform start = from == null ? Transform.IDENTITY : from;
      return new Transform((Vec3) sample(moves, start.translation(), tick), (Quat) sample(turns, start.leftRotation(), tick),
          (Vec3) sample(scales, start.scale(), tick), start.rightRotation());
    }

    private Track key(List<Key> keys, int tick, Object to, Ease ease) {
      keys.add(new Key(Math.max(0, tick), to, ease == null ? Ease.LINEAR : ease));
      keys.sort(Comparator.comparingInt(Key::tick));
      length(tick);
      return this;
    }
  }

  private static Object sample(List<Key> keys, Object start, int tick) {
    int fromTick = 0;
    Object value = start;
    for (Key key : keys) {
      if (tick < key.tick()) {
        double share = key.ease().apply((tick - fromTick) / (double) (key.tick() - fromTick));
        return value instanceof Quat turn ? slerp(turn, (Quat) key.value(), share)
            : ((Vec3) value).add(((Vec3) key.value()).subtract((Vec3) value).multiply(share));
      }
      fromTick = key.tick();
      value = key.value();
    }
    return value;
  }

  /** The rotation {@code share} of the short way from {@code a} to {@code b}; past 0 to 1 it carries on turning. */
  static Quat slerp(Quat a, Quat b, double share) {
    double dot = (a.x() * b.x()) + (a.y() * b.y()) + (a.z() * b.z()) + (a.w() * b.w());
    double sign = dot < 0D ? -1D : 1D;
    double cos = dot * sign;
    double fromA = 1D - share;
    double toB = share;
    if (cos < 0.9995D) {
      double angle = Math.acos(cos);
      double sin = Math.sin(angle);
      fromA = Math.sin(fromA * angle) / sin;
      toB = Math.sin(share * angle) / sin;
    }
    toB *= sign;
    double x = (fromA * a.x()) + (toB * b.x());
    double y = (fromA * a.y()) + (toB * b.y());
    double z = (fromA * a.z()) + (toB * b.z());
    double w = (fromA * a.w()) + (toB * b.w());
    double length = Math.sqrt((x * x) + (y * y) + (z * z) + (w * w));
    return new Quat((float) (x / length), (float) (y / length), (float) (z / length), (float) (w / length));
  }

  private record Key(int tick, Object value, Ease ease) {
  }
}
