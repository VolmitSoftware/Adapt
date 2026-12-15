package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** The broken escapement of a Time Bomb. All distances are measured from the field anchor. */
@ApiStatus.Experimental
public final class TemporalFragments {
  public static final int LOCK = 8;
  public static final int RELEASE = 10;
  // Broken brass teeth jam in uneven groups along the outside of the blast.
  private static final double[] BEARINGS = {.04, .22, .92, 1.43, 1.54, 2.36, 2.89, 3.12, 3.91, 4.71, 5.33, 5.52};
  public static final int HOURS = BEARINGS.length;
  public static final int PARTS = HOURS + 2 + 14;
  private static final Id BRASS = Id.minecraft("gold_block");
  private static final Id SAND = Id.minecraft("smooth_sandstone");
  private static final Id AMBER = Id.minecraft("honey_block");

  private TemporalFragments() {}

  public static FxPiece shape(int index) {
    if (index < HOURS) {
      return FxPiece.PLATE;
    }
    if (index < HOURS + 2) {
      return FxPiece.STRUT;
    }
    return index % 3 == 0 ? FxPiece.SHARD : FxPiece.FRAGMENT;
  }

  public static Id material(int index) {
    return index < HOURS + 2 ? BRASS : index % 3 == 0 ? AMBER : SAND;
  }

  public static int tint(int index) {
    return index < HOURS + 2 ? 0xFFBD49 : index % 3 == 0 ? 0xF28A2C : 0xFFE6AD;
  }

  /** At lock the two hands jam and grains stop partway up their parabolas. Release resumes the same paths. */
  public static Transform pose(int index, double radius, double age, double release) {
    double flight = Ease.LINEAR.apply((age - 2) / (LOCK - 2));
    double out = Ease.OUT_QUAD.apply(flight);
    double free = Ease.LINEAR.apply(release / RELEASE);
    double size = (0.12D + 0.88D * out) * (1 - 0.99D * Ease.SMOOTH.apply((free - 0.45D) / 0.55D));
    double width = Math.min(1.4D, radius / 5);
    if (index < HOURS) {
      double angle = BEARINGS[index] + .25D * (1 - out) + .4D * free;
      double height = .055D + .043D * (index * 3 % 7);
      double reach = Math.sqrt(1 - height * height) * (.926D + .014D * (index * 7 % 5));
      Vec3 at = radial(angle, reach * out, height * flight - .52D * free * free).multiply(radius);
      Quat tilt = Quat.axisAngle(0, 0, 1, (float) (height * 2 + 1.7D * free));
      Vec3 scale = new Vec3(width * (.27D + .09D * (index % 4)), width * .071D, width * .14D);
      return new Transform(at, DisplayRig.multiply(yaw(angle), tilt), scale.multiply(size), Quat.IDENTITY);
    }
    if (index < HOURS + 2) {
      boolean minute = index == HOURS;
      double angle = (minute ? 1.2D : -1.8D) - (minute ? 1.6D : .3D) * (1 - flight - free * free);
      double length = width * (minute ? .93D : .54D);
      Vec3 at = radial(angle, minute ? .37D : .51D, (minute ? .53D : .28D) - .87D * free * free);
      Quat along = DisplayRig.multiply(yaw(angle), Quat.axisAngle(0, 0, 1, (float) (-1.1D + free)));
      return new Transform(at.multiply(radius * out), along, new Vec3(width * .065D, length, width * (minute ? .1D : .16D))
          .multiply(size), Quat.IDENTITY);
    }
    int grain = index - HOURS - 2;
    double angle = grain * 2.399963229728653D;
    double speed = 0.41D + (grain * 7 % 13) * 0.034D;
    double rise = 0.18D + (grain * 5 % 11) * 0.048D;
    double time = flight + free * 0.56D;
    double height = rise * time * (1.8D - 0.8D * time) - 0.64D * free * free;
    Vec3 at = radial(angle, speed * time, height).multiply(radius);
    double chip = width * (0.17D + 0.075D * (grain % 4));
    Quat spin = Quat.axisAngle(0.3F, 0.7F, -0.5F, (float) (angle + time * 2.6D));
    return new Transform(at, spin, new Vec3(chip, chip * (grain % 3 == 1 ? 2.4D : 1.2D), chip * 0.72D)
        .multiply(size), Quat.IDENTITY);
  }

  /** A keystone growing out through one of the eight triangular gaps between Stasis panels. */
  public static Transform crystal(int index, double radius) {
    Vec3 normal = new Vec3((index & 1) == 0 ? -1 : 1, (index & 2) == 0 ? -1 : 1, (index & 4) == 0 ? -1 : 1).normalize();
    Vec3 side = normal.cross(Vec3.UP).normalize();
    double height = Math.min(1.2D, radius * 0.26D);
    return new Transform(normal.multiply(radius * 0.97D + height * 0.25D),
        DisplayRig.basis(side, normal, side.cross(normal)), new Vec3(height * 0.6D, height, height * 0.6D), Quat.IDENTITY);
  }

  private static Vec3 radial(double angle, double reach, double y) {
    return new Vec3(Math.cos(angle) * reach, y, Math.sin(angle) * reach);
  }

  private static Quat yaw(double angle) {
    return Quat.axisAngle(0, 1, 0, (float) -angle);
  }
}
