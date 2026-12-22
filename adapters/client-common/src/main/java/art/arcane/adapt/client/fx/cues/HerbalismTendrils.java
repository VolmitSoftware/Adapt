package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Open shoots and roots. A point near the tip moves more than one at the stem. */
final class HerbalismTendrils {
    private HerbalismTendrils() {
    }

    /** A sword hit drives the rear heel into the earth. The root splits at the end of the skid. */
    static void brace(CueKit k) {
        Vec3 back = k.heading().multiply(-1);
        Vec3 side = CueKit.side(back);
        double stop = Shells.ease((k.age() + 1) / 3.0);
        double fork = Shells.ease((k.age() - 1) / 3.0);
        double alpha = Looks.strength(k, 1, 3);
        Vec3 heel = side.multiply(0.17).add(0, 0.08, 0);
        Vec3 split = heel.add(back.multiply(0.48 * stop)).add(side.multiply(0.09 * stop));
        MeshArt.taper(k, 0, 0x996541, 0.053, alpha, heel, heel.add(back.multiply(0.24 * stop)).add(0, 0.028, 0),
                split, split.add(back.multiply(0.31 * fork)).add(side.multiply(-0.13 * fork)));
        if (fork > 0) {
            MeshArt.taper(k, 1, 0xBD925A, 0.036, alpha, split, split.add(side.multiply(0.11 * fork)),
                    split.add(side.multiply(0.18 * fork)).add(back.multiply(0.16 * fork)));
        }
        if (k.at(0)) {
            k.point(k.brush("adapt:dirt_clod", "minecraft:composter"), k.anchor().add(heel), back.multiply(0.08));
            k.sound("minecraft:block.rooted_dirt.place", 0.3, 0.8);
        }
    }

    /** A thorn springs sideways from the hedge, folds back after the prick and leaves one red bead. */
    static void thorn(CueKit k) {
        double jab = Shells.ease((k.age() + 1) / 3.0) - Shells.ease((k.age() - 3) / 4.0);
        Vec3 tip = new Vec3(0.72 - 0.52 * jab, -0.32 + 0.42 * jab, 0.08);
        MeshArt.taper(k, 0, 0x829454, 0.061, Looks.strength(k, 1, 3), new Vec3(0.85, -0.45, 0.03),
                new Vec3(0.73, -0.22, 0.09), new Vec3(0.69 - 0.28 * jab, -0.09, 0.12), tip);
        if (k.at(2)) {
            k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.38, 0.78);
            k.point(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor().add(tip), new Vec3(0.01, -0.04, 0));
        }
    }

    /** The snare snakes across the shins and doubles back, with the loose end curling last. */
    static void snare(CueKit k) {
        double grab = Shells.ease((k.age() + 1) / 5.0);
        double curl = Shells.ease((k.age() - 3) / 4.0);
        Vec3 tip = new Vec3(-0.38 + 0.78 * grab, 0.08 + 0.29 * grab, 0.21);
        MeshArt.taper(k, 0, 0x749939, 0.043, Looks.strength(k, 1, 3),
                new Vec3(-0.74, 0.03, -0.13), new Vec3(-0.48, 0.12, 0.12),
                new Vec3(-0.32, 0.26 * grab, 0.34), tip, tip.add(0.07, 0.18 * curl, -0.16),
                tip.add(-0.28 * curl, 0.12 * curl, -0.37 * curl));
        if (k.at(0) || k.at(4)) {
            k.sound(k.at(0) ? "minecraft:block.rooted_dirt.place" : "minecraft:block.vine.place", 0.34, 0.77);
        }
    }

    /** A meal steeped in a brew gives off a single wisp like steam off a cup. */
    static void steam(CueKit k) {
        double t = (k.age() + 1.0) / 12;
        Vec3 low = new Vec3(0.28, 0.27 + 0.51 * t, 0.29);
        MeshArt.taper(k, 0, HerbalismBrewingCues.effectTint(k.id("effect", null)).packed(), 0.019, 0.52 * Looks.strength(k, 2, 5), low,
                low.add(0.06, 0.11, 0), low.add(-0.02, 0.18, 0.02), low.add(-0.06 * t, 0.27, -0.04));
        if (k.at(1)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.14, 1.7);
        }
    }

    /** Which sounds a seep plays: none, the wet place as it starts, or that and the mud step as it finishes growing. */
    enum SeepSound {
        NONE, PLACE, FULL
    }

    /**
     * How a seep grows: from {@code origin} (relative to the anchor) out to {@code radius}, each vein growing over
     * {@code grow} ticks from {@code start}, vein {@code i} {@code stagger * i} ticks late, fading in over
     * {@code fadeIn} ticks from the start and out over the cue's last {@code fadeOut}.
     */
    record Seep(Vec3 origin, double radius, int start, int grow, int stagger, int fadeIn, int fadeOut, int vein,
                int offshoot, SeepSound sound) {
        /** Tragoul's kill seep: three veins out to the {@code radius} arg (default 3) over 14 ticks. */
        static Seep bloodSeep(CueKit k) {
            return new Seep(Vec3.ZERO, k.number("radius", 3), 0, 14, 3, 3, 10, 0x922743, 0xB86647, SeepSound.FULL);
        }
    }

    /** Three irregular veins leach into the soil from the origin, with smaller offshoots at the forks. */
    static void seep(CueKit k, Seep s) {
        double radius = Math.max(0.3, s.radius());
        double fade = Math.min(Shells.ease((k.age() - s.start() + 1.0) / Math.max(1, s.fadeIn())),
                Shells.ease((k.lifetime() - k.age()) / (double) Math.max(1, s.fadeOut())));
        double width = radius < 1 ? 0.03 : 0.044;
        double offshootWidth = radius < 1 ? 0.016 : 0.023;
        Vec3 at = k.anchor().add(s.origin());
        Vec3[] tips = {new Vec3(-0.87, 0, 0.11), new Vec3(0.31, 0, 0.58), new Vec3(0.22, 0, -0.94)};
        for (int i = 0; i < tips.length; i++) {
            double growth = Shells.ease((k.age() - s.start() + 1.0 - s.stagger() * i) / Math.max(1, s.grow()));
            if (growth <= 0) {
                continue;
            }
            Vec3 tip = tips[i].multiply(radius * growth);
            Vec3 bend = CueKit.side(tips[i]).multiply(growth * 0.08 * radius);
            Vec3 fork = tip.multiply(0.48).add(bend);
            vein(k, 2 * i, at, width, s.vein(), fade * growth,
                    Vec3.ZERO, tip.multiply(0.23).subtract(bend.multiply(0.45)), fork, tip.multiply(0.64), tip);
            double split = Shells.ease((growth - 0.6) / 0.4);
            if (split > 0) {
                vein(k, 2 * i + 1, at, offshootWidth, s.offshoot(), fade * split, fork, fork.add(bend.multiply(split)),
                        fork.add(bend.multiply(2 * split)).add(tip.multiply(0.2 * split)));
            }
        }
        if (k.at(s.start()) && s.sound() != SeepSound.NONE) {
            k.sound("minecraft:block.honey_block.place", 0.3, 0.66);
        }
        if (k.at(s.start() + s.grow()) && s.sound() == SeepSound.FULL) {
            k.sound("minecraft:block.mud.step", 0.3, 0.66);
        }
    }

    /** One tapered vein through {@code knots} round {@code at}, shaped as {@link MeshArt#taper} shapes its strips. */
    private static void vein(CueKit k, int slot, Vec3 at, double width, int tint, double amount, Vec3... knots) {
        if (amount <= 0) {
            return;
        }
        double[] widths = new double[knots.length];
        for (int i = 0; i < knots.length; i++) {
            double t = (double) i / (knots.length - 1);
            widths[i] = 0.001 + width * Math.min(1, t * 8) * (1 - t * t);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, at, knots, widths).tint(tint).alpha(amount));
    }
}
