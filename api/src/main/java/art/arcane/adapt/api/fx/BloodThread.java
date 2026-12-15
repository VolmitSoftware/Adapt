package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** A share of the hit snakes out, draws taut, then slips into the recipient. All points are local to the hit. */
@ApiStatus.Experimental
public record BloodThread(Vec3 span, int index, double damage) {
  public static final int TICKS = 12;
  public static final int SEGMENTS = 4;

  public double width(double tick) {
    double pulse = Ease.OUT_QUAD.apply(tick / 3) * (1 - Ease.IN_QUAD.apply((tick - 6) / 5));
    return (.042 + Math.max(0, Math.min(damage, 10)) * .004) * pulse;
  }

  public Vec3 point(double u, double tick) {
    double head = .08 + .92 * Ease.OUT_QUAD.apply((tick - index % 3) / 4);
    double tail = Ease.IN_OUT_QUAD.apply((tick - 5) / 6);
    double t = tail + (head - tail) * u;
    double curl = 4 * t * (1 - t) * Math.min(1, span.length() * .55);
    double side = (index % 2 == 0 ? 1 : -1) * curl;
    Vec3 across = new Vec3(-span.z(), 0, span.x());
    Vec3 axis = across.lengthSquared() < .0001 ? new Vec3(1, 0, 0) : across.normalize();
    double wave = Math.sin(7 * t - .7 * tick + index);
    return span.multiply(t).add(axis.multiply(side * (.23 + .24 * wave)))
        .add(0, curl * (.26 * wave - .31 + .07 * (index % 3)), 0);
  }

  /** Four short pieces follow the same moving knots on plain and resource-pack clients. */
  public Transform segment(int part, double tick) {
    Vec3 from = point((double) part / SEGMENTS, tick);
    Vec3 to = point((double) (part + 1) / SEGMENTS, tick);
    Vec3 delta = to.subtract(from);
    double length = delta.length();
    Vec3 up = length < .0001 ? Vec3.UP : delta.normalize();
    Vec3 side = (Math.abs(up.y()) > .99 ? new Vec3(1, 0, 0) : Vec3.UP).cross(up).normalize();
    double size = Math.max(.001, width(tick) * (1 - .12 * part));
    return new Transform(from.add(to).multiply(.5), DisplayRig.basis(side, up, side.cross(up)),
        new Vec3(size, Math.max(.001, length + size * .4), size), Quat.IDENTITY);
  }
}
