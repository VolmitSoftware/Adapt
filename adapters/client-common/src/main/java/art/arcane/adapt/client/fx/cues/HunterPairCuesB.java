package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter leading Architect: Snap Cover's rising wall, Killing Pen's ring and hold, Site Watch's snare, snuff and spared blocks. */
final class HunterPairCuesB {
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int HIDE = SkillMaterial.HUNTER_HIDE.packed();
    private static final Id LINE = Shells.texture("line");
    static final int SNAP_TICKS = 12;
    static final int PEN_TICKS = 12;
    static final int SITE_TICKS = 10;
    /** Most cells a Snap Cover row puffs dust on. */
    private static final int MAX_WIDTH = 8;
    /** Most columns a Killing Pen ring draws motes and puffs on. */
    private static final int MAX_SPOKES = 48;

    private HunterPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("snap_cover", SNAP_TICKS, HunterPairCuesB::snapCover);
        cues.timed("killing_pen", PEN_TICKS, HunterPairCuesB::killingPen);
        cues.timed("site_watch", SITE_TICKS, HunterPairCuesB::siteWatch);
    }

    /**
     * Snap Cover at the wall's base: a chalk line snaps along the floor where the wall stands, then each row of glass
     * rises with a puff of mortar-white dust on every cell and a glass set, bottom row first, and a soft chime. With
     * flag {@code trailed} a few blood drops mark the shooter the trail now starts from.
     */
    static void snapCover(CueKit k) {
        Vec3 base = k.anchor();
        Vec3 across = CueKit.flat(k.vector("across", CueKit.side(k.heading())));
        across = across.lengthSquared() < 1.0E-6D ? CueKit.side(k.heading()) : across.normalize();
        int width = Math.max(1, Math.min(MAX_WIDTH, k.integer("width", 3)));
        int rows = Math.max(1, k.integer("rows", 3));
        int rowTicks = Math.max(1, k.integer("rowTicks", 1));
        double first = -((width - 1) / 2);
        double alpha = 0.7D * HunterArt.fadeAfter(k.age(), 4, SNAP_TICKS);
        Vec3 floor = base.add(0.0D, 0.03D, 0.0D);
        Vec3 left = floor.add(across.multiply(first - 0.5D));
        Vec3 right = floor.add(across.multiply(first + width - 0.5D));
        k.mesh(0, WorldMeshes.ribbon(LINE, left, new Vec3[]{Vec3.ZERO, right.subtract(left)}, new double[]{0.05D, 0.05D})
                .tint(CHALK).alpha(alpha));
        for (int row = 0; row < rows; row++) {
            if (!k.at(row * rowTicks)) {
                continue;
            }
            for (int cell = 0; cell < width; cell++) {
                Vec3 at = base.add(across.multiply(first + cell)).add(0.0D, row + 0.5D, 0.0D);
                k.scatter(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), at, 1, 0.2D, 0.01D);
            }
            k.sound("minecraft:block.glass.place", 0.7D, 0.9D + (0.1D * row));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.2D);
            if (k.flag("trailed")) {
                Vec3 shooter = k.vector("to", null);
                if (shooter != null) {
                    k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), shooter, 2, 0.1D, 0.02D);
                }
            }
        }
    }

    /**
     * Killing Pen on the floor at its center. Rising: a chalk ring sweeps round at {@code radius} while the glass goes
     * up, each tick of the build a glass set a little higher in pitch, and one bell as it closes. With flag
     * {@code hold} a few dark-red motes drift up the inner face for as long as the ramp hold lasts.
     */
    static void killingPen(CueKit k) {
        Vec3 floor = k.anchor();
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        int height = Math.max(1, k.integer("height", 3));
        int spokes = Math.min(MAX_SPOKES, (int) Math.round(2.0D * Math.PI * radius));
        if (k.flag("hold")) {
            if (k.every(3)) {
                int spoke = (k.age() * 7) % Math.max(1, spokes);
                Vec3 at = floor.add(spoke(spoke, spokes).multiply(radius - 0.7D)).add(0.0D, 0.4D + (k.age() % height), 0.0D);
                k.point(k.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), at, new Vec3(0.0D, 0.02D, 0.0D));
            }
            return;
        }
        int build = Math.max(1, k.integer("build", 2));
        int swept = Math.min(spokes, (spokes * (k.age() + 1)) / Math.max(1, build));
        double alpha = 0.7D * HunterArt.fadeAfter(k.age(), build + 4, PEN_TICKS);
        for (int i = 0; i < swept && alpha > 0.0D; i++) {
            Vec3 from = floor.add(spoke(i, spokes).multiply(radius)).add(0.0D, 0.03D, 0.0D);
            Vec3 to = floor.add(spoke(i + 1, spokes).multiply(radius)).add(0.0D, 0.03D, 0.0D);
            k.mesh(i, WorldMeshes.ribbon(LINE, from, new Vec3[]{Vec3.ZERO, to.subtract(from)}, new double[]{0.05D, 0.05D})
                    .tint(CHALK).alpha(alpha));
        }
        if (k.age() < build) {
            k.sound("minecraft:block.glass.place", 0.6D, 0.8D + (0.2D * k.age()));
            for (int i = k.age(); i < spokes; i += build * 4) {
                k.point(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), floor.add(spoke(i, spokes).multiply(radius))
                        .add(0.0D, 0.2D, 0.0D), new Vec3(0.0D, 0.06D * height, 0.0D));
            }
        }
        if (k.at(build)) {
            k.sound("minecraft:block.bell.resonate", 0.5D, 1.1D);
        }
    }

    /**
     * Site Watch. By default, a snare: hide-brown root vines curl up round the caught mob's feet for the root's length.
     * Flag {@code snuff}: a creeper whose fuse went out puffs smoke and hisses out. Flag {@code spared}: a placed block a
     * blast left standing flashes a white square on its top face.
     */
    static void siteWatch(CueKit k) {
        if (k.flag("snuff")) {
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:smoke"), k.anchor(), 6, 0.25D, 0.01D);
                k.sound("minecraft:block.fire.extinguish", 0.6D, 1.1D);
            }
            return;
        }
        if (k.flag("spared")) {
            if (k.at(0)) {
                Vec3 corner = k.anchor().add(0.0D, 1.02D, 0.0D);
                CueKit.Brush white = k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.6F);
                Vec3[] edges = {corner, corner.add(1.0D, 0.0D, 0.0D), corner.add(1.0D, 0.0D, 1.0D), corner.add(0.0D, 0.0D, 1.0D)};
                for (int edge = 0; edge < edges.length; edge++) {
                    k.line(white, edges[edge], edges[(edge + 1) % edges.length], 3, Vec3.ZERO);
                }
            }
            return;
        }
        Vec3 feet = k.ground();
        int ticks = Math.max(SITE_TICKS, k.integer("ticks", SITE_TICKS));
        double grown = Math.min(1.0D, (k.age() + 1) / 4.0D);
        double alpha = 0.85D * HunterArt.fadeAfter(k.age(), ticks - 6, ticks) * k.firstPersonFade(feet);
        for (int vine = 0; vine < 3 && alpha > 0.0D; vine++) {
            Vec3 out = spoke(vine, 3).multiply(0.45D);
            Vec3 bend = CueKit.side(out).multiply(0.25D);
            Vec3[] path = {Vec3.ZERO, out.multiply(-0.4D).add(bend).add(0.0D, 0.35D * grown, 0.0D),
                    out.multiply(-0.9D).add(0.0D, 0.7D * grown, 0.0D)};
            k.mesh(vine, WorldMeshes.ribbon(MeshArt.BAND, feet.add(out), path, new double[]{0.07D, 0.05D, 0.01D})
                    .tint(HIDE).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.block(Id.minecraft("rooted_dirt")), feet.add(0.0D, 0.1D, 0.0D), 4, 0.3D, 0.04D);
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.9D);
        }
    }

    private static Vec3 spoke(int index, int count) {
        double angle = (2.0D * Math.PI * index) / Math.max(1, count);
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }
}
