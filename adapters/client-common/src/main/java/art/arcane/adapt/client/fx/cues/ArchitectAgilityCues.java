package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Agility: Free Climb, Skirmisher's Brick and Slide Wall. */
final class ArchitectAgilityCues {
    static final int CLIMB_TICKS = 10;
    static final int REFUND_TICKS = 8;
    static final int WALL_TICKS = 10;
    private static final Id STONE = Id.minecraft("stone");

    private ArchitectAgilityCues() {
    }

    static void register(CueSet cues) {
        cues.cue("free_climb", CLIMB_TICKS, ArchitectAgilityCues::freeClimb);
        cues.cue("skirmish_trail", 1, ArchitectAgilityCues::skirmishTrail);
        cues.cue("skirmish_refund", REFUND_TICKS, ArchitectAgilityCues::skirmishRefund);
        cues.cue("slide_wall", WALL_TICKS, ArchitectAgilityCues::slideWall);
    }

    /**
     * Free Climb at the wall face level with the hands, facing out along {@code normal}. A latch knocks a few chips of
     * the held {@code block} off the face at both hands with that block's {@code sound}; with flag {@code launch} a pale
     * air ring spreads across the face and a puff of chalk is left where the feet pushed off.
     */
    static void freeClimb(CueKit k) {
        Vec3 normal = CueKit.flat(k.vector("normal", k.heading())).normalize();
        Id sound = k.id("sound", Id.minecraft("block.stone.hit"));
        Vec3 face = k.anchor().add(normal.multiply(0.03D));
        if (k.flag("launch")) {
            ElementLooks.ring(k, 0, face, normal, 0.15D, 0.75D, SkillMaterial.AGILITY_AIR.packed());
            if (k.at(0)) {
                k.disc(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), face.add(0.0D, -0.8D, 0.0D), normal, 0.3D, 6, 0.03D, 0.02D);
                k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.4D);
            }
            return;
        }
        Id block = k.id("block", STONE);
        Vec3 side = CueKit.side(normal);
        for (int hand = 0; hand < 2; hand++) {
            Vec3 at = face.add(side.multiply(hand == 0 ? 0.3D : -0.3D));
            TradeArt.chipsOut(k, hand * 4, at, normal, block, TradeArt.Chips.thrown(3, 0.06D).size(0.03D, 0.06D), k.age(),
                    CLIMB_TICKS);
        }
        if (k.at(0)) {
            k.sound(sound, face, 0.4D, 1.2D);
        }
    }

    /** A thrown {@code block} in flight on the run: crumbs of the block and a thin air streak left behind it. */
    static void skirmishTrail(CueKit k) {
        Vec3 heading = k.heading();
        k.point(k.block(k.id("block", STONE)), k.anchor(), heading.multiply(-0.12D));
        if (k.every(2)) {
            k.streak(k.brush("adapt:speedline", "minecraft:cloud"), k.anchor(), heading.multiply(-0.4D));
        }
    }

    /** A mid-air hit gave a charge back: a small pale air ring and one white spark at the feet, and a soft whoosh. */
    static void skirmishRefund(CueKit k) {
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.AGILITY_AIR, 0.5F), k.at(0.0D, 0.05D, 0.0D), 0.25D, 6, 0.06D, 0.02D);
            k.point(k.brush("adapt:steel_spark", "minecraft:electric_spark"), k.at(0.0D, 0.1D, 0.0D), new Vec3(0.0D, 0.05D, 0.0D));
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.25D, 1.6D);
        }
    }

    /**
     * Slide Wall at the middle of the wall's bottom edge, the wall facing {@code direction}, {@code width} by
     * {@code height} of {@code block}. Rising, a skirt of the block's dust kicks out both sides of the base with its place
     * {@code sound}, then off the top row two ticks later; with flag {@code crumble} every row sheds its crumbs as the wall
     * folds away with its break sound.
     */
    static void slideWall(CueKit k) {
        Vec3 facing = CueKit.flat(k.vector("direction", k.heading())).normalize();
        Vec3 across = CueKit.side(facing);
        int width = Math.max(1, k.integer("width", 3));
        int height = Math.max(1, k.integer("height", 2));
        Vec3 left = k.anchor().add(across.multiply(-width / 2.0D));
        Vec3 right = k.anchor().add(across.multiply(width / 2.0D));
        Id sound = k.id("sound", Id.minecraft("block.stone.place"));
        CueKit.Brush grit = k.block(k.id("block", STONE));
        if (k.flag("crumble")) {
            if (k.at(0)) {
                for (int row = 0; row < height; row++) {
                    k.line(grit, left.add(0.0D, row + 0.5D, 0.0D), right.add(0.0D, row + 0.5D, 0.0D), k.count(width * 2),
                            new Vec3(0.0D, -0.05D, 0.0D));
                }
                k.sound(sound, k.anchor(), 0.6D, 1.0D);
            }
            if (k.at(3)) {
                skirt(k, grit, left, right, facing, width);
            }
            return;
        }
        if (k.at(0)) {
            skirt(k, grit, left, right, facing, width);
            k.sound(sound, k.anchor(), 0.8D, 0.9D);
        }
        if (k.at(2)) {
            skirt(k, grit, left.add(0.0D, height - 1.0D, 0.0D), right.add(0.0D, height - 1.0D, 0.0D), facing, width);
        }
    }

    private static void skirt(CueKit k, CueKit.Brush grit, Vec3 left, Vec3 right, Vec3 facing, int width) {
        for (int side = -1; side <= 1; side += 2) {
            Vec3 out = facing.multiply(side * 0.55D).add(0.0D, 0.05D, 0.0D);
            k.line(grit, left.add(out), right.add(out), k.count(width * 2), facing.multiply(side * 0.04D).add(0.0D, 0.03D, 0.0D));
        }
    }
}
