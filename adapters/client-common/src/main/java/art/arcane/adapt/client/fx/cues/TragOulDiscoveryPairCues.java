package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Trag'Oul and Discovery pair cues: Omen, Studied Lance and Lived Experience. */
final class TragOulDiscoveryPairCues {
    private static final int GOLD = SkillMaterial.DISCOVERY_BRASS.packed();
    private static final int XP_GREEN = SkillMaterial.ENCHANTING_EXPERIENCE.packed();
    private static final double TRAIL = 0.9D;
    private static final double RING_RADIUS = 0.7D;
    private static final double RING_HEIGHT = 0.9D;
    private static final int MOTE_TICKS = 10;
    private static final int MAX_MOTES = 8;
    private static final double MOTE_REACH = 0.9D;
    private static final double MOTE_SIZE = 0.035D;

    private TragOulDiscoveryPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("omen", 6, TragOulDiscoveryPairCues::omen);
        cues.cue("studied_lance", 14, TragOulDiscoveryPairCues::studiedLance);
        cues.cue("lived_experience", MOTE_TICKS + 4, TragOulDiscoveryPairCues::livedExperience);
    }

    // Omen: the outlines are drawn by Death Sense's own glow; this is the soft click for the owner alone when a mob that
    // dies to one hit comes into range.
    static void omen(CueKit k) {
        if (k.isSelf("viewer") && k.at(0)) {
            k.sound("minecraft:block.sculk_sensor.clicking", 0.4D, 1.2D);
        }
    }

    // Studied Lance: phase 0 is a pale gold ribbon trailing the flying lance; phase 1 is a gold ring turning
    // round the studied creature while it is exposed.
    static void studiedLance(CueKit k) {
        if (k.integer("phase", 0) == 0) {
            Vec3 back = TragOulArt.unit(k.heading(), Vec3.UP).multiply(-TRAIL);
            double fade = Math.min(1.0D, (k.age() + 1.0D) / 2.0D);
            TragOulArt.link(k, 0, k.anchor(), k.anchor().add(back), 1.0D, 0.0D, 0.0D, 0.05D, GOLD, 0.85D * fade);
            return;
        }
        int ticks = Math.max(8, k.integer("ticks", 120));
        double in = Math.min(1.0D, (k.age() + 1.0D) / 4.0D);
        double out = TragOulArt.fade(k.age(), ticks - 6, ticks);
        Vec3 centre = k.anchor().add(0.0D, RING_HEIGHT, 0.0D);
        double turn = k.age() * 0.15D;
        k.mesh(0, WorldMeshes.band(TragOulArt.SOLID, centre, RING_RADIUS, -0.04D, 0.04D)
                .axis(new Vec3(Math.sin(turn) * 0.25D, 1.0D, Math.cos(turn) * 0.25D)).segments(32).tint(GOLD)
                .alpha(0.85D * in * out));
        if (k.every(10) && k.age() < ticks - 6) {
            k.point(k.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), centre.add(Math.cos(turn) * RING_RADIUS, 0.0D,
                    Math.sin(turn) * RING_RADIUS), Vec3.ZERO);
        }
    }

    // Lived Experience: green motes pull out of the chest and burn red as they reach the hit.
    static void livedExperience(CueKit k) {
        int motes = Math.max(3, Math.min(MAX_MOTES, 2 + k.integer("points", 40) / 25));
        double run = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / MOTE_TICKS));
        double fade = TragOulArt.fade(k.age(), MOTE_TICKS, MOTE_TICKS + 4);
        int tint = mix(XP_GREEN, TragOulArt.BLOOD, TragOulArt.clamp((run - 0.35D) / 0.5D));
        Vec3 chest = k.anchor().add(0.0D, RING_HEIGHT, 0.0D);
        for (int i = 0; i < motes; i++) {
            double yaw = TragOulArt.hash(i + 1) * Math.PI * 2.0D;
            double lift = (TragOulArt.hash(i + 101) - 0.3D) * 0.6D;
            Vec3 out = new Vec3(Math.cos(yaw), lift, Math.sin(yaw)).normalize().multiply(MOTE_REACH * run);
            k.mesh(i, WorldMeshes.sphere(TragOulArt.SOLID, chest.add(out), MOTE_SIZE, 4, 0.0D, 1.0D).segments(6).tint(tint)
                    .alpha(0.9D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 0.6D);
        }
    }

    private static int mix(int from, int to, double share) {
        int r = (int) Math.round(((from >> 16) & 0xFF) * (1.0D - share) + ((to >> 16) & 0xFF) * share);
        int g = (int) Math.round(((from >> 8) & 0xFF) * (1.0D - share) + ((to >> 8) & 0xFF) * share);
        int b = (int) Math.round((from & 0xFF) * (1.0D - share) + (to & 0xFF) * share);
        return (r << 16) | (g << 8) | b;
    }
}
