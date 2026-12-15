package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Nether ash, torn seams and short glints of hot metal in the plane of the impact. */
enum CinderMarks {
    DEFLECT(.085), SCAR(.032), TEAR(.127), LIP(.046), STRIDER(.109),
    SHELTER(.086), HARVEST(.057), DRAIN(.050), FISSURE(.029), SPLINTER(.036),
    CHANGE(.028), DARN(.038), TEMPER(.063);

    private final double width;

    CinderMarks(double width) {
        this.width = width;
    }

    void draw(CueKit k, int slot, Vec3 at, Vec3 normal, double phase, int tint) {
        if (phase < 0 || phase >= 1) {
            return;
        }
        Vec3 forward = normal.lengthSquared() > 1e-6 ? normal.normalize() : k.heading();
        Vec3 side = CueKit.side(forward);
        Vec3 up = side.cross(forward);
        Vec3[] points = new Vec3[17];
        double[] widths = new double[points.length];
        for (int i = 0; i < points.length; i++) {
            double u = i / 16.0;
            Vec3 point = path(u, phase);
            points[i] = side.multiply(point.x()).add(up.multiply(point.y())).add(forward.multiply(point.z()));
            widths[i] = .001 + width * Math.sin(u * Math.PI) * (1.19 - .72 * u);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, at, points, widths).tint(tint)
                .alpha(.9 * Shells.ease((1 - phase) * 2.3)));
    }

    Vec3 path(double u, double t) {
        double x = u * 2 - 1;
        double pull = Shells.ease(2.4 * t);
        double swell = Math.sin(Math.PI * t);
        double bow = 1 - x * x;
        return switch (this) {
            // The fabric dimples at the point of contact. One white nick peels off the corner.
            case DEFLECT -> new Vec3(x * (.3 + .54 * pull), .26 * x + .14 * bow, -.42 * x * x - .24 * bow * swell);
            case SCAR -> new Vec3(u * .51 * pull, -.24 * u + .33 * t, .11 * u * swell);
            case TEAR -> new Vec3(.19 * x + (.43 + .08 * Math.sin(12 * u)) * swell * bow, x * .91, .16 * x * x);
            case LIP -> new Vec3(.19 * x - .25 * swell * bow, x * .91, -.19 * swell * bow + .16 * x * x);
            // Strider legs push the lower edges aside first.
            case STRIDER -> new Vec3(x * (.27 + .72 * swell), .88 - 1.61 * Math.abs(x * x * x) + .22 * x,
                    .33 * t - .47 * u * x);
            case SHELTER -> new Vec3(.46 * Math.sin(4.1 * u + t), 1.18 * u * pull - .39, .55 * bow);
            case HARVEST -> new Vec3(.16 * Math.sin(7 * u - 4 * t) * (1 - u), .23 * x + 1.16 * t * u, .12 * u);
            case DRAIN -> new Vec3(.49 * x * (1 - t), .23 * Math.abs(x) + .42 * t, .23 * bow);
            case FISSURE -> new Vec3(.15 * x + .08 * Math.sin(13 * u), .39 * x * (.32 + pull), .18 + .09 * u);
            case SPLINTER -> new Vec3(-.12 - .48 * t * u, .47 * u - .28 * t * t, .23 * x);
            case CHANGE -> new Vec3(.25 * x, .27 * swell * u - .31 * t * t, -.14 * x * t);
            case DARN -> new Vec3(.27 * x * (1 - t), .09 * Math.sin(15 * u) * (1 - t) + .14 * t, .08 * u);
            case TEMPER -> new Vec3(.19 * x, -.37 + .7 * t + .12 * x, .07 - .09 * x * x);
        };
    }
}
