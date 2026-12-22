package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Architect: Floodgate's draining basin, Mason's Trident's thrown square and Pier Driver's piles. */
final class SeaborneArchitectCues {
    static final int FLOODGATE_TICKS = 40;
    static final int TRIDENT_TICKS = 12;
    static final int PIER_TICKS = 14;
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int MORTAR = SkillMaterial.ARCHITECT_MORTAR.packed();
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final Id STONE = Id.minecraft("stone");
    private static final double EDGE = 0.05D;
    private static final int OUTLINE_SLOT = 0;
    private static final int SHEET_SLOT = 4;
    private static final int SPLASH_SLOT = 5;
    private static final int CHIP_SLOT = 10;

    private SeaborneArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.timed("floodgate", FLOODGATE_TICKS, SeaborneArchitectCues::floodgate);
        cues.cue("masons_trident", TRIDENT_TICKS, SeaborneArchitectCues::masonsTrident);
        cues.cue("pier_driver", PIER_TICKS, SeaborneArchitectCues::pierDriver);
    }

    // Floodgate

    /**
     * The chalk rectangle lights on the footprint at the water line, and a sheet of water the size of the footprint sinks
     * through the drained depth over the job, or rises through it on a flood, throwing splashes and bubbles at its edge.
     * The bucket sound opens the job; a stone place follows when the drain raises walls.
     */
    static void floodgate(CueKit k) {
        Vec3 min = k.vector("min", k.anchor());
        Vec3 max = k.vector("max", k.anchor());
        double drop = Math.max(0.0D, k.number("drop", 1.0D));
        boolean flood = k.flag("flood");
        double fade = k.envelope(3, 8);
        double run = Shells.ease((k.age() + 1.0D) / Math.max(1, k.lifetime()));
        double width = Math.max(1.0D, max.x() - min.x());
        double length = Math.max(1.0D, max.z() - min.z());
        double top = min.y();
        rectangle(k, min.add(0.0D, 0.02D, 0.0D), width, length, 0.7D * fade);
        double level = flood ? top - drop + drop * run : top - drop * run;
        Vec3 middle = new Vec3(min.x() + width / 2.0D, level - 0.05D, min.z() + length / 2.0D);
        k.mesh(SHEET_SLOT, WorldMeshes.box(middle, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(width, 0.1D, length), Quat.IDENTITY))
                .tint(WATER).alpha(0.4D * fade));
        if (k.every(4)) {
            double along = k.random().nextDouble();
            Vec3 edge = k.random().nextBoolean()
                    ? new Vec3(min.x() + width * along, level, k.random().nextBoolean() ? min.z() : min.z() + length)
                    : new Vec3(k.random().nextBoolean() ? min.x() : min.x() + width, level, min.z() + length * along);
            k.scatter(k.brush("minecraft:splash"), edge, k.count(3), 0.3D, 0.08D);
            k.scatter(k.brush("minecraft:bubble_pop"), edge.add(0.0D, -0.3D, 0.0D), k.count(2), 0.3D, 0.02D);
        }
        if (k.at(0)) {
            k.sound(flood ? "minecraft:item.bucket.empty" : "minecraft:item.bucket.fill", 0.7D, flood ? 0.8D : 0.6D);
        }
        if (k.integer("walls", 0) > 0 && k.at(3)) {
            k.sound("minecraft:block.stone.place", 0.8D, 0.9D);
        }
    }

    /** Four chalk bars round the footprint, {@code width} by {@code length} from {@code corner}. */
    private static void rectangle(CueKit k, Vec3 corner, double width, double length, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        bar(k, OUTLINE_SLOT, corner.add(width / 2.0D, 0.0D, 0.0D), new Vec3(width, EDGE, EDGE), alpha);
        bar(k, OUTLINE_SLOT + 1, corner.add(width / 2.0D, 0.0D, length), new Vec3(width, EDGE, EDGE), alpha);
        bar(k, OUTLINE_SLOT + 2, corner.add(0.0D, 0.0D, length / 2.0D), new Vec3(EDGE, EDGE, length), alpha);
        bar(k, OUTLINE_SLOT + 3, corner.add(width, 0.0D, length / 2.0D), new Vec3(EDGE, EDGE, length), alpha);
    }

    private static void bar(CueKit k, int slot, Vec3 center, Vec3 size, double alpha) {
        k.mesh(slot, WorldMeshes.box(center, new Transform(Vec3.ZERO, Quat.IDENTITY, size, Quat.IDENTITY)).tint(CHALK).alpha(alpha));
    }

    // Mason's Trident

    /**
     * A crown of spray on the struck face with chips of the laid block thrown out of it, then a mortar shell the size of
     * the laid square grows out of the face to a block's depth as the blocks rise. The splash is heard first, the stone
     * set a few ticks later.
     */
    static void masonsTrident(CueKit k) {
        Vec3 normal = k.vector("normal", Vec3.UP);
        Vec3 out = normal.lengthSquared() > 1.0E-6D ? normal.normalize() : Vec3.UP;
        int side = Math.max(1, k.integer("side", 3));
        int laid = Math.max(0, k.integer("laid", side * side));
        Id block = k.id("block", STONE);
        Vec3 face = k.anchor();
        if (k.age() < 6) {
            ElementLooks.splash(k, SPLASH_SLOT, face, 0.3D + 0.05D * k.age(), 0.5D, (1.0D - k.age() / 6.0D) * k.firstPersonFade(face));
        }
        TradeArt.chipsOut(k, CHIP_SLOT, face, out, block, TradeArt.Chips.settle(Math.min(8, 2 + laid / 3), 0.1D, 0.08D,
                k.ground().y()), k.age(), k.lifetime());
        double grow = Shells.ease((k.age() + 1.0D) / 6.0D);
        double depth = Math.max(0.05D, grow);
        Vec3 size = new Vec3(Math.abs(out.x()) > 0.5D ? depth : side, Math.abs(out.y()) > 0.5D ? depth : side,
                Math.abs(out.z()) > 0.5D ? depth : side);
        k.mesh(OUTLINE_SLOT, WorldMeshes.box(face.add(out.multiply(depth / 2.0D)),
                new Transform(Vec3.ZERO, Quat.IDENTITY, size.add(0.04D, 0.04D, 0.04D), Quat.IDENTITY))
                .tint(MORTAR).alpha(0.35D * k.envelope(1, 6)));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.splash", 0.6D, 1.3D);
        }
        if (k.at(3) && laid > 0) {
            k.sound("minecraft:block.stone.place", 0.8D, 0.9D);
        }
    }

    // Pier Driver

    /**
     * A burst of bubbles where the pile lands on the seabed, chips of its block settling round its foot, and a mortar
     * shell climbing from the seabed to the surface over the pile's height. The first pile of a placement plays a
     * muffled stone place.
     */
    static void pierDriver(CueKit k) {
        Vec3 foot = k.anchor();
        int height = Math.max(1, k.integer("height", 1));
        Id block = k.id("block", STONE);
        double climb = Shells.ease((k.age() + 1.0D) / 8.0D) * height;
        k.mesh(OUTLINE_SLOT, WorldMeshes.box(foot.add(0.0D, climb / 2.0D, 0.0D),
                new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(1.06D, Math.max(0.05D, climb), 1.06D), Quat.IDENTITY))
                .tint(MORTAR).alpha(0.35D * k.envelope(1, 6)));
        TradeArt.chipsOut(k, CHIP_SLOT, foot.add(0.0D, 0.1D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.settle(4, 0.06D, 0.06D, foot.y()), k.age(), k.lifetime());
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:bubble"), foot.add(0.0D, 0.3D, 0.0D), k.count(8), 0.5D, 0.08D);
            if (k.flag("lead")) {
                k.sound("minecraft:block.stone.place", 0.6D, 0.6D);
            }
        }
        if (k.every(3) && k.age() < 9) {
            k.point(k.brush("minecraft:bubble"), foot.add(0.0D, climb, 0.0D), new Vec3(0.0D, 0.06D, 0.0D));
        }
    }
}
