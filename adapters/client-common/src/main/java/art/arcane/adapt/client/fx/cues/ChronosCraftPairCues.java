package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Chronos leads with Crafting: Heirloom, Unlost and Borrowed Makings. */
final class ChronosCraftPairCues {
    static final int HEIRLOOM_TICKS = 28;
    static final int UNLOST_TICKS = 14;
    static final int BORROWED_TICKS = 12;
    private static final int GLINT_TICKS = 12;
    private static final int MOTES = 6;
    private static final int MAX_MARKS = 8;
    private static final double MARK_RADIUS = 0.3D;
    private static final double GLINT_HALF = 0.16D;

    private ChronosCraftPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("heirloom", HEIRLOOM_TICKS, ChronosCraftPairCues::heirloom);
        cues.cue("unlost", UNLOST_TICKS, ChronosCraftPairCues::unlost);
        cues.cue("borrowed_makings", BORROWED_TICKS, ChronosCraftPairCues::borrowedMakings);
    }

    /**
     * Heirloom: an amber glint runs once across the held piece, bottom to top, and a row of small brass clock marks,
     * one per stage, stands over it. A save instead closes a brass dial on the piece while sand runs back into it.
     */
    static void heirloom(CueKit k) {
        Vec3 item = k.anchor();
        int stage = (int) Math.max(0.0D, Math.min(MAX_MARKS, k.number("stage", 0.0D)));
        boolean save = k.flag("save");
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", save ? 0.5D : 0.35D, save ? 0.8D : 1.2D);
            if (save) {
                ChronosArt.closing(k, item, 0.3D, 12, 0.02D);
            }
        }
        double t = Math.min(1.0D, (k.age() + 0.5D) / GLINT_TICKS);
        double fade = t < 0.25D ? t / 0.25D : (1.0D - t) / 0.75D;
        Vec3 side = k.handSide(true).multiply(GLINT_HALF);
        double rise = -GLINT_HALF + 2.0D * GLINT_HALF * t;
        Vec3 from = side.multiply(-1.0D).add(0.0D, rise - 0.05D, 0.0D);
        Vec3 to = side.add(0.0D, rise + 0.05D, 0.0D);
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, item, new Vec3[]{from, to}, new double[]{0.025D, 0.025D})
                .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.85D * Math.max(0.0D, fade)));
        double stand = Math.min(1.0D, Math.max(0.0D, Math.min((k.age() - 1) / 4.0D, (HEIRLOOM_TICKS - 1 - k.age()) / 6.0D)));
        for (int index = 0; index < stage && stand > 0.0D; index++) {
            double angle = Math.PI * (0.2D + 0.6D * (index + 0.5D) / stage);
            Vec3 out = k.handSide(true).multiply(Math.cos(angle)).add(0.0D, Math.sin(angle), 0.0D);
            k.mesh(1 + index, WorldMeshes.ribbon(MeshArt.BAND, item, new Vec3[]{out.multiply(MARK_RADIUS), out.multiply(MARK_RADIUS + 0.2D)},
                    new double[]{0.07D, 0.07D}).tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.95D * stand));
        }
        if (save && (k.at(3) || k.at(6))) {
            ChronosArt.grain(k, SkillMaterial.CHRONOS_SAND, item.add(0.0D, 0.25D, 0.0D), new Vec3(0.0D, -0.02D, 0.0D));
        }
    }

    /**
     * Unlost: amber motes wind in toward the hand on a backward spiral and close on it as the item forms, with a warm
     * iron spark where it lands and the anchor charge.
     */
    static void unlost(CueKit k) {
        Vec3 hand = k.anchor();
        double radius = Math.max(0.2D, k.number("radius", 0.6D));
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.charge", 0.5D, 1.4D);
        }
        double t = Math.min(1.0D, (k.age() + 0.5D) / UNLOST_TICKS);
        double reach = radius * (1.0D - t);
        CueKit.Brush mote = k.dust(SkillMaterial.CHRONOS_SAND, 0.5F);
        if (k.age() < UNLOST_TICKS - 3) {
            for (int index = 0; index < MOTES; index++) {
                double angle = -k.age() * 0.6D + index * Math.PI * 2.0D / MOTES;
                Vec3 at = hand.add(Math.cos(angle) * reach, 0.25D * (1.0D - t) * Math.sin(index), Math.sin(angle) * reach);
                k.point(mote, at, Vec3.ZERO);
            }
        }
        double fade = t < 0.2D ? t / 0.2D : (1.0D - t) / 0.8D;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, hand, Math.max(0.02D, reach - 0.03D), Math.max(0.05D, reach))
                .segments(32).turn(-k.age() * 0.3D)
                .tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.6D * Math.max(0.0D, fade)));
        if (k.at(UNLOST_TICKS - 3)) {
            k.point(k.dust(SkillMaterial.CRAFTING_WARM_IRON, 0.5F), hand, new Vec3(0.0D, 0.02D, 0.0D));
        }
    }

    /**
     * Borrowed Makings: a thin cracked amber ring hangs round the bound piece, whole for the part already repaid and
     * broken for what is still owed. A repayment taps the ring; a cleared debt rings it once and fades it out.
     */
    static void borrowedMakings(CueKit k) {
        Vec3 item = k.anchor();
        double share = Math.max(0.0D, Math.min(1.0D, k.number("share", 0.0D)));
        boolean cleared = k.flag("cleared");
        if (k.at(0)) {
            if (cleared) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.2D);
            } else {
                k.sound("minecraft:block.amethyst_block.hit", 0.4D, 1.6D);
            }
        }
        double t = Math.min(1.0D, (k.age() + 0.5D) / BORROWED_TICKS);
        double fade = t < 0.25D ? t / 0.25D : (1.0D - t) / 0.75D;
        double alpha = (cleared ? 0.8D : 0.6D) * Math.max(0.0D, fade);
        double whole = Math.PI * 2.0D * (cleared ? 1.0D : share);
        if (whole > 1.0E-3D) {
            k.mesh(0, WorldMeshes.arc(MeshArt.BAND, item, 0.2D, 0.23D, 0.0D, whole).segments(32)
                    .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(alpha));
        }
        if (!cleared) {
            int cracks = 4;
            double span = (Math.PI * 2.0D - whole) / cracks;
            for (int index = 0; index < cracks && span > 1.0E-3D; index++) {
                double from = whole + span * index;
                k.mesh(1 + index, WorldMeshes.arc(MeshArt.BAND, item, 0.2D, 0.23D, from, from + span * 0.6D).segments(8)
                        .tint(SkillMaterial.CRAFTING_WARM_IRON.packed()).alpha(alpha * 0.7D));
            }
        }
    }
}
