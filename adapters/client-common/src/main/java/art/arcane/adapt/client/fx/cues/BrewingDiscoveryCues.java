package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing paired with Discovery: a Night Vision ring that names a structure, a page-gold band on a laid-bare creature, and an essence drawn into a bottle. */
final class BrewingDiscoveryCues {
    static final int SEERS_LIFE = 16;
    static final int LAID_BARE_LIFE = 14;
    static final int SPECIMEN_LIFE = 16;
    private static final int SPECIMEN_FILL = 10;
    private static final int SPECIMEN_BEADS = 4;
    private static final double SPECIMEN_BEAD_GAP = 0.12D;
    private static final double SEERS_INNER = 0.4D;
    private static final double SEERS_OUTER = 1.6D;

    private BrewingDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("seers_draught", SEERS_LIFE, BrewingDiscoveryCues::seersDraught);
        cues.cue("laid_bare", LAID_BARE_LIFE, BrewingDiscoveryCues::laidBare);
        cues.cue("specimen_jar", SPECIMEN_LIFE, BrewingDiscoveryCues::specimenJar);
    }

    /**
     * Seer's Draught. On the drink a ring of the brew's colour opens across the floor with a brass ring inside it. When
     * a structure is named, the drinker alone sees a brass needle on the floor turn to point at it, with a soft
     * enchanting chime.
     */
    static void seersDraught(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double range = Math.max(0.0D, k.number("range", 24.0D));
        double yaw = k.number("yaw", 0.0D);
        boolean named = k.flag("named");
        double fade = k.envelope(3, 6);
        Vec3 floor = k.ground();
        if (named) {
            if (k.at(0)) {
                k.sound("minecraft:block.enchantment_table.use", 0.35D, 1.3D);
            }
            if (!k.followsSelf()) {
                return;
            }
            double length = Math.max(0.6D, Math.min(1.6D, range / 64.0D));
            Vec3 heading = Vec3.fromRotation((float) yaw, 0.0F);
            Vec3 base = floor.add(0.0D, 0.06D, 0.0D);
            Vec3 tip = base.add(heading.multiply(length * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D))));
            Vec3 middle = base.add(tip.subtract(base).multiply(0.5D));
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{base, middle, tip},
                    new double[]{0.08D, 0.06D, 0.02D}).tint(SkillMaterial.DISCOVERY_BRASS.packed()).alpha(0.85D * fade));
            k.mesh(1, WorldMeshes.sphere(MeshArt.BAND, tip, 0.05D).segments(8)
                    .tint(SkillMaterial.DISCOVERY_GLINT.packed()).alpha(0.9D * fade));
            return;
        }
        double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 8.0D));
        double reach = SEERS_INNER + (SEERS_OUTER - SEERS_INNER) * open * Math.min(1.0D, range / 24.0D);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, floor, reach, 0.0D, 0.05D).segments(32)
                .tint(color.packed()).alpha(0.6D * fade));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, floor, reach * 0.55D, 0.0D, 0.03D).segments(24)
                .tint(SkillMaterial.DISCOVERY_BRASS.packed()).alpha(0.7D * fade));
    }

    /**
     * Laid Bare: a pale page-gold band closes around the creature's middle. A studied species also gets a brass ring at
     * its feet, and the first of each studied species in a throw turns a page.
     */
    static void laidBare(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        double radius = Math.max(0.3D, k.number("radius", 0.5D));
        boolean studied = k.flag("studied");
        if (k.flag("page") && k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.1D);
        }
        double close = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 8.0D));
        double reach = radius * (1.8D - 0.6D * close);
        double fade = k.envelope(3, 5);
        Vec3 middle = k.anchor().add(0.0D, height * 0.5D, 0.0D);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, middle, reach, -0.04D, 0.04D).segments(24)
                .tint(SkillMaterial.DISCOVERY_GLINT.packed()).alpha(0.75D * fade));
        if (studied) {
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, 0.04D, 0.0D), reach * 1.1D, 0.0D, 0.04D)
                    .segments(24).tint(SkillMaterial.DISCOVERY_BRASS.packed()).alpha(0.6D * fade));
        }
    }

    /**
     * Specimen Jar: beads of the essence's colour run from the creature into the bottle at the hand, the bottle fills
     * as the last one arrives and an amethyst chime rings once it is sealed.
     */
    static void specimenJar(CueKit k) {
        Vec3 hand = k.anchor();
        Vec3 from = k.vector("from", hand);
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        if (k.at(SPECIMEN_FILL)) {
            k.sound("minecraft:item.bottle.fill", 0.6D, 1.0D);
        }
        if (k.at(SPECIMEN_LIFE - 2)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.4D);
        }
        double travel = Math.min(1.0D, (k.age() + 1.0D) / SPECIMEN_FILL);
        double fade = k.envelope(2, 5);
        Vec3 along = hand.subtract(from);
        double stretch = 1.0D + (SPECIMEN_BEADS - 1) * SPECIMEN_BEAD_GAP;
        for (int bead = 0; bead < SPECIMEN_BEADS; bead++) {
            double share = Math.max(0.0D, Math.min(1.0D, travel * stretch - bead * SPECIMEN_BEAD_GAP));
            Vec3 at = from.add(along.multiply(Shells.ease(share))).add(0.0D, Math.sin(Math.PI * share) * 0.35D, 0.0D);
            double near = k.firstPersonActor() ? k.firstPersonFade(at) : 1.0D;
            k.mesh(bead, WorldMeshes.sphere(MeshArt.BAND, at, 0.06D - bead * 0.008D).segments(8)
                    .tint(color.packed()).alpha(0.85D * fade * near));
        }
        k.mesh(SPECIMEN_BEADS, WorldMeshes.band(MeshArt.BAND, from, 0.25D, -0.02D, 0.02D).segments(16)
                .tint(SkillMaterial.DISCOVERY_GLINT.packed()).alpha(0.5D * (1.0D - travel) * fade));
    }
}
