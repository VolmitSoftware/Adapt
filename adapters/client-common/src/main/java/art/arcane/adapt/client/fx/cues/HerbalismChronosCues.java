package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Chronos: amber sap beading and dripping off a mob held in the growth aura
 * under a slow brass hand, spores trailing a slowed shot, a ring of falling leaves where a Time Bomb ages the crowd and
 * dry leaves shed by each aged mob, and the hourglass of pending wounds at the chest with the crumbs that pay it off.
 */
final class HerbalismChronosCues {
    private static final int SAP_TICKS = 20;
    private static final int SHOT_TICKS = 12;
    private static final int FUSE_TICKS = 30;
    private static final int AGED_TICKS = 18;
    private static final int GLASS_TICKS = 20;
    private static final int PAID_TICKS = 14;
    private static final int RING_LEAVES = 14;
    private static final int MOST_CRUMBS = 4;
    private static final double CHEST = 1.25D;

    private HerbalismChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("sap_clock", SAP_TICKS, HerbalismChronosCues::sapClock);
        cues.timed("sap_clock_shot", SHOT_TICKS, HerbalismChronosCues::sapClockShot);
        cues.cue("autumn_fuse", FUSE_TICKS, HerbalismChronosCues::autumnFuse);
        cues.cue("autumn_fuse_aged", AGED_TICKS, HerbalismChronosCues::autumnFuseAged);
        cues.cue("deferred_wounds", GLASS_TICKS, HerbalismChronosCues::deferredWounds);
        cues.cue("deferred_wounds_paid", PAID_TICKS, HerbalismChronosCues::deferredWoundsPaid);
    }

    /**
     * A bead of amber sap swells at the mob's flank and drops to its feet, while a brass clock hand lying level at the
     * feet turns a few degrees, slow as the mob. A mob just entering gets a hive drip.
     */
    static void sapClock(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        double fade = k.envelope(3, 6);
        double t = k.age() / (double) SAP_TICKS;
        Vec3 flank = k.at(0.25D, height * 0.75D, 0.0D);
        double fall = t < 0.4D ? 0.0D : Shells.ease((t - 0.4D) / 0.6D) * height * 0.7D;
        double swell = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        k.mesh(0, HerbalismArt.bead(flank.add(0.0D, -fall, 0.0D), 0.05D * swell, SkillMaterial.HERBALISM_POLLEN.packed(),
                0.85D * fade));
        Vec3 feet = k.at(0.0D, CueKit.GROUND_LIFT, 0.0D);
        double angle = Math.toRadians(k.age() * 1.5D + (k.seed() & 0xFF));
        Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle)).multiply(0.45D);
        k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, feet, new Vec3[]{Vec3.ZERO, spoke}, new double[]{0.05D, 0.02D})
                .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.6D * fade));
        if (k.at(0) && k.flag("entered")) {
            k.sound("minecraft:block.beehive.drip", 0.4D, 0.9D);
        }
    }

    /** Spores fall from the slowed shot as it crawls, a short amber thread behind it. */
    static void sapClockShot(CueKit k) {
        if (k.every(2)) {
            k.point(k.brush("adapt:spore", "minecraft:falling_spore_blossom"), k.anchor(), new Vec3(0.0D, -0.02D, 0.0D));
        }
        Vec3 back = k.motion();
        Vec3 tail = back == null || back.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, -0.4D) : back.normalize().multiply(-0.4D);
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{Vec3.ZERO, tail}, new double[]{0.03D, 0.0D})
                .tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(0.5D * k.envelope(1, 4)));
    }

    /**
     * Leaf cards burst out from the bomb in a ring the size of its reach, turning from green to the brass of late
     * autumn as they fly, then drop and settle; grass breaks and a dripleaf tips as it goes.
     */
    static void autumnFuse(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        double out = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 10.0D));
        double drop = Math.max(0.0D, (k.age() - 10.0D) / (FUSE_TICKS - 10.0D));
        double fade = k.envelope(1, 10);
        for (int leaf = 0; leaf < RING_LEAVES; leaf++) {
            Vec3 heading = HerbalismArt.round(leaf * 360.0D / RING_LEAVES + (k.seed() & 0x1F));
            Vec3 at = k.anchor().add(heading.multiply(radius * out)).add(0.0D, 0.9D - 0.8D * drop * drop, 0.0D);
            int tint = (out < 0.6D ? SkillMaterial.HERBALISM_LEAF : leaf % 2 == 0 ? SkillMaterial.CHRONOS_BRASS
                    : SkillMaterial.HERBALISM_ROOT).packed();
            k.mesh(leaf, HerbalismArt.leaf(at, heading.add(0.0D, 0.6D, 0.0D), CueKit.side(heading), 0.28D, tint, 0.9D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grass.break", 0.9D, 0.7D);
            k.sound("minecraft:block.big_dripleaf.tilt_down", 0.7D, 0.8D);
        }
    }

    /** Two dry leaves come loose from an aged mob and spiral down to its feet. */
    static void autumnFuseAged(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        double t = Shells.ease(k.age() / (double) AGED_TICKS);
        double fade = k.envelope(2, 6);
        for (int leaf = 0; leaf < 2; leaf++) {
            Vec3 heading = HerbalismArt.round(leaf * 180.0D + k.age() * 12.0D);
            Vec3 at = k.at(0.0D, height * 0.8D * (1.0D - t), 0.0D).add(heading.multiply(0.35D));
            k.mesh(leaf, HerbalismArt.leaf(at, heading, Vec3.UP, 0.2D, SkillMaterial.HERBALISM_ROOT.packed(), 0.85D * fade));
        }
    }

    /** A small glass hourglass at the chest, its sand red-brown as the pending pool fills toward the cap. */
    static void deferredWounds(CueKit k) {
        double fill = Math.max(0.0D, Math.min(1.0D, k.number("fill", 0.5D)));
        Vec3 chest = k.at(0.0D, CHEST, 0.0D).add(CueKit.flat(k.heading()).multiply(0.35D));
        double alpha = 0.45D * k.envelope(3, 6) * k.firstPersonFade(chest);
        if (alpha <= 0.0D) {
            return;
        }
        k.mesh(0, ChronosArt.hourglassMesh(chest, Vec3.UP, 0.12D, 0.07D).tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(alpha));
        double sand = 0.02D + 0.05D * fill;
        k.mesh(1, HerbalismArt.bead(chest.add(0.0D, -0.12D + sand, 0.0D), sand, SkillMaterial.HERBALISM_ROOT.packed(), alpha));
    }

    /** Crumbs pop from the mouth, one per food point spent; a clear chime once the pool is paid off. */
    static void deferredWoundsPaid(CueKit k) {
        int crumbs = Math.max(1, Math.min(MOST_CRUMBS, k.integer("crumbs", 1)));
        Vec3 mouth = k.at(0.0D, 1.45D, 0.0D);
        Vec3 floor = k.groundAt(k.anchor());
        double alpha = k.firstPersonFade(mouth);
        for (int crumb = 0; crumb < crumbs; crumb++) {
            Vec3 out = HerbalismArt.round(crumb * 360.0D / crumbs + 40.0D).multiply(0.04D).add(0.0D, 0.03D, 0.0D);
            HerbalismArt.crumb(k, crumb, mouth, out, floor == null ? Double.NaN : floor.y(), 0.045D,
                    SkillMaterial.HERBALISM_POLLEN.packed(), 0, 6, PAID_TICKS, alpha);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.35D, 1.2D);
            if (k.flag("cleared")) {
                k.sound("minecraft:block.amethyst_block.chime", 0.7D, 1.2D);
            }
        }
    }
}
