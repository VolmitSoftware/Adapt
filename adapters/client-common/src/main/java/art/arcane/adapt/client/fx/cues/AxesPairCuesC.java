package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Axes leads with Architect: Transplant, Thrown Wall and Throwline. */
final class AxesPairCuesC {
    static final int WALL_TICKS = 12;
    static final int LINE_TICKS = 14;
    static final int MAX_LINE = 48;
    static final int MAX_SEGMENTS = 12;
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int MORTAR = SkillMaterial.ARCHITECT_MORTAR.packed();
    private static final Id LINE = Shells.texture("line");
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
    private static final Id COBBLE = Id.minecraft("cobblestone");
    private static final double GHOST_ALPHA = 0.3D;

    private AxesPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.timed("transplant", 40, AxesPairCuesC::transplant);
        cues.cue("thrown_wall", WALL_TICKS, AxesPairCuesC::thrownWall);
        cues.cue("throwline", LINE_TICKS, AxesPairCuesC::throwline);
    }

    /**
     * Transplant at the base of the tree. Shown: a faint ghost of the tree, a bark trunk column {@code trunk} tall and a
     * leaf hull {@code crown} wide up to {@code height}, over a chalk ring on the ground. With flag {@code rise}, a chalk
     * build ring climbs from the base to the top over {@code ticks}, bark chips falling where it passes, with a soft wood
     * place for each layer and a leaf place once it reaches the canopy.
     */
    static void transplant(CueKit k) {
        Vec3 base = k.anchor().add(0.5D, 0.0D, 0.5D);
        int height = Math.max(1, Math.min(64, k.integer("height", 6)));
        int trunk = Math.max(1, Math.min(height, k.integer("trunk", height)));
        double crown = Math.max(1.0D, Math.min(12.0D, k.number("crown", 2.0D)));
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        Id log = k.id("log", OAK_LOG);
        Id leaves = k.id("leaves", OAK_LEAVES);
        double fade = k.envelope(3, 6);
        k.mesh(0, WorldMeshes.disc(LINE, base.add(0.0D, 0.03D, 0.0D), 0.9D, 1.0D).segments(24).tint(CHALK).alpha(0.7D * fade));
        if (!k.flag("rise")) {
            double ghost = GHOST_ALPHA * fade * k.nearCamera(base.add(0.0D, trunk * 0.5D, 0.0D));
            k.mesh(1, WorldMeshes.band(TradeArt.blockTexture(log), base, 0.3D, 0.0D, trunk).segments(8).alpha(ghost));
            double low = Math.max(1.0D, trunk - 2.0D);
            k.mesh(2, WorldMeshes.band(TradeArt.blockTexture(leaves), base, crown, low, height).segments(16)
                    .tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(ghost));
            k.mesh(3, WorldMeshes.disc(TradeArt.blockTexture(leaves), base.add(0.0D, height, 0.0D), 0.0D, crown).segments(16)
                    .tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(ghost));
            if (k.every(8)) {
                k.point(k.block(leaves), base.add(0.0D, height - 0.5D, 0.0D), new Vec3(0.0D, -0.02D, 0.0D));
            }
            return;
        }
        double share = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        double level = height * share;
        if (share < 1.0D) {
            double radius = level < trunk ? 0.6D : crown;
            k.mesh(1, WorldMeshes.band(LINE, base.add(0.0D, level, 0.0D), radius, -0.05D, 0.05D).segments(16).tint(CHALK)
                    .alpha(0.8D * k.nearCamera(base.add(0.0D, level, 0.0D))));
        }
        int layer = (int) Math.floor(level);
        int before = (int) Math.floor(height * Math.min(1.0D, (double) k.age() / ticks));
        if (k.age() == 0 || layer > before) {
            boolean leafy = layer >= trunk;
            k.sound(Id.minecraft(leafy ? "block.grass.place" : "block.wood.place"), base.add(0.0D, layer, 0.0D), 0.5D, 0.9D + 0.02D * layer);
            if (!leafy) {
                k.point(k.block(log), base.add(0.35D, layer + 0.5D, 0.0D), new Vec3(0.04D, -0.05D, 0.0D));
            }
        }
    }

    /**
     * Thrown Wall from one end of its base, {@code width} blocks along {@code along} and {@code height} tall, of
     * {@code block}. Raised: a mortar dust line shoots along the ground at the base, then chips of the block rise up the
     * face bottom row first, with the stone place. With flag {@code dissolve}: the wall's block crumbles round the anchor
     * and a soft chime sounds as the blocks fly home.
     */
    static void thrownWall(CueKit k) {
        Id block = k.id("block", COBBLE);
        Vec3 base = k.anchor();
        if (k.flag("dissolve")) {
            if (k.at(0)) {
                for (int i = 0; i < 6; i++) {
                    double turn = Math.PI * 2.0D * i / 6.0D;
                    k.point(k.block(block), base.add(Math.cos(turn) * 0.6D, 0.8D, Math.sin(turn) * 0.6D), new Vec3(0.0D, -0.08D, 0.0D));
                }
                k.sound("minecraft:block.stone.break", 0.6D, 1.0D);
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.2D);
            }
            return;
        }
        Vec3 along = CueKit.flat(k.vector("along", new Vec3(1.0D, 0.0D, 0.0D)));
        along = along.lengthSquared() < 1.0E-6D ? new Vec3(1.0D, 0.0D, 0.0D) : along.normalize();
        int width = Math.max(1, Math.min(16, k.integer("width", 5)));
        int height = Math.max(1, Math.min(8, k.integer("height", 3)));
        double shot = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        Vec3 mid = base.add(along.multiply(width * shot * 0.5D)).add(0.0D, 0.04D, 0.0D);
        k.mesh(0, WorldMeshes.card(LINE, mid, new double[]{0.12D, 0.12D}, new double[]{width * shot * 0.5D, -width * shot * 0.5D})
                .axis(along).across(CueKit.side(along)).tint(MORTAR).alpha(0.8D * k.envelope(1, 6)));
        int row = k.age() - 2;
        if (row >= 0 && row < height) {
            for (int column = 0; column < width; column += 2) {
                Vec3 face = base.add(along.multiply(column + 0.5D)).add(0.0D, row + 0.1D, 0.0D);
                k.point(k.block(block), face, new Vec3(0.0D, 0.06D, 0.0D));
            }
            k.sound(Id.minecraft("block.stone.place"), base.add(along.multiply(width * 0.5D)).add(0.0D, row, 0.0D), 0.8D, 0.9D);
        }
    }

    /**
     * Throwline from the start cell to {@code to}, {@code length} blocks of {@code block} laid over {@code ticks}. A chalk
     * line snaps out along the path and fades; blocks of the material puff from the thrower outward as they are laid,
     * each with its place sound; the axe thunks into the far block.
     */
    static void throwline(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from.add(0.0D, 0.0D, 4.0D));
        int length = Math.max(1, Math.min(MAX_LINE, k.integer("length", 8)));
        int ticks = Math.max(1, k.integer("ticks", 4));
        Id block = k.id("block", COBBLE);
        Vec3 path = to.subtract(from);
        double total = path.length();
        if (total < 1.0E-3D) {
            return;
        }
        Vec3 along = path.multiply(1.0D / total);
        Vec3 across = Math.abs(along.y()) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(along);
        int segments = Math.max(1, Math.min(MAX_SEGMENTS, (int) Math.ceil(total / 4.0D)));
        double grown = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        double piece = total * grown / segments;
        double alpha = 0.8D * k.envelope(1, 8);
        for (int i = 0; i < segments; i++) {
            Vec3 center = from.add(along.multiply((i + 0.5D) * piece));
            k.mesh(i, WorldMeshes.card(LINE, center, new double[]{0.05D, 0.05D}, new double[]{piece * 0.5D, -piece * 0.5D})
                    .axis(along).across(across).tint(CHALK).alpha(alpha * k.nearCamera(center)));
        }
        int perTick = Math.max(1, (int) Math.ceil(length / (double) ticks));
        if (k.age() < ticks) {
            int first = k.age() * perTick;
            for (int cell = first; cell < Math.min(length, first + perTick); cell += 3) {
                Vec3 at = from.add(along.multiply(total * cell / Math.max(1.0D, length - 1.0D)));
                k.point(k.block(block), at, new Vec3(0.0D, 0.04D, 0.0D));
            }
            k.sound(Id.minecraft("block.stone.place"), from.add(along.multiply(total * Math.min(1.0D, (first + 1.0D) / length))), 0.7D, 1.0D);
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.wood.hit"), to, 0.8D, 0.8D);
        }
    }
}
