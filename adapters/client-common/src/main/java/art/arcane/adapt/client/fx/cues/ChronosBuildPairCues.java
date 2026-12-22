package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Chronos leading Architect: builds put back as they were, lent from the future, or wound to build themselves. */
final class ChronosBuildPairCues {
    static final int RESTORE_POINT_TICKS = 40;
    static final int LENT_MASONRY_TICKS = 8;
    static final int CLOCKWORK_CREW_TICKS = 12;
    private static final double DIAL_CAP = 6.0D;
    private static final double GEAR = 0.3D;

    private ChronosBuildPairCues() {
    }

    static void register(CueSet cues) {
        cues.timed("restore_point", RESTORE_POINT_TICKS, ChronosBuildPairCues::restorePoint);
        cues.cue("lent_masonry", LENT_MASONRY_TICKS, ChronosBuildPairCues::lentMasonry);
        cues.cue("clockwork_crew", CLOCKWORK_CREW_TICKS, ChronosBuildPairCues::clockworkCrew);
    }

    /**
     * Restore Point: a brass clock face as wide as the site rises from its floor to its top while the blocks change,
     * its hands sweeping backward and sand running off its rim.
     */
    static void restorePoint(CueKit k) {
        double size = Math.clamp(k.number("size", 16.0D), 2.0D, 64.0D);
        double radius = Math.min(DIAL_CAP, size / 2.0D);
        Vec3 level = k.anchor().add(0.0D, k.progress() * size, 0.0D);
        ChronosArt.heldDial(k, 0, level, radius, k.envelope(4, 6));
        ChronosArt.hands(k, level, radius * 0.8D, 2, -k.age() * 12.0D);
        if (k.every(3)) {
            ChronosArt.sandFall(k, level, 3, radius * 0.5D);
        }
    }

    /**
     * Lent Masonry: a shell of sand swells off the first lent block and thins away while amethyst grains settle on the
     * new blocks, more for a bigger loan, under the block's own place sound.
     */
    static void lentMasonry(CueKit k) {
        Vec3 at = k.anchor();
        if (k.at(0)) {
            ChronosArt.sandPop(k, at, 0.3D, 0.75D);
            Id sound = k.id("sound", null);
            if (sound != null) {
                k.sound(sound, at, 0.8D, 1.0D);
            }
            k.sound("minecraft:block.amethyst_block.step", 0.3D, 1.2D);
        }
        int grains = (int) Math.clamp(k.number("count", 8.0D) / 8.0D, 1.0D, 6.0D);
        if (k.every(2)) {
            for (int grain = 0; grain < grains; grain++) {
                k.point(k.dust(SkillMaterial.CHRONOS_AMETHYST, 0.6F), at.add(k.gauss(0.4D), 0.5D, k.gauss(0.4D)),
                        new Vec3(0.0D, -0.02D, 0.0D));
            }
        }
    }

    /** Clockwork Crew: a small brass gear turns over the cell just laid, with a quiet clock tick. */
    static void clockworkCrew(CueKit k) {
        Vec3 at = k.anchor();
        ChronosArt.heldDial(k, 0, at, GEAR, k.envelope(2, 5));
        ChronosArt.hands(k, at, GEAR, 4, k.age() * 30.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.25D, 1.4D);
        }
    }
}
