package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** Four hinged copper braces fold onto the golem. Each plate follows the end of its own strut. */
@ApiStatus.Experimental
public final class AnimusAssembly {
  public static final int PARTS = 9;
  public static final int CORE = PARTS - 1;

  private AnimusAssembly() {}

  public static FxPiece shape(int part) {
    return part == CORE ? FxPiece.SHARD : part % 2 == 0 ? FxPiece.STRUT : FxPiece.PLATE;
  }

  public static int tint(int part) {
    return part == CORE ? 0x95FFED : part % 2 == 0 ? 0xA76448 : 0xF0AA70;
  }

  /** All offsets are measured from the feet, using the golem's current height including any scale tween. */
  public static Transform pose(int part, double height, double progress, double visibility, double recoil) {
    double h = Math.max(0.55D, height);
    double size = Math.max(0.01D, visibility) * Math.min(1.8D, h);
    Vec3 chest = new Vec3(0, height * 0.55D, 0);
    if (part == CORE) {
      double gem = size * (0.09D + 0.14D * progress);
      return new Transform(chest.add(0, h * 0.55D * (1 - progress), 0), Quat.IDENTITY,
          new Vec3(gem, gem * 1.5D, gem), Quat.IDENTITY);
    }
    int arm = part / 2;
    double angle = Math.PI * (0.25D + 0.5D * arm);
    Vec3 out = new Vec3(Math.cos(angle), 0, Math.sin(angle));
    Vec3 side = new Vec3(-out.z(), 0, out.x());
    double swing = Ease.OUT_BACK.apply((progress - arm * 0.09D) / 0.59D);
    double lean = 1.16D - swing * 1.36D + recoil * 0.85D;
    Vec3 along = Vec3.UP.multiply(Math.cos(lean)).add(out.multiply(Math.sin(lean)));
    Vec3 hinge = chest.add(out.multiply(h * (0.66D - 0.31D * swing + 0.4D * recoil)))
        .add(0, h * (-0.18D + 0.1D * swing - recoil * 0.28D), 0);
    double length = 0.32D * size;
    if (part % 2 == 0) {
      return new Transform(hinge.add(along.multiply(length * 0.5D)), DisplayRig.basis(side, along, side.cross(along)),
          new Vec3(size * 0.08D, length, size * 0.08D), Quat.IDENTITY);
    }
    return new Transform(hinge.add(along.multiply(length)), DisplayRig.basis(side, Vec3.UP, side.cross(Vec3.UP)),
        new Vec3(size * 0.23D, size * 0.16D, size * 0.07D), Quat.IDENTITY);
  }
}
