package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** A local frame on the swimmer, catch or hull. Positive z follows the supplied current. */
enum SeaFoam {
    FLUKE(.078), DASH(.064), JET(.045), WIND(.053), PEARL(.083), HOOK(.041),
    PROW(.089), FIST(.036), MEND(.048), CATCH(.052), RIPPLE(.030),
    POD(.043), BARB(.035), PUNCH(.061), RAM(.086), SHARE(.050), EXIT(.062);

    private final double thickness;

    SeaFoam(double thickness) {
        this.thickness = thickness;
    }

    void draw(CueKit k, int slot, Vec3 at, Vec3 flow, double time, int tint) {
        Vec3 axis = flow.lengthSquared() > 1.0E-6 ? flow.normalize() : k.heading();
        Vec3 side = CueKit.side(axis);
        Vec3 up = side.cross(axis).normalize();
        double t = Math.clamp(time, 0, 1);
        double fade = Shells.ease((1 - t) * 2.5);
        Vec3[] points = new Vec3[15];
        double[] widths = new double[points.length];
        for (int i = 0; i < points.length; i++) {
            double u = i / (points.length - 1.0);
            Vec3 p = point(u, t);
            points[i] = side.multiply(p.x()).add(up.multiply(p.y())).add(axis.multiply(p.z()));
            widths[i] = .001 + thickness * Math.sin(Math.PI * u) * (1.2 - .6 * t);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, at, points, widths).tint(tint).alpha(.86 * fade));
    }

    Vec3 point(double u, double t) {
        double x = 2 * u - 1;
        double spread = Shells.ease(t * 1.7);
        double lift = Math.sin(Math.PI * t);
        return switch (this) {
            // Two flukes fold at the ankle, then snap down and part.
            case FLUKE -> new Vec3((.21 + .34 * spread) * x, (.19 - .45 * t) * (1 - x * x),
                    .24 + .7 * t + .24 * Math.abs(x) - .18 * x * x * x * x);
            // Water shears off one shoulder and rolls over the opposite hip.
            case DASH -> new Vec3(.39 * Math.sin(4.7 * u - t), .24 - .46 * u, (.65 + 1.18 * spread) * u);
            case JET -> new Vec3(.14 * Math.sin(8 * u - 5 * t) * u, -.32 * u * u + .18 * lift * u,
                    .2 + u * (.85 + 1.6 * spread));
            case WIND -> new Vec3(.44 * x, .12 * u + .54 * u * u * lift, .31 * Math.sin(4 * u + t) + t * .6);
            case PEARL -> new Vec3(.36 * Math.sin(3.8 * u) * (1 - t), .44 * lift * u,
                    -.93 * (1 - u) * (1 - t) + .22 * spread);
            case HOOK -> new Vec3((.09 + .24 * lift) * (1 - Math.cos(4.5 * u)),
                    .43 - .93 * u + .53 * Math.pow(u, 6), (t - .45) * u);
            case PROW -> new Vec3(x * (.25 + .57 * spread), .15 * x * x + .22 * u * lift,
                    .52 - .43 * Math.abs(x) - .28 * t);
            case FIST -> new Vec3(.16 * x + .07 * Math.sin(14 * u), .44 * u * u * lift - .15,
                    (.1 + .49 * spread) * u);
            case MEND -> new Vec3(.2 * Math.sin(4.6 * u + t), .57 * spread + .33 * x, .24 * u * (1 - t));
            case CATCH -> new Vec3(.36 * x * (1 - t), .28 * x * x - .13, .31 * (1 - x * x) * spread);
            // Low, broken shore line. Each successive wave passes the bobber on a different side.
            case RIPPLE -> new Vec3(x * (.21 + .69 * t), .025 + .017 * Math.sin(9 * u),
                    .11 + .84 * t - .21 * x * x + .08 * Math.sin(6.8 * u));
            // Breathing together, the pod rises in one shallow porpoising motion.
            case POD -> new Vec3(.65 * x * (.5 + spread), lift * (.23 + .27 * Math.cos(5 * u)), .15 * x * x);
            case BARB -> new Vec3(.11 * Math.sin(8 * u), .14 * x * x, (u - .55) * (.4 + spread) + .32 * t);
            case PUNCH -> new Vec3(.06 * x + .29 * u * lift, .29 * x, .31 * t - .28 * u * u);
            case RAM -> new Vec3(.62 * x * (.42 + spread), .1 * x + .22 * lift, .21 - .65 * x * x);
            case SHARE -> new Vec3(.15 * x, .41 * t + .24 * x, .25 * Math.sin(5.5 * u + t));
            case EXIT -> new Vec3(.45 * (1 - t) * Math.sin(4 * u), .54 * x * (1 - .88 * t), .28 * lift * x * x);
        };
    }
}
