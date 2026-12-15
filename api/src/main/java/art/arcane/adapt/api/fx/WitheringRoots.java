package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/** Withering Hour counts down by losing one hooked root at a time. Distances are in field radii. */
@ApiStatus.Experimental
public record WitheringRoots(Vec3 foot, Vec3 elbow, Vec3 thorn) {
  public static final List<WitheringRoots> HOURS = List.of(
      root(17, .94, .78, .64, .51, .56, -.09),
      root(41, .86, .89, .39, .69, .51, .11),
      root(79, .97, .66, .53, .49, .65, .08),
      root(108, .88, .73, .42, .62, .72, -.13),
      root(132, .96, .85, .51, .46, .48, .09),
      root(171, .83, .63, .45, .59, .74, -.06),
      root(193, .92, .82, .61, .67, .68, .12),
      root(222, .89, .91, .42, .65, .39, -.08),
      root(260, .95, .71, .48, .54, .69, -.10),
      root(284, .82, .78, .54, .51, .49, .15),
      root(312, .97, .68, .39, .61, .62, -.09),
      root(349, .90, .81, .56, .43, .73, .07));

  private static WitheringRoots root(double degrees, double base, double reach, double rise,
                                     double tip, double height, double lean) {
    double angle = Math.toRadians(degrees);
    Vec3 out = new Vec3(Math.cos(angle), 0, Math.sin(angle));
    Vec3 side = new Vec3(-out.z(), 0, out.x()).multiply(lean);
    return new WitheringRoots(out.multiply(base).add(0, 0.04, 0), out.multiply(reach).add(side).add(0, rise, 0),
        out.multiply(tip).subtract(side.multiply(0.35)).add(0, height, 0));
  }
}
