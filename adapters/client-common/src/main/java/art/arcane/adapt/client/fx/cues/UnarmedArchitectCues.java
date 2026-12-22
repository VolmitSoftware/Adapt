package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Unarmed leading Architect: the bare-hand action in linen, the raised tinted glass and its mortar footing in
 * Architect's chalk and mortar.
 */
final class UnarmedArchitectCues {
    static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    static final int MORTAR = SkillMaterial.ARCHITECT_MORTAR.packed();
    static final int RING_TICKS = 20;
    static final int WALL_TICKS = 14;
    static final int SLAM_TICKS = 10;
    /** Ticks one glass column takes to rise, and to fade once risen. */
    private static final int RISE = 3;
    private static final int FADE = 4;
    private static final int MAX_SPOKES = 48;
    private static final Id STONE = Id.minecraft("stone");

    private UnarmedArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.cue("brick_ring", RING_TICKS, UnarmedArchitectCues::brickRing);
        cues.cue("backstop", WALL_TICKS, UnarmedArchitectCues::backstop);
        cues.cue("hard_walls", SLAM_TICKS, UnarmedArchitectCues::hardWalls);
    }

    /**
     * Brick Ring: a linen dent at the ring's middle, then a chalk glass sheet that rises column by column round the
     * ring with a mortar line laid at its foot and mortar dust kicked up where each column breaks the ground.
     */
    static void brickRing(CueKit k) {
        Vec3 floor = k.ground();
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        double height = Math.max(1, k.integer("height", 3));
        int build = Math.max(1, k.integer("build", 4));
        int spokes = Math.min(MAX_SPOKES, (int) Math.round(2.0D * Math.PI * radius));
        double segment = (2.0D * Math.PI * radius) / spokes;
        UnarmedArt.dent(k, 0, floor.add(0.0D, CueKit.GROUND_LIFT, 0.0D), Vec3.UP, 0.2D, 0.9D, 4, 0.06D, UnarmedArt.LINEN,
                0.6D * k.firstPersonFade(floor), 10);
        double line = 0.6D * (1.0D - Math.max(0.0D, (k.age() - (RING_TICKS - FADE * 2.0D)) / (FADE * 2.0D)));
        for (int i = 0; i < spokes; i++) {
            int start = (i * build) / spokes;
            int age = k.age() - start;
            if (age < 0) {
                continue;
            }
            Vec3 out = spoke(i, spokes);
            Vec3 tangent = CueKit.side(out);
            Vec3 foot = floor.add(out.multiply(radius));
            k.mesh(1 + i, UnarmedArt.card(foot.add(0.0D, CueKit.GROUND_LIFT, 0.0D), tangent, out, segment, 0.12D)
                    .tint(MORTAR).alpha(line));
            double rise = Shells.ease(Math.min(1.0D, (age + 1.0D) / RISE));
            double sheet = 0.45D * (1.0D - Math.max(0.0D, (age - RISE) / (double) FADE));
            if (sheet > 0.0D) {
                double tall = height * rise;
                k.mesh(1 + MAX_SPOKES + i, UnarmedArt.card(foot.add(0.0D, tall * 0.5D, 0.0D), Vec3.UP, tangent, tall, segment)
                        .tint(CHALK).alpha(sheet * k.firstPersonFade(foot)));
            }
            if (age == 0 && i % 2 == 0) {
                k.point(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), foot.add(0.0D, 0.1D, 0.0D), out.multiply(0.03D).add(0.0D, 0.04D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.place", 0.9D, 0.9D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.stone.place", 0.7D, 0.8D);
        }
    }

    /**
     * Backstop: a chalk glass sheet sweeps up from the wall's middle out to both ends, a mortar line sets along its foot
     * and a puff of mortar dust kicks off the ground on the side facing the clapper.
     */
    static void backstop(CueKit k) {
        Vec3 floor = k.ground();
        Vec3 facing = CueKit.flat(k.vector("direction", new Vec3(0.0D, 0.0D, -1.0D)));
        Vec3 normal = facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0.0D, 0.0D, -1.0D);
        Vec3 side = CueKit.side(normal);
        int width = Math.max(1, k.integer("width", 5));
        double height = Math.max(1, k.integer("height", 3));
        double line = 0.6D * (1.0D - Math.max(0.0D, (k.age() - (WALL_TICKS - FADE * 2.0D)) / (FADE * 2.0D)));
        Vec3 face = floor.add(normal.multiply(0.5D));
        k.mesh(0, UnarmedArt.card(face.add(0.0D, CueKit.GROUND_LIFT, 0.0D), side, normal, width, 0.12D).tint(MORTAR).alpha(line));
        for (int column = 0; column < width; column++) {
            double offset = column - ((width - 1) / 2.0D);
            int age = k.age() - (int) Math.round(Math.abs(offset));
            if (age < 0) {
                continue;
            }
            double rise = Shells.ease(Math.min(1.0D, (age + 1.0D) / RISE));
            double sheet = 0.45D * (1.0D - Math.max(0.0D, (age - RISE) / (double) FADE));
            if (sheet <= 0.0D) {
                continue;
            }
            Vec3 foot = face.add(side.multiply(offset));
            double tall = height * rise;
            k.mesh(1 + column, UnarmedArt.card(foot.add(0.0D, tall * 0.5D, 0.0D), Vec3.UP, side, tall, 1.0D)
                    .tint(CHALK).alpha(sheet * k.firstPersonFade(foot)));
        }
        if (k.at(0)) {
            CueKit.Brush dust = k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.8F);
            for (int mote = 0; mote < 4; mote++) {
                k.point(dust, face.add(side.multiply((mote - 1.5D) * width / 4.0D)).add(0.0D, 0.1D, 0.0D),
                        normal.multiply(0.05D).add(0.0D, 0.03D, 0.0D));
            }
            k.sound("minecraft:block.amethyst_block.place", 0.8D, 1.0D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.stone.place", 0.7D, 0.7D);
        }
    }

    /**
     * Hard Walls: a linen impact ring opens on the struck face, three short chalk cracks run out across it, and chips
     * of the struck block burst back off the face.
     */
    static void hardWalls(CueKit k) {
        Vec3 contact = k.anchor();
        Vec3 into = k.vector("direction", new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 normal = into.lengthSquared() > 1.0E-6D ? into.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 across = CueKit.side(normal);
        Vec3 up = normal.cross(across).lengthSquared() > 1.0E-6D ? normal.cross(across).normalize() : Vec3.UP;
        Vec3 face = contact.subtract(normal.multiply(0.02D));
        double near = k.firstPersonFade(face);
        double force = Math.min(1.0D, 0.5D + k.number("speed", 1.0D) / 4.0D);
        UnarmedArt.dent(k, 0, face, normal, 0.1D, 0.55D * force, 3, 0.05D, UnarmedArt.LINEN, 0.9D * near, 8);
        double crack = 0.8D * near * (1.0D - k.age() / (double) SLAM_TICKS);
        double reach = (0.25D + 0.25D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 3.0D))) * force;
        for (int i = 0; i < 3; i++) {
            double angle = Math.toRadians(25.0D + i * 120.0D + k.seed() % 30L);
            Vec3 along = across.multiply(Math.cos(angle)).add(up.multiply(Math.sin(angle)));
            k.mesh(1 + i, UnarmedArt.card(face.add(along.multiply(reach * 0.5D)), along, along.cross(normal), reach, 0.03D)
                    .tint(CHALK).alpha(crack));
        }
        if (k.at(0)) {
            if (near > 0.0D) {
                k.cone(k.block(k.id("block", STONE)), face, normal.multiply(-1.0D), 50.0D, 6, 0.08D, 0.18D);
            }
            k.sound("minecraft:block.stone.break", 0.9D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.player.attack.crit", 0.6D, 0.9D);
        }
    }

    private static Vec3 spoke(int index, int count) {
        double angle = (2.0D * Math.PI * index) / count;
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }
}
