package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Hunter: Headwall, Trophy Hall and Marking Stone. */
final class ArchitectHunterCues {
    static final int WALL_TICKS = 14;
    static final int HALL_TICKS = 10;
    static final int STONE_TICKS = 8;
    static final int RISE_TICKS = 6;
    static final int MAX_SHOWN_CLODS = 5;
    static final double CLOD_SIZE = 0.3D;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id STONE = Id.minecraft("stone");

    private ArchitectHunterCues() {
    }

    static void register(CueSet cues) {
        cues.cue("headwall", WALL_TICKS, ArchitectHunterCues::headwall);
        cues.cue("trophy_hall", HALL_TICKS, ArchitectHunterCues::trophyHall);
        cues.cue("marking_stone", STONE_TICKS, ArchitectHunterCues::markingStone);
    }

    /**
     * Headwall along its bottom edge from {@code from} to {@code to}, {@code height} rows of {@code block}. Rising, up to
     * five clods of the ground swell up along the edge over six ticks with chips of {@code block} and a low gravel grind.
     * With flag {@code fold} every row sheds its crumbs at once and the wall's step {@code sound} plays.
     */
    static void headwall(CueKit k) {
        Vec3 from = k.vector("from", k.anchor());
        Vec3 to = k.vector("to", k.anchor());
        int height = Math.max(1, k.integer("height", 2));
        CueKit.Brush grit = k.block(k.id("block", DIRT));
        Vec3 span = to.subtract(from);
        int columns = Math.max(1, (int) Math.round(span.length()) + 1);
        if (k.flag("fold")) {
            if (k.at(0)) {
                for (int row = 0; row < height; row++) {
                    k.line(grit, from.add(0.0D, row + 0.5D, 0.0D), to.add(0.0D, row + 0.5D, 0.0D), k.count(columns * 2),
                            new Vec3(0.0D, -0.05D, 0.0D));
                }
                k.sound(k.id("sound", Id.minecraft("block.gravel.step")), k.anchor(), 0.7D, 0.9D);
            }
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.hit", 0.9D, 0.5D);
            k.line(grit, from.add(0.0D, 0.1D, 0.0D), to.add(0.0D, 0.1D, 0.0D), k.count(columns * 3), new Vec3(0.0D, 0.08D, 0.0D));
        }
        if (k.age() <= RISE_TICKS) {
            double risen = Shells.ease((k.age() + 1.0D) / (RISE_TICKS + 1.0D));
            Id texture = TradeArt.blockTexture(k.id("block", DIRT));
            int shown = Math.min(columns, MAX_SHOWN_CLODS);
            for (int clod = 0; clod < shown; clod++) {
                double share = shown == 1 ? 0.0D : clod / (shown - 1.0D);
                Vec3 at = from.add(span.multiply(share)).add(0.0D, -0.5D + height * risen * 0.5D, 0.0D);
                k.mesh(clod, WorldMeshes.lathe(texture, at, new double[]{0.0D, CLOD_SIZE, CLOD_SIZE, 0.0D},
                                new double[]{CLOD_SIZE, CLOD_SIZE, -CLOD_SIZE, -CLOD_SIZE})
                        .segments(5).turn(clod + k.age() * 0.4D).alpha(Math.min(1.0D, (RISE_TICKS + 1.0D - k.age()) / 3.0D)));
            }
        }
    }

    /**
     * Trophy Hall at the frame. A mount glints: a small ring of bone dust rises round the frame with a soft chime, wider
     * with flag {@code head}. With flag {@code strike} the anchor is the struck mob and a few crit sparks show on it.
     */
    static void trophyHall(CueKit k) {
        if (k.flag("strike")) {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), k.count(3), 0.2D, 0.05D);
            }
            return;
        }
        double radius = k.flag("head") ? 0.6D : 0.4D;
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.HUNTER_BONE, 0.6F), k.anchor(), radius, k.count(8), 0.02D, 0.04D);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.4D);
        }
        if (k.at(2)) {
            k.point(k.brush("adapt:steel_spark", "minecraft:electric_spark"), k.anchor().add(0.0D, 0.3D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
        }
    }

    /**
     * Marking Stone on the marked mob's back. A chalk smudge of {@code block} chips pats onto it and a ring of blood dust
     * tightens round it, with {@code stacks} more specks when a hunting ramp opened.
     */
    static void markingStone(CueKit k) {
        CueKit.Brush chalk = k.block(k.id("block", STONE));
        if (k.at(0)) {
            k.scatter(chalk, k.anchor(), k.count(5 + Math.min(5, k.integer("stacks", 0))), 0.15D, 0.03D);
            k.sound("minecraft:block.stone.hit", 0.5D, 1.6D);
        }
        if (k.age() <= 4) {
            k.ring(k.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), k.anchor(), 0.5D - 0.08D * k.age(), k.count(6), 0.0D, 0.0D);
        }
    }
}
