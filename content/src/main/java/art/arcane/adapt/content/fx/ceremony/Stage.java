package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * One running masterwork ceremony: display parts on a {@link DisplayRig} at the spot the player stood, seen by every
 * player near, posed on a fixed timeline of three beats: the gather from tick 0,
 * the strike at {@link #STRIKE} and the bloom that has faded by {@link #LENGTH}, when the rig closes. Parts are never
 * saved, so nothing outlives the rig.
 */
public final class Stage {
  /** The tick of the strike, the second beat. */
  public static final int STRIKE = 17;
  /** The tick the bloom has faded and every part is removed. */
  public static final int LENGTH = 56;
  /** Parts one ceremony may spawn, the cap of a {@link DisplayRig}. */
  public static final int MAX_PARTS = 48;
  /** A part's size when it is not there yet or no longer. */
  public static final double GONE = 0.001D;
  static final double REACH = 48D;
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);

  private final Skill<?> skill;
  private final PlayerRef player;
  private final DisplayRig rig;
  private final Quat facing;

  private Stage(Skill<?> skill, PlayerRef player, DisplayRig rig, float yaw) {
    this.skill = skill;
    this.player = player;
    this.rig = rig;
    this.facing = Quat.axisAngle(0F, 1F, 0F, (float) Math.toRadians(-yaw));
  }

  /**
   * A stage at {@code at}, the player's feet, for players within reach; null when the effect is off for the player,
   * the server draws no displays, or too many rigs are live.
   */
  static @Nullable Stage open(Skill<?> skill, PlayerRef player, Loc at) {
    DisplayRig rig = DisplayRig.open(skill, at, REACH, LENGTH + 20, FxKind.AESTHETIC, player,
        (PlayerRef viewer) -> true);
    return rig == null ? null : new Stage(skill, player, rig, at.yaw());
  }

  public Skill<?> skill() {
    return skill;
  }

  public PlayerRef player() {
    return player;
  }

  public Loc anchor() {
    return rig.anchor();
  }

  /** {@code local}, given with +z ahead of the player and +x to their left, turned to the way the player faced. */
  public Vec3 ahead(Vec3 local) {
    return DisplayRig.rotate(facing, local);
  }

  /** A block part, lit, at {@code pose} given in the player's frame (see {@link #ahead}). */
  public @Nullable DisplayRef block(Id block, Transform pose) {
    return rig.block(block, turned(pose), LIT);
  }

  /** An item part, lit, at {@code pose} given in the player's frame (see {@link #ahead}). */
  public @Nullable DisplayRef item(Id item, Transform pose) {
    ItemRef shown = AdaptApi.platform().host().items().create(item, 1);
    if (shown == null || shown.isEmpty()) {
      return null;
    }
    return rig.item(shown, turned(pose), Billboard.FIXED, LIT);
  }

  /** {@code pose}, given in the player's frame, in the world's. */
  Transform turned(Transform pose) {
    return new Transform(ahead(pose.translation()), DisplayRig.multiply(facing, pose.leftRotation()), pose.scale(),
        pose.rightRotation());
  }

  /** Moves {@code part} to {@code pose} in the player's frame, eased over {@code ticks}; nothing for a missing part. */
  public void pose(@Nullable DisplayRef part, Transform pose, int ticks) {
    if (part != null) {
      rig.pose(part, turned(pose), ticks);
    }
  }

  /**
   * Poses {@code part} every {@code step} ticks from {@code from} until {@code to}, each move easing over the step
   * toward where {@code pose} puts it at the step's end.
   */
  public void track(@Nullable DisplayRef part, int from, int to, int step, IntFunction<Transform> pose) {
    if (part == null) {
      return;
    }
    int stride = Math.max(1, step);
    for (int tick = from; tick < to; tick += stride) {
      int end = Math.min(to, tick + stride);
      int ease = end - tick;
      at(tick, () -> rig.pose(part, turned(pose.apply(end)), ease));
    }
  }

  /** Runs {@code task} at {@code tick} of the timeline, unless the ceremony ended first; at once for tick 0. */
  public void at(int tick, Runnable task) {
    if (tick <= 0) {
      if (!rig.closed()) {
        task.run();
      }
      return;
    }
    rig.later(Math.min(LENGTH, tick), task);
  }

  /** A short accent at the anchor at {@code tick}: one sound layer or a few particles, never the effect itself. */
  public void accent(int tick, Consumer<FxEmitter> accent) {
    at(tick, () -> accent.accept(Fx.now(skill, rig.anchor(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)));
  }

  /** Shows every part to players who came in reach since the last reveal. */
  void reveal() {
    rig.reveal();
  }

  /** Removes every part now; the timeline's later steps then do nothing. */
  public void end() {
    rig.close();
  }

  public boolean ended() {
    return rig.closed();
  }

  /** The pose of a block part centred at {@code centre}, {@code size} large per axis and turned by {@code turn}. */
  public static Transform cube(Vec3 centre, Vec3 size, Quat turn) {
    return DisplayRig.pinned(centre, turn, size, CENTRE);
  }

  /** The pose of an item part centred at {@code centre}, {@code size} large and turned by {@code turn}. */
  public static Transform held(Vec3 centre, double size, Quat turn) {
    return new Transform(centre, turn, new Vec3(size, size, size), Quat.IDENTITY);
  }

  /** {@code value} eased in and out over 0 to 1. */
  public static double ease(double value) {
    double clamped = Math.max(0D, Math.min(1D, value));
    return clamped * clamped * (3D - (2D * clamped));
  }

  /** How far {@code tick} is through {@code from} to {@code to}, clamped to 0 to 1. */
  public static double span(int tick, int from, int to) {
    return to <= from ? 1D : Math.max(0D, Math.min(1D, (double) (tick - from) / (to - from)));
  }

  /** A turn of {@code radians} about the upright axis. */
  public static Quat yaw(double radians) {
    return Quat.axisAngle(0F, 1F, 0F, (float) radians);
  }

  /** The point on a level circle of {@code radius} at {@code angle}, {@code height} up. */
  public static Vec3 round(double radius, double angle, double height) {
    return new Vec3(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
  }
}
