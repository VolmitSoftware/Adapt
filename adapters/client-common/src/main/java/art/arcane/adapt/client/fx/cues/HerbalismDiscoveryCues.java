package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Discovery: a swirl of the biome's colour round the eater, green motes running
 * through the grass from the owner to each creature the plants gave away (drawn only on the owner's client), and a ring
 * of hearts over the head when a note earns one.
 */
final class HerbalismDiscoveryCues {
    private static final int TERROIR_TICKS = 20;
    private static final double TORSO = 1.0D;
    private static final double SWIRL_RADIUS = 0.55D;
    private static final int WHISPER_TICKS = 14;
    private static final int WHISPER_FLIGHT = 10;
    private static final int MOST_WHISPERS = 6;
    private static final double MOTE_HEIGHT = 0.25D;
    private static final int HEART_TICKS = 16;
    private static final double HEAD = 2.1D;

    private HerbalismDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("terroir", TERROIR_TICKS, HerbalismDiscoveryCues::terroir);
        cues.cue("whispering_grass", WHISPER_TICKS, HerbalismDiscoveryCues::whisperingGrass);
        cues.cue("tasting_heart", HEART_TICKS, HerbalismDiscoveryCues::tastingHeart);
    }

    /**
     * Two bands of the ward's colour wind up the body and thin out, a ring of it opens on the ground, and a few motes
     * of it drift off; a burp as the bite lands and one soft chime as the ward settles.
     */
    static void terroir(CueKit k) {
        Rgb tint = k.color("tint", SkillMaterial.HERBALISM_LEAF);
        Vec3 body = k.anchor();
        double rise = Shells.ease((k.age() + 1.0D) / TERROIR_TICKS);
        double fade = Looks.strength(k, 3, 8) * k.firstPersonFade(body.add(0.0D, 0.5D, 0.0D));
        double turn = k.age() * 0.45D;
        for (int band = 0; band < 2; band++) {
            double height = 0.1D + 1.4D * rise + 0.35D * band;
            k.mesh(band, WorldMeshes.band(MeshArt.BAND, body.add(0.0D, Math.min(1.8D, height), 0.0D),
                    SWIRL_RADIUS * (1.0D - 0.3D * rise) + 0.05D * Math.sin(turn + band * Math.PI), 0.0D, 0.08D)
                    .tint(tint.packed()).alpha(0.5D * fade));
        }
        Vec3 floor = k.groundAt(body);
        if (floor != null) {
            double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 8.0D));
            k.mesh(2, WorldMeshes.band(MeshArt.BAND, floor.add(0.0D, CueKit.GROUND_LIFT, 0.0D), 0.9D * open, 0.0D, 0.1D)
                    .axis(Vec3.UP).tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.4D * fade));
        }
        if (k.every(2)) {
            Vec3 round = HerbalismArt.round(Math.toDegrees(turn)).multiply(SWIRL_RADIUS);
            k.point(k.dust(tint, 0.8F), body.add(round).add(0.0D, 0.2D + 1.2D * rise, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.burp", 0.3D, 1.1D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.5D);
        }
    }

    /**
     * Only the owner's client draws it: from the owner's chest a green mote runs low through the grass to each creature
     * the plants named, swaying as it goes, with a trail of leaf dust behind it and a bead where it arrives.
     */
    static void whisperingGrass(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 from = k.anchor().add(0.0D, -TORSO + MOTE_HEIGHT, 0.0D);
        int count = Math.max(0, Math.min(MOST_WHISPERS, k.integer("count", 0)));
        double fade = Looks.strength(k, 2, 4);
        for (int i = 0; i < count; i++) {
            Vec3 to = k.vector("t" + i, null);
            if (to == null) {
                continue;
            }
            Rgb tint = k.color("c" + i, SkillMaterial.HERBALISM_LEAF);
            double t = Math.min(1.0D, (k.age() + 1.0D) / WHISPER_FLIGHT);
            Vec3 line = to.add(0.0D, MOTE_HEIGHT, 0.0D).subtract(from);
            Vec3 side = CueKit.side(CueKit.flat(line));
            double sway = 0.25D * Math.sin(Math.PI * 2.0D * t + i) * (1.0D - t);
            Vec3 at = from.add(line.multiply(Shells.ease(t))).add(side.multiply(sway));
            k.mesh(i, HerbalismArt.bead(at, 0.05D, SkillMaterial.HERBALISM_LEAF.packed(), 0.85D * fade));
            if (k.age() < WHISPER_FLIGHT && k.every(2)) {
                k.point(k.dust(SkillMaterial.HERBALISM_LEAF, 0.6F), at, new Vec3(0.0D, 0.01D, 0.0D));
            }
            if (k.age() >= WHISPER_FLIGHT - 1 && k.age() <= WHISPER_FLIGHT) {
                k.point(k.dust(tint, 0.8F), to.add(0.0D, MOTE_HEIGHT, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
            }
        }
    }

    /** A ring of small red beads climbs round the head and a few hearts lift off it, with one page turn. */
    static void tastingHeart(CueKit k) {
        Vec3 head = k.anchor().add(0.0D, HEAD, 0.0D);
        double fade = Looks.strength(k, 2, 6) * k.firstPersonFade(head);
        double rise = Shells.ease((k.age() + 1.0D) / HEART_TICKS);
        for (int bead = 0; bead < 5; bead++) {
            Vec3 round = HerbalismArt.round(bead * 72.0D + k.age() * 18.0D).multiply(0.4D);
            k.mesh(bead, HerbalismArt.bead(head.add(round).add(0.0D, 0.3D * rise, 0.0D), 0.045D,
                    SkillMaterial.HUNTER_BLOOD.packed(), 0.9D * fade));
        }
        if (k.at(2)) {
            k.scatter(k.brush("minecraft:heart"), head.add(0.0D, 0.3D, 0.0D), 3, 0.2D, 0.02D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.5D, 1.2D);
        }
    }
}
