package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Blocking: a hedge front running out from a planted shield and falling back
 * as leaves when it withers, a shield ringing on a disable that food paid for, mushrooms budding on the shield boss
 * as blocked hits store spores, and the spore cloud a bash bursts them into.
 */
final class HerbalismPairCuesF {
    private static final int HEDGE_TICKS = 40;
    private static final int GUT_TICKS = 12;
    private static final int MOST_CRUMBS = 4;
    private static final double MOUTH = 1.45D;
    private static final int BUD_TICKS = 20;
    private static final int MOST_BUDS = 5;
    private static final int CLOUD_TICKS = 80;
    private static final int PUFF_TICKS = 6;
    private static final int LUMPS = 6;

    private HerbalismPairCuesF() {
    }

    static void register(CueSet cues) {
        cues.timed("hedgerow", HEDGE_TICKS, HerbalismPairCuesF::hedgerow);
        cues.cue("gut_guard", GUT_TICKS, HerbalismPairCuesF::gutGuard);
        cues.cue("spore_boss_buds", BUD_TICKS, HerbalismPairCuesF::sporeBossBuds);
        cues.timed("spore_boss", CLOUD_TICKS, HerbalismPairCuesF::sporeBoss);
    }

    /**
     * Growing: a leaf card opens on the front face of each block as the growth front reaches it, from the shield block
     * out to the tips and up, with a slate seam at the foot of the shield where it started. Withering: leaves drop off
     * the front face from the tips back to the shield.
     */
    static void hedgerow(CueKit k) {
        int width = Math.max(1, k.integer("width", 5));
        int height = Math.max(1, k.integer("height", 3));
        boolean wither = k.flag("wither");
        Vec3 facing = CueKit.flat(k.vector("facing", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 lateral = CueKit.side(facing);
        int half = width / 2;
        int reach = half + height - 1;
        double progress = Shells.ease(k.progress());
        double front = wither ? reach * (1.0D - progress) : reach * progress;
        double fade = k.envelope(2, 6);
        int slot = 0;
        for (int offset = -half; offset <= half; offset++) {
            for (int row = 0; row < height; row++) {
                int wave = Math.abs(offset) + row;
                double open = wither ? Math.min(1.0D, Math.max(0.0D, wave - front)) : Math.min(1.0D, Math.max(0.0D, front - wave + 1.0D));
                if (open <= 0.0D) {
                    slot++;
                    continue;
                }
                Vec3 face = k.anchor().add(lateral.multiply(offset)).add(0.0D, row + 0.2D, 0.0D).add(facing.multiply(0.52D));
                Vec3 at = wither ? face.add(facing.multiply(0.3D * open)).add(0.0D, -0.6D * open * open, 0.0D) : face;
                int tint = (wither ? SkillMaterial.HERBALISM_ROOT : SkillMaterial.HERBALISM_LEAF).packed();
                double alpha = (wither ? 1.0D - open : open) * 0.85D * fade;
                k.mesh(slot++, HerbalismArt.leaf(at, Vec3.UP, lateral, 0.35D * (wither ? 1.0D : open), tint, alpha));
            }
        }
        if (!wither) {
            double seam = Math.max(0.5D, Math.min(half + 0.5D, front + 0.5D));
            k.mesh(slot, WorldMeshes.band(MeshArt.BAND, k.anchor().add(facing.multiply(0.5D)).add(0.0D, CueKit.GROUND_LIFT, 0.0D),
                    seam, 0.0D, 0.08D).axis(facing).tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.45D * fade));
        }
        if (k.at(0)) {
            if (wither) {
                k.sound("minecraft:block.azalea_leaves.break", 0.8D, 0.9D);
            } else {
                k.sound("minecraft:block.azalea_leaves.place", 0.9D, 0.9D);
                k.sound("minecraft:block.vine.place", 0.6D, 1.0D);
            }
        }
    }

    /**
     * A glass flash rings the raised shield's rim and crumbs fall from the mouth, one per food point spent; in first
     * person the rim flash sits at the shield on screen and the crumbs stay out of view.
     */
    static void gutGuard(CueKit k) {
        boolean main = k.flag("main");
        Vec3 view = k.firstPersonActor() ? k.handView(main) : null;
        Vec3 shield = view != null ? view : k.shieldPoint(main);
        Vec3 up = view != null ? k.camera().up() : Vec3.UP;
        Vec3 across = view != null ? k.camera().right() : k.handSide(true);
        double radius = view != null ? 0.15D : 0.32D;
        double flash = 0.6D * (1.0D - Shells.ease(k.age() / 6.0D));
        if (flash > 0.0D) {
            k.mesh(0, rim(shield, across, up, radius, 0.04D, SkillMaterial.BLOCKING_GLASS.packed(), flash));
        }
        int crumbs = crumbs(k.number("food", 2.0D));
        Vec3 mouth = k.anchor().add(0.0D, MOUTH, 0.0D);
        Vec3 floor = k.groundAt(k.anchor());
        double mouthAlpha = k.firstPersonFade(mouth);
        for (int crumb = 0; crumb < crumbs; crumb++) {
            Vec3 out = HerbalismArt.round(crumb * 360.0D / crumbs + 20.0D).multiply(0.03D).add(0.0D, 0.02D, 0.0D);
            int tint = (crumb % 2 == 0 ? SkillMaterial.HERBALISM_ROOT : SkillMaterial.HERBALISM_POLLEN).packed();
            HerbalismArt.crumb(k, 1 + crumb, mouth, out, floor == null ? Double.NaN : floor.y(), 0.045D, tint, 1, 8,
                    GUT_TICKS, mouthAlpha);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.9D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.generic.eat", 0.4D, 0.9D);
        }
    }

    /** Crumbs for {@code food} points spent: one to four. */
    static int crumbs(double food) {
        return (int) Math.max(1L, Math.min(MOST_CRUMBS, Math.round(food)));
    }

    /** Small brown caps swell on the shield face, one per stored charge, spaced round the boss. */
    static void sporeBossBuds(CueKit k) {
        int buds = Math.max(0, Math.min(MOST_BUDS, k.integer("charges", 1)));
        boolean main = k.flag("main");
        Vec3 boss = k.shieldPoint(main);
        Vec3 out = CueKit.flat(k.heading());
        Vec3 across = CueKit.side(out);
        double alpha = 0.95D * k.envelope(4, 6) * k.firstPersonFade(boss);
        if (alpha <= 0.0D) {
            return;
        }
        double swell = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        for (int bud = 0; bud < buds; bud++) {
            double angle = Math.toRadians(bud * 360.0D / Math.max(1, buds) + 90.0D);
            Vec3 at = boss.add(out.multiply(0.06D)).add(across.multiply(0.16D * Math.cos(angle)))
                    .add(0.0D, 0.16D * Math.sin(angle), 0.0D);
            double size = (bud == buds - 1 ? swell : 1.0D) * 0.05D;
            k.mesh(bud * 2, HerbalismArt.bead(at.add(out.multiply(size)), size, SkillMaterial.HERBALISM_ROOT.packed(), alpha));
            k.mesh(bud * 2 + 1, HerbalismArt.bead(at, size * 0.45D, SkillMaterial.HERBALISM_POLLEN.packed(), alpha));
        }
    }

    /**
     * The bash bursts a puffball: a pale sphere swells to the cloud's size over a few ticks, then soft lumps drift and
     * thin out for the cloud's life, spore motes rising through them; a slate ring marks the ground where the bash hit.
     */
    static void sporeBoss(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        int charges = Math.max(1, k.integer("charges", 1));
        Vec3 middle = k.anchor();
        double fade = k.envelope(2, 20);
        if (k.age() < PUFF_TICKS) {
            double swell = Shells.ease((k.age() + 1.0D) / PUFF_TICKS);
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, middle, radius * 0.6D * swell, 8, 0.0D, 1.0D)
                    .tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(0.35D * (1.0D - 0.5D * swell)));
        }
        int lumps = Math.min(LUMPS, 2 + charges);
        for (int lump = 0; lump < lumps; lump++) {
            Vec3 drift = HerbalismArt.round(lump * 360.0D / lumps + k.age() * 1.5D).multiply(radius * 0.45D);
            Vec3 at = middle.add(drift).add(0.0D, 0.2D * Math.sin(k.age() * 0.08D + lump), 0.0D);
            k.mesh(1 + lump, WorldMeshes.sphere(MeshArt.BAND, at, radius * 0.35D, 6, 0.0D, 1.0D)
                    .tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.18D * fade));
        }
        Vec3 ground = k.groundAt(middle, 4);
        if (ground != null) {
            k.mesh(1 + LUMPS, WorldMeshes.band(MeshArt.BAND, ground.add(0.0D, CueKit.GROUND_LIFT, 0.0D), radius, 0.0D, 0.06D)
                    .axis(Vec3.UP).tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.4D * fade));
        }
        if (k.every(4)) {
            for (int mote = 0; mote < 3; mote++) {
                Vec3 at = middle.add(HerbalismArt.round(k.random().nextDouble() * 360.0D).multiply(radius * k.random().nextDouble()));
                k.point(k.brush("adapt:spore", "minecraft:spore_blossom_air"), at, new Vec3(0.0D, 0.01D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fungus.break", 1.0D, 0.8D);
            k.sound("minecraft:entity.puffer_fish.blow_up", 0.8D, 1.0D);
        }
    }

    /** The top 120 degrees of a ring {@code radius} round {@code centre} in the plane of {@code across} and {@code up}. */
    private static WorldMeshes.Mesh rim(Vec3 centre, Vec3 across, Vec3 up, double radius, double width, int tint, double alpha) {
        Vec3[] points = new Vec3[9];
        double[] widths = new double[points.length];
        for (int i = 0; i < points.length; i++) {
            double theta = Math.toRadians(-60.0D + 120.0D * i / (points.length - 1));
            points[i] = across.multiply(radius * Math.sin(theta)).add(up.multiply(radius * Math.cos(theta)));
            widths[i] = width;
        }
        return WorldMeshes.ribbon(MeshArt.BAND, centre, points, widths).tint(tint).alpha(alpha);
    }
}
