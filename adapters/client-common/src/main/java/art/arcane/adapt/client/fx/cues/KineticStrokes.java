package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Local x crosses the path of travel. Local z runs along it. Widths are in blocks. */
enum KineticStrokes {
    PAW_PUSH(2, 2, 6, .054), PAW_SLIDE(3, 1, 6, .039), DUG_IN(2, 1, 7, .072),
    HOOF_KICK(2, 1, 6, .079),
    LEAF_SPRING(2, 0, 8, .085), BUCKLE(3, 1, 6, .09), IRON_HEEL(2, 1, 11, .07),
    FALL(1, 0, 10, .11), PUNCTURE(2, 1, 7, .044), TRACK(3, 1, 8, .045),
    STANDARD(1, 0, 12, .09), PIN(2, 2, 10, .038), INK(1, 0, 16, .2),
    SAND(3, 2, 6, .1), FURROW(3, 1, 9, .062), SCALD(2, 2, 7, .105),
    UNDERTOW(2, 1, 9, .11), BREAKER(3, 1, 7, .067), MARROW(3, 1, 6, .065),
    FLETCHING(3, 1, 8, .05), SHARD(2, 1, 6, .043), PLATE(1, 0, 6, .12),
    INGRESS(1, 0, 7, .13), EGRESS(2, 1, 6, .075), FAULT(1, 0, 6, .064);

    final int strands;
    final int stagger;
    final int life;
    private final double width;

    KineticStrokes(int strands, int stagger, int life, double width) {
        this.strands = strands;
        this.stagger = stagger;
        this.life = life;
        this.width = width;
    }

    void draw(CueKit k, Vec3 at, double scale, int tint) {
        draw(k, at, k.heading(), scale, tint, 0);
    }

    void draw(CueKit k, Vec3 at, Vec3 aim, double scale, int tint, int start) {
        Vec3 flat = CueKit.flat(aim);
        Vec3 forward = flat.lengthSquared() > 1.0E-6 ? flat.normalize() : k.heading();
        Vec3 side = CueKit.side(forward);
        double reach = Math.clamp(scale, .12, 6);
        for (int n = 0; n < strands; n++) {
            int age = k.age() - start - stagger * n;
            if (age < 0 || age >= life) {
                continue;
            }
            double t = (age + 1.0) / life;
            Vec3[] points = new Vec3[13];
            double[] widths = new double[points.length];
            for (int i = 0; i < points.length; i++) {
                double u = i / 12.0;
                Vec3 p = point(n, u, t);
                points[i] = side.multiply(p.x()).add(forward.multiply(p.z())).add(0, p.y(), 0).multiply(reach);
                widths[i] = .001 + width * Math.sin(Math.PI * u) * (1.25 - .74 * t) * (1 - .12 * n);
            }
            k.mesh(4 + (this == EGRESS ? 1 : 0) + n, WorldMeshes.ribbon(MeshArt.BAND, at, points, widths).tint(tint).alpha(.88 * MeshArt.fade(age, life)));
        }
    }

    Vec3 point(int n, double u, double t) {
        double x = 2 * u - 1;
        double bow = 1 - x * x;
        double side = n == 0 ? -1 : 1;
        double lift = 4 * t * (1 - t);
        double spring = t < .25 ? .55 - 2 * t : .05 + Math.sin((t - .25) * 3.6);
        double run = t * (2 - t);
        double wave = Math.sin(6 * u - 4 * t);
        return switch (this) {
            // Hind paws kick back one after the other. On landing the toes skid forward and catch.
            case PAW_PUSH -> new Vec3(side * (.14 + .06 * bow), .06 + .58 * run * u * u, -.45 + u * .61 - .24 * n);
            case PAW_SLIDE -> new Vec3((n - 1) * .088 + .04 * u * u, .044 + .07 * u * lift, .33 * run - (.42 - .05 * n) * u);
            case DUG_IN -> new Vec3(side * (.24 + .06 * u), .04 + .21 * Math.pow(u, 4) * lift, .14 - u * (.16 + .33 * run));
            // Each hind hoof drags a short furrow, then flicks a curl of loose soil behind it.
            case HOOF_KICK -> new Vec3(side * (.29 + .13 * u * u + .025 * wave),
                    .035 + (.32 + .09 * n) * lift * u * u, -.32 - .13 * n - (.21 + .58 * run) * u + .24 * Math.pow(u, 5));
            // A bent pair of leaf springs kicks open. On impact the plates crease outward under the load.
            case LEAF_SPRING -> new Vec3(.48 * x, .09 + spring * (.8 - .52 * bow) * (1 - .29 * n), .23 * side + .16 * bow * run);
            case BUCKLE -> new Vec3((n - 1) * (.18 + .5 * run) + .14 * Math.abs(x + .2), .06 + .36 * lift * (1 - Math.abs(x)), .54 * x + .1 * n);
            case IRON_HEEL -> new Vec3(side * (.22 + .12 * Math.abs(x)), .035 + .57 * u * (1 - run), .32 * x - .09 * n);
            case FALL -> new Vec3(.32 * wave * (1 - t), .12 + (2.46 - .81 * u) * (1 - run), .15 * x + .26 * bow);
            case PUNCTURE -> new Vec3(.36 * side * (1 - u), .06 + (1 - run) * (.85 + .55 * u), -.35 * u * u);
            case TRACK -> new Vec3(.12 * (n - 1) + .15 * u - .12 * bow, .44 * (1 - u * run) - .22 * run, -.26 - .08 * bow);
            case STANDARD -> new Vec3(.32 * wave * u, .14 + (1.25 + .32 * u) * run - .65 * u, -.84 * u * run);
            // Two amber barbs catch a single instant, then sag in place.
            case PIN -> new Vec3(side * (.44 - .4 * run + .09 * u), .34 * x - .13 * t * t, .19 * bow - .28);
            case INK -> new Vec3(.46 * x * (1 - .85 * t), .05 + .13 * u * lift, .43 * bow + .21 * t * wave);
            case SAND -> new Vec3((n - 1) * (.92 - .64 * run) + .15 * x, .06 + .32 * lift * bow, x * (.64 - .23 * t));
            case FURROW -> new Vec3((n - 1) * u * run + .08 * wave, .035 + .08 * bow * lift, (.18 + .74 * run) * u - .28 * n);
            case SCALD -> new Vec3(side * u * run, .04 + .14 * lift * Math.abs(wave) * u, .27 * bow - .11 * n);
            case UNDERTOW -> new Vec3(side * (.08 + u * run), .25 * bow * lift - .12 * u, .18 * wave + .22 * n);
            case BREAKER -> new Vec3((n - 1) * (.22 + .42 * u), .08 + lift * (.46 * bow + .18 * u), .39 * u * run - .21 * n);
            case MARROW -> new Vec3((n - 1) * (.24 + .36 * run) + .12 * bow, .04 + .28 * lift * (1 - Math.abs(x + .1)), .34 * x + .2 * n);
            case FLETCHING -> new Vec3((n - 1) * (.22 + .41 * run) * u, .05 + .19 * u * lift, u * run * (1 - .11 * n));
            case SHARD -> new Vec3(side * .16 * u, side * .14 * u * u + .07 * lift, .46 * run + .36 * u);
            case PLATE -> new Vec3(.26 * x, .15 * Math.abs(x) + .29 * lift, -.38 + .59 * run + .17 * bow);
            case INGRESS -> new Vec3(.58 * x * (1 - .91 * run), .64 * bow, .27 * wave);
            case EGRESS -> new Vec3(side * (.08 + u * run) * .64, .65 * u * u * lift, -.37 * bow);
            case FAULT -> new Vec3(.12 * x + .055 * wave, .026 + .05 * bow * lift, run * (.54 + .46 * u));
        };
    }
}
