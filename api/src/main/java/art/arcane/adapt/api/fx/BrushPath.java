package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** Open strokes in a local frame. X runs across the gesture, Y lifts from its surface, Z trails behind. */
@ApiStatus.Experimental
public enum BrushPath {
  CUT(new Vec3(-0.92, 0, -0.32), new Vec3(-0.43, 0.08, 0.46),
      new Vec3(0.55, 0.21, 0.71), new Vec3(1.03, 0.36, -0.61)),
  FOAM(new Vec3(-1.03, 0, -0.38), new Vec3(-0.11, 0.65, 0.98),
      new Vec3(1.46, -0.17, 0.65), new Vec3(0.57, 0.12, -0.31)),
  WISP(new Vec3(-0.65, 0, 0.23), new Vec3(1.29, 0.32, -0.83),
      new Vec3(-0.99, 0.97, 0.72), new Vec3(0.19, 1.38, 0.06)),
  TEAR(new Vec3(0.13, -0.7, -0.16), new Vec3(-0.78, -0.13, 0.38),
      new Vec3(0.67, 0.38, 0.06), new Vec3(-0.21, 1.14, -0.13));

  private final Vec3 a;
  private final Vec3 b;
  private final Vec3 c;
  private final Vec3 d;

  BrushPath(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
    this.a = a;
    this.b = b;
    this.c = c;
    this.d = d;
  }

  public Vec3 at(double t) {
    double u = 1 - t;
    return a.multiply(u * u * u).add(b.multiply(3 * t * u * u))
        .add(c.multiply(3 * t * t * u)).add(d.multiply(t * t * t));
  }
}
