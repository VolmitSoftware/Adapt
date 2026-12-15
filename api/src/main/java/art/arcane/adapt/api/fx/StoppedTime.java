package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** Local poses for stopped time. Both display clients and mesh clients sample the same paths. */
@ApiStatus.Experimental
public enum StoppedTime {
  STASIS(18, 12, 12, "purpur_block"),
  FROZEN(25, 8, 10, "blue_ice");

  private final int parts;
  private final int lock;
  private final int release;
  private final Id material;

  StoppedTime(int parts, int lock, int release, String block) {
    this.parts = parts;
    this.lock = lock;
    this.release = release;
    this.material = Id.minecraft(block);
  }

  public int parts() { return parts; }
  public int lock() { return lock; }
  public int release() { return release; }
  public Id material() { return material; }

  public int tint(int i) {
    return this == STASIS ? (i % 3 == 0 ? 0xC292FF : 0xFFDDFA) : (i % 5 < 3 ? 0xCCFDFF : 0x6FD9FF);
  }

  public FxPiece shape(int i) {
    return this == STASIS ? FxPiece.FRAGMENT : FxPiece.SHARD;
  }

  public Transform pose(int i, double radius, double age, double released) {
    return this == STASIS ? petal(i, radius, age, released) : fissure(i, radius, age, released);
  }

  /** Six gusts of three petals, caught partway through a curl. The wind picks up where it left off. */
  public Vec3 drift(int i, double radius, double age, double released) {
    int gust = i / 3;
    int leaf = i % 3;
    double out = Ease.OUT_QUAD.apply((age - leaf) / (lock - 2));
    double free = Ease.LINEAR.apply(released / release);
    double turn = gust * 2.4 + 0.18 * Math.sin(gust * 5) + (gust % 2 == 0 ? 1 : -1)
        * (0.65 * (out - 1) + free * 0.53 - 0.093 * leaf);
    double height = 0.07 + (gust * 5 % 7) * 0.092 + 0.07 * Math.sin(leaf * 1.7 + gust);
    double reach = (Math.sqrt(1 - height * height) - leaf * 0.027) * (0.12 + 0.88 * out + free * 0.16);
    return new Vec3(reach * Math.cos(turn), height * out + free * (0.36 - 0.53 * free),
        reach * Math.sin(turn)).multiply(radius);
  }

  private Transform petal(int i, double radius, double age, double released) {
    double out = Ease.OUT_QUAD.apply((age - i % 3) / (lock - 2));
    double free = Ease.LINEAR.apply(released / release);
    double size = Math.min(1.4, radius / 3) * (0.01 + out * (1 - free * free)) / (1 + i % 3 * 0.64);
    Quat roll = Quat.axisAngle(0, 0, 1, (float) (i * 1.4 + out * 2.3 + free * 3.8));
    return new Transform(drift(i, radius, age, released),
        DisplayRig.multiply(Quat.axisAngle(0, 1, 0, (float) (i * 1.7 + free)), roll),
        new Vec3(0.145, 0.26, 0.055).multiply(size), Quat.IDENTITY);
  }

  /** Five uneven splits, each with a fork. Growth runs from the foot to the tips. Pieces fall independently. */
  private Transform fissure(int i, double radius, double age, double released) {
    int split = i / 5;
    int section = i % 5;
    double angle = split * 2.4 + 0.13 * Math.cos(split * 3);
    double hand = split % 2 == 0 ? 1 : -1;
    double height = 0.37 + (split * 3 % 5) * 0.105;
    double grow = Ease.LINEAR.apply((age - split % 3 - switch (section) {
      case 0 -> 0;
      case 1, 3 -> 2;
      default -> 4;
    }) / 2);
    double fall = Ease.LINEAR.apply((released - (i * 3 % 5)) / (release - 4));
    Vec3 root = seam(angle, 0, 0.01, hand);
    Vec3 knee = seam(angle, 0.11, height * 0.37, hand);
    Vec3 elbow = seam(angle, 0.045, height * 0.62, hand);
    Vec3 fork = seam(angle, 0.26, height * 0.49, hand);
    Vec3 from = switch (section) {
      case 0 -> root;
      case 2 -> elbow;
      case 4 -> fork;
      default -> knee;
    };
    Vec3 to = switch (section) {
      case 0 -> knee;
      case 1 -> elbow;
      case 2 -> seam(angle, 0.18, height, hand);
      case 3 -> fork;
      default -> seam(angle, 0.39, height * 0.48, hand);
    };
    Vec3 delta = to.subtract(from);
    Vec3 up = delta.normalize();
    Vec3 side = up.cross(new Vec3(Math.cos(angle), 0, Math.sin(angle))).normalize();
    Quat tilt = Quat.axisAngle(0, 0, 1, (float) (fall * hand * (section + 1) * 0.52));
    double size = 0.005 + 0.995 * grow * (1 - fall * fall);
    double width = Math.min(radius / 3, 1.5) * (section < 3 ? 0.085 : 0.043) * size;
    Vec3 at = from.add(delta.multiply(grow * 0.5)).multiply(radius)
        .add(fall * 0.14 * hand, -fall * fall * radius * 0.65, 0);
    return new Transform(at, DisplayRig.multiply(DisplayRig.basis(side, up, side.cross(up)), tilt),
        new Vec3(width, delta.length() * radius * size, width * 0.67), Quat.IDENTITY);
  }

  private static Vec3 seam(double angle, double bend, double y, double hand) {
    double reach = Math.sqrt(1 - y * y);
    double turn = angle + bend * hand;
    return new Vec3(Math.cos(turn) * reach, y, Math.sin(turn) * reach);
  }
}
