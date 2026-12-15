package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** Opposing pairs of ribs take root, push through the blood wave and draw back down at the last beat. */
@ApiStatus.Experimental
public final class BloodRibs {
  public static final int COUNT = 10;

  private BloodRibs() {}

  public static Transform pose(int index, double range, double tick) {
    double angle = (index / 2) * Math.PI * 0.4D + (index % 2 == 0 ? 0 : Math.PI);
    double growth = Ease.OUT_CUBIC.apply((tick - index / 2) / 7D);
    double height = growth * (1 - Ease.IN_QUAD.apply((tick - 13) / 8D));
    double reach = range * (0.25D + 0.65D * height);
    double length = Math.max(0.01D, Math.min(3D, range * (0.36D + 0.06D * (index % 3))) * height);
    Vec3 radial = new Vec3(Math.cos(angle), 0, Math.sin(angle));
    Vec3 side = radial.cross(Vec3.UP);
    Vec3 up = Vec3.UP.add(radial.multiply(0.6D - 1.1D * growth)).normalize();
    Vec3 root = radial.multiply(reach).add(0, -Math.min(0.85D, range * 0.3D), 0);
    return new Transform(root.add(up.multiply(length * 0.5D)), DisplayRig.basis(side, up, side.cross(up)),
        new Vec3(length * 0.17D, length, length * 0.12D), Quat.IDENTITY);
  }
}
