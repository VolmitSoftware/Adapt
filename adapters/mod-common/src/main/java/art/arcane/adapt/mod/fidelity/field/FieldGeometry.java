package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.field.FieldSpec;

/** Containment of a point, given relative to the field centre, in each field shape. */
public final class FieldGeometry {
    private FieldGeometry() {
    }

    public static boolean contains(FieldSpec.Shape shape, double radius, double height, double dx, double dy,
                                   double dz) {
        if (radius <= 0.0D) {
            return false;
        }
        double horizontal = dx * dx + dz * dz;
        double r2 = radius * radius;
        return switch (shape) {
            case DOME -> dy >= 0.0D && horizontal + dy * dy <= r2;
            case SPHERE -> horizontal + dy * dy <= r2;
            case CYLINDER -> dy >= 0.0D && dy <= height && horizontal <= r2;
            case BOX -> dy >= 0.0D && dy <= height && Math.abs(dx) <= radius && Math.abs(dz) <= radius;
        };
    }

    /** Half extents of the box that bounds the shape: x and z, then the span below and above the centre. */
    public static double[] bounds(FieldSpec.Shape shape, double radius, double height) {
        return switch (shape) {
            case DOME -> new double[] {radius, 0.0D, radius};
            case SPHERE -> new double[] {radius, radius, radius};
            case CYLINDER, BOX -> new double[] {radius, 0.0D, Math.max(0.0D, height)};
        };
    }
}
