package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/**
 * Stealth leading Brewing: Stealth's smoke carries the action, Brewing's own colour shows the result. Coated Ambush's
 * burst of the potion's colour from the wound, Bottled Shadow's gray-violet wisps and strike shimmer, and Cataract's
 * ring of ink round a blinded creature's head.
 */
final class StealthBrewingCues {
    static final int BURST_TICKS = 10;
    static final int WISP_TICKS = 14;
    static final int SHIMMER_TICKS = 8;
    static final int PHASE_DRINK = 0;
    private static final int GRAY_VIOLET = SkillMaterial.STEALTH_GLASS.packed();
    private static final double BURST_GROW_TICKS = 5.0D;
    private static final double WISP_RISE = 1.7D;
    private static final double RING_HEAD_LIFT = 0.3D;
    private static final double RING_RADIUS = 0.38D;

    private StealthBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("coated_ambush", BURST_TICKS, StealthBrewingCues::coatedAmbush);
        cues.cue("bottled_shadow", WISP_TICKS, StealthBrewingCues::bottledShadow);
        cues.cue("cataract", 1, StealthBrewingCues::cataract);
    }

    /**
     * Coated Ambush: two rings of the potion's colour open from the wound to half the dose radius in five ticks, a dark
     * smoke curl turns inside them and three beads of the brew fall away.
     */
    static void coatedAmbush(CueKit k) {
        Vec3 at = k.anchor();
        int tint = k.color("tint", SkillMaterial.BREWING_VAPOUR).packed();
        double reach = Math.max(0.6D, k.number("radius", 3.0D) * 0.5D);
        int age = k.age();
        double grown = reach * Shells.ease(Math.min(1.0D, (age + 1.0D) / BURST_GROW_TICKS));
        double fade = 1.0D - age / (double) BURST_TICKS;
        double alpha = 0.7D * k.envelope(3, 5);
        double spin = age * 50.0D;
        StealthArt.curl(k, 0, at, grown, spin, 320.0D, 0.18D, tint, alpha);
        StealthArt.curl(k, 1, at.add(0.0D, 0.15D, 0.0D), grown * 0.7D, -spin, 280.0D, 0.1D, tint, 0.6D * alpha);
        StealthArt.curl(k, 2, at, grown * 0.5D, spin + 40.0D, 240.0D, 0.12D, StealthArt.SMOKE_DARK, 0.5D * fade);
        Vec3 floor = k.groundAt(at);
        double floorY = floor == null ? at.y() - 1.0D : floor.y();
        for (int bead = 0; bead < 3; bead++) {
            Vec3 from = at.add(Math.cos(bead * 2.1D) * 0.25D, 0.1D * bead, Math.sin(bead * 2.1D) * 0.25D);
            StealthArt.drip(k, 3 + bead, tint, from, 0.04D, 0.2D, bead * 2, floorY, 4, 0.8D * fade);
        }
    }

    /**
     * Bottled Shadow. Drink: three gray-violet wisps lift off the body and thin out over it, as the outline dissolves.
     * Strike: a faint ring of the same wisp shimmers round the chest and goes.
     */
    static void bottledShadow(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        if (k.integer("phase", PHASE_DRINK) == PHASE_DRINK) {
            double alpha = 0.55D * k.envelope(3, 6);
            double rise = Shells.ease(Math.min(1.0D, (age + 1.0D) / (WISP_TICKS * 0.7D)));
            for (int wisp = 0; wisp < 3; wisp++) {
                double around = wisp * 120.0D + age * 12.0D;
                Vec3 root = at.add(ChronosArt.spoke(around).multiply(0.3D)).add(0.0D, -0.9D, 0.0D);
                StealthArt.tongue(k, wisp, root, Vec3.UP, WISP_RISE * rise, 0.15D, 0.1D, GRAY_VIOLET, alpha);
            }
            if (k.at(0)) {
                smoke(k, at.add(0.0D, -0.4D, 0.0D), 3);
            }
            return;
        }
        double alpha = 0.3D * k.envelope(3, 5);
        StealthArt.curl(k, 0, at, 0.55D, age * 60.0D, 300.0D, 0.07D, GRAY_VIOLET, alpha);
    }

    /**
     * Cataract, drawn on the blinded creature while its window lasts: two thin turns of ink circle its head the opposite
     * ways and a speck of ink sheds from the ring now and then.
     */
    static void cataract(CueKit k) {
        Vec3 head = k.anchor().add(0.0D, k.number("height", 1.8D) + RING_HEAD_LIFT, 0.0D);
        int age = k.age();
        double alpha = 0.6D * k.envelope(3, 0);
        StealthArt.curl(k, 0, head, RING_RADIUS, age * 25.0D, 300.0D, 0.05D, StealthArt.SMOKE_DARK, alpha);
        StealthArt.curl(k, 1, head.add(0.0D, 0.07D, 0.0D), RING_RADIUS * 0.85D, -age * 18.0D, 260.0D, 0.03D,
                GRAY_VIOLET, 0.5D * alpha);
        if (k.every(4)) {
            Vec3 speck = head.add(ChronosArt.spoke(age * 25.0D).multiply(RING_RADIUS));
            k.point(k.brush("minecraft:squid_ink"), speck, new Vec3(0.0D, -0.01D, 0.0D));
        }
    }
}
