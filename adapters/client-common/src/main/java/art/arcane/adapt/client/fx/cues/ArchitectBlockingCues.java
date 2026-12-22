package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Blocking: Planted Rampart, Bastion Step and Counter Volley. */
final class ArchitectBlockingCues {
    static final int RAMPART_TICKS = 14;
    static final int STEP_TICKS = 8;
    static final int VOLLEY_TICKS = 6;
    static final int MAX_SHOWN_BRICKS = 5;
    static final double BRICK_SIZE = 0.07D;
    static final double ORBIT_RADIUS = 0.42D;
    private static final Id STONE = Id.minecraft("stone");

    private ArchitectBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("planted_rampart", RAMPART_TICKS, ArchitectBlockingCues::plantedRampart);
        cues.cue("bastion_step", STEP_TICKS, ArchitectBlockingCues::bastionStep);
        cues.cue("counter_volley", VOLLEY_TICKS, ArchitectBlockingCues::counterVolley);
    }

    /**
     * Planted Rampart along its bottom edge from {@code from} to {@code to}, {@code height} rows of {@code block}. Rising,
     * a skirt of the block's dust ripples from the first column to the last over eight ticks with its place {@code sound};
     * with flag {@code fold} every row sheds its crumbs at once with the break sound. With flag {@code reflect} the anchor
     * is the struck face, facing {@code normal}: a pale glass ring flashes on it with the shield block sound.
     */
    static void plantedRampart(CueKit k) {
        if (k.flag("reflect")) {
            Vec3 normal = k.vector("normal", k.heading()).normalize();
            if (k.at(0)) {
                k.disc(k.dust(SkillMaterial.BLOCKING_GLASS, 0.6F), k.anchor(), normal, 0.25D, k.count(8), 0.04D, 0.02D);
                k.point(k.brush("adapt:steel_spark", "minecraft:electric_spark"), k.anchor(), normal.multiply(0.05D));
                k.sound("minecraft:item.shield.block", 0.8D, 1.3D);
            }
            return;
        }
        Vec3 from = k.vector("from", k.anchor());
        Vec3 to = k.vector("to", k.anchor());
        int height = Math.max(1, k.integer("height", 3));
        Id sound = k.id("sound", Id.minecraft("block.stone.place"));
        CueKit.Brush grit = k.block(k.id("block", STONE));
        Vec3 span = to.subtract(from);
        int columns = Math.max(1, (int) Math.round(span.length()) + 1);
        if (k.flag("fold")) {
            if (k.at(0)) {
                for (int row = 0; row < height; row++) {
                    k.line(grit, from.add(0.0D, row + 0.5D, 0.0D), to.add(0.0D, row + 0.5D, 0.0D), k.count(columns * 2),
                            new Vec3(0.0D, -0.05D, 0.0D));
                }
                k.sound(sound, k.anchor(), 0.7D, 1.0D);
            }
            return;
        }
        if (k.at(0)) {
            k.sound(sound, k.anchor(), 0.9D, 0.9D);
        }
        int age = k.age();
        if (age > 8) {
            return;
        }
        Vec3 at = columns == 1 ? from : from.add(span.multiply(age / 8.0D));
        Vec3 out = CueKit.side(span.lengthSquared() < 1.0E-6D ? k.heading() : CueKit.flat(span));
        k.ring(grit, at.add(0.0D, 0.05D, 0.0D), 0.55D, k.count(5), 0.05D, 0.04D);
        k.point(grit, at.add(out.multiply(0.55D)).add(0.0D, height * 0.5D, 0.0D), out.multiply(0.04D));
    }

    /**
     * Bastion Step at the column's base. Rising, chips of {@code block} puff out round the base with its place
     * {@code sound}; with flag {@code sink} a softer settle of dust and the step sound as the top block drops away.
     */
    static void bastionStep(CueKit k) {
        CueKit.Brush grit = k.block(k.id("block", STONE));
        Id sound = k.id("sound", Id.minecraft("block.stone.place"));
        int height = Math.max(1, k.integer("height", 1));
        if (k.flag("sink")) {
            if (k.at(0)) {
                k.ring(grit, k.anchor().add(0.0D, height + 0.05D, 0.0D), 0.5D, k.count(6), 0.02D, -0.02D);
                k.sound(sound, k.anchor(), 0.6D, 0.8D);
            }
            return;
        }
        if (k.at(0)) {
            k.ring(grit, k.anchor().add(0.0D, 0.05D, 0.0D), 0.6D, k.count(10), 0.08D, 0.05D);
            k.sound(sound, k.anchor(), 0.9D, 0.9D);
        }
        if (k.at(2)) {
            k.ring(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.5F), k.anchor().add(0.0D, height, 0.0D), 0.55D, k.count(6), 0.03D, 0.0D);
        }
    }

    /**
     * Counter Volley. Attached to the player, {@code count} small blocks of {@code block} circle the shield arm
     * ({@code main} when the shield is in the main hand). One-shot with flag {@code fire} at the shield face: a stone
     * throw whoosh and a puff of the block's dust as the volley leaves.
     */
    static void counterVolley(CueKit k) {
        Id block = k.id("block", STONE);
        if (k.flag("fire")) {
            if (k.at(0)) {
                k.scatter(k.block(block), k.anchor(), k.count(6), 0.15D, 0.06D);
                k.sound("minecraft:entity.witch.throw", 0.9D, 0.8D);
            }
            return;
        }
        int count = Math.min(MAX_SHOWN_BRICKS, Math.max(1, k.integer("count", 1)));
        Vec3 center = k.attached() ? k.shieldPoint(k.flag("main")) : k.anchor();
        Id texture = TradeArt.blockTexture(block);
        double turn = k.age() * 0.18D;
        for (int brick = 0; brick < count; brick++) {
            double angle = turn + (brick * Math.PI * 2.0D / count);
            Vec3 at = center.add(Math.cos(angle) * ORBIT_RADIUS, 0.12D * Math.sin(angle * 2.0D), Math.sin(angle) * ORBIT_RADIUS);
            double fade = k.firstPersonFade(at) * k.envelope(3, 0);
            k.mesh(brick, WorldMeshes.lathe(texture, at, new double[]{0.0D, BRICK_SIZE, BRICK_SIZE, 0.0D},
                            new double[]{BRICK_SIZE, BRICK_SIZE, -BRICK_SIZE, -BRICK_SIZE})
                    .segments(4).turn(angle).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(fade));
        }
    }
}
