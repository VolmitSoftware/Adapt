package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The pack and plain tiers of a held area's volume, for viewers whose client draws no field look: a baked shell sized
 * to the field that fades in through the model's weaker copies and out over its last ticks, and a particle fill spread
 * over the floor instead of a ring.
 */
public final class FieldVolumeRig {
  public static final int FADE_IN = 6;
  public static final int FADE_OUT = 10;
  private static final double REACH = 48D;
  private static final int TURN_TICKS = 10;
  private static final double TURN = Math.toRadians(4D);
  private static final double FLOOR_LIFT = 0.06D;

  private FieldVolumeRig() {
  }

  /**
   * The pack shell of a field at {@code center} (its foot for a dome or cylinder, its middle for a sphere) for
   * {@code ticks}: {@code shell}, one of the baked shells such as {@code PackLook.sized(VEIL_SMALL, VEIL, VEIL_LARGE, r)},
   * tinted {@code tint}, with {@code floor} (a ring look, or null) laid flat on the ground under it. The scene is
   * returned for accents; null when no pack viewer is near or {@code ticks} is not positive.
   */
  public static @Nullable PackScene pack(ContentComponent owner, Loc center, FxKind kind, @Nullable PlayerRef cause,
                                         PackLook shell, @Nullable PackLook floor, @Nullable Rgb tint,
                                         FieldSpec.Shape shape, double radius, double height, int ticks) {
    if (ticks <= 0 || !PackScene.viewerNear(center, REACH)) {
      return null;
    }
    PackScene scene = PackScene.open(owner, center, REACH, ticks + 20, kind, cause, 0.9D);
    if (scene == null) {
      return null;
    }
    scene.part(shell, tint, Vec3.ZERO, shellSize(shape, radius, height), Quat.IDENTITY, TURN);
    if (floor != null) {
      scene.part(floor, tint, floorCentre(shape, radius), new Vec3(radius, radius, radius), Quat.IDENTITY, 0D);
    }
    for (int index = 0; index < scene.parts(); index++) {
      scene.fade(index, PackLook.FADES);
    }
    scene.start(FADE_IN, TURN_TICKS);
    for (int step = PackLook.FADES - 1; step >= 0; step--) {
      int fade = step;
      scene.later(2 + (FADE_IN * (PackLook.FADES - step)) / PackLook.FADES, () -> {
        for (int index = 0; index < scene.parts(); index++) {
          scene.fade(index, fade);
        }
      });
    }
    scene.later(Math.max(2 + FADE_IN, ticks - FADE_OUT), () -> scene.end(FADE_OUT, 0.92D));
    return scene;
  }

  /** Blocks the shell spans per axis: a ball for a sphere or dome, as tall as the field for a cylinder or box. */
  static Vec3 shellSize(FieldSpec.Shape shape, double radius, double height) {
    return switch (shape) {
      case SPHERE, DOME -> new Vec3(radius, radius, radius);
      case CYLINDER, BOX -> new Vec3(radius, Math.max(0.1D, height), radius);
    };
  }

  /** Where the floor ring sits from the anchor: on the ground at the foot, or at the bottom of a sphere. */
  static Vec3 floorCentre(FieldSpec.Shape shape, double radius) {
    return new Vec3(0D, shape == FieldSpec.Shape.SPHERE ? FLOOR_LIFT - radius : FLOOR_LIFT, 0D);
  }

  /**
   * {@code count} single {@code particle}s spread evenly over the floor disc of {@code radius} round the emitter's
   * anchor (put it on the ground at the field's foot), between 0.1 and {@code rise} blocks up. Draws only through
   * {@code emitter}, so it is safe in a cue fallback.
   */
  public static void fill(FxEmitter emitter, ParticleSpec particle, double radius, double rise, int count) {
    for (Vec3 point : fillPoints(radius, rise, count, ThreadLocalRandom.current())) {
      emitter.particle(particle, 1, point.x(), point.y(), point.z(), 0D, 0D);
    }
  }

  static List<Vec3> fillPoints(double radius, double rise, int count, Random random) {
    List<Vec3> points = new ArrayList<>(Math.max(0, count));
    double top = Math.max(0.1D, rise);
    for (int index = 0; index < count; index++) {
      double reach = radius * Math.sqrt(random.nextDouble());
      double angle = random.nextDouble() * Math.PI * 2D;
      double up = 0.1D + (top - 0.1D) * random.nextDouble();
      points.add(new Vec3(Math.cos(angle) * reach, up, Math.sin(angle) * reach));
    }
    return points;
  }
}
