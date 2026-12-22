package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Axes abilities: Pick Throw's pickaxe leaving the hand and coming home with the rock it bit, and
 * Pillar Fell's strip outline with dust rolling along the toppling column. Pickaxe stone does the work and Axes steel
 * marks the fall.
 */
final class PickaxeAxesCues {
    static final int PICK_THROW_TICKS = 14;
    static final int PILLAR_FELL_TICKS = 28;
    private static final Id STONE = Id.minecraft("stone");
    private static final Id IRON_PICKAXE = Id.minecraft("iron_pickaxe");
    private static final int FADE_IN = 3;
    private static final int FADE_OUT = 5;
    private static final int OUT_TICKS = 6;
    private static final int HOME_TICKS = 8;
    private static final double MAX_SHOWN_REACH = 14.0D;
    private static final double EDGE_RADIUS = 0.04D;
    private static final double EDGE_LIFT = 0.05D;

    private PickaxeAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("pick_throw", PICK_THROW_TICKS, PickaxeAxesCues::pickThrow);
        cues.cue("pillar_fell", PILLAR_FELL_TICKS, PickaxeAxesCues::pillarFell);
    }

    /** Out: the pick spins away along the look. In: the bite throws rock chips and the pick flies back to the hand. */
    static void pickThrow(CueKit k) {
        Vec3 look = k.vector("direction", k.look());
        Id tool = k.id("block", IRON_PICKAXE);
        if (k.flag("out")) {
            if (k.at(0)) {
                double reach = Math.min(MAX_SHOWN_REACH, Math.max(2.0D, k.number("reach", MAX_SHOWN_REACH)));
                ItemFlight.launch(k, tool, k.handPoint(true), k.anchor().add(look.multiply(reach)), OUT_TICKS, 0.0D, 1.4D);
                k.sound("minecraft:item.trident.throw", 0.6D, 0.8D);
            }
            if (k.age() < OUT_TICKS && k.every(2)) {
                k.point(k.dust(SkillMaterial.PICKAXE_STONE, 0.5F), k.anchor().add(look.multiply(1.0D + k.age())), Vec3.ZERO);
            }
            return;
        }
        Vec3 face = k.anchor();
        Vec3 back = look.multiply(-1.0D);
        if (k.at(0)) {
            Id chips = k.flag("ore") ? Id.minecraft("raw_iron_block") : k.id("block", STONE);
            k.cone(k.block(chips), face, back, 50.0D, k.flag("bit") ? 10 : 5, 0.1D, 0.24D);
            k.sound("minecraft:block.stone.break", 0.7D, k.flag("bit") ? 0.9D : 1.2D);
            ItemFlight.launch(k, tool, face, k.handPoint(true), HOME_TICKS, 0.4D, -1.4D);
        }
        if (k.at(HOME_TICKS)) {
            k.sound("minecraft:item.trident.return", 0.5D, 0.6D);
        }
    }

    /** A thin steel outline lies along the strip the column will land in, and stone dust rolls down it as it tips. */
    static void pillarFell(CueKit k) {
        Vec3 pivot = k.anchor();
        Vec3 away = CueKit.flat(k.vector("away", k.look()));
        double length = Math.max(1.0D, k.number("length", 4.0D));
        double width = Math.max(1.0D, k.number("width", 1.0D));
        int topple = Math.max(1, k.integer("ticks", 8));
        Id block = k.id("block", STONE);
        Vec3 side = new Vec3(-away.z(), 0.0D, away.x()).multiply(width * 0.5D + 0.25D);
        Vec3 far = away.multiply(length);
        double fade = Math.min(Shells.ease((k.age() + 1.0D) / FADE_IN), Shells.ease((k.lifetime() - k.age()) / (double) FADE_OUT));
        Vec3 floor = pivot.add(0.0D, EDGE_LIFT, 0.0D);
        edge(k, 0, floor.add(side), floor.add(side).add(far), fade);
        edge(k, 1, floor.subtract(side), floor.subtract(side).add(far), fade);
        edge(k, 2, floor.add(far).add(side), floor.add(far).subtract(side), fade);
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.8D, 0.7D);
            k.cone(k.block(block), pivot.add(0.0D, 0.5D, 0.0D), away.multiply(-1.0D), 60.0D,
                    Math.min(12, 3 + k.integer("blocks", 1) / 4), 0.08D, 0.2D);
        }
        if (k.at(topple / 2)) {
            k.sound("minecraft:block.pointed_dripstone.fall", 0.7D, 0.8D);
        }
        if (k.age() >= topple && k.age() < topple + 8) {
            double share = (k.age() - topple + 1.0D) / 8.0D;
            Vec3 spot = floor.add(far.multiply(share));
            k.point(k.block(block), spot.add(0.0D, 0.3D, 0.0D), new Vec3(0.0D, 0.04D, 0.0D));
            k.point(k.dust(SkillMaterial.PICKAXE_STONE, 0.8F), spot.add(k.gauss(0.3D), 0.2D, k.gauss(0.3D)), Vec3.ZERO);
        }
        if (k.at(topple)) {
            k.sound("minecraft:block.deepslate.break", 0.9D, 0.6D);
        }
    }

    private static void edge(CueKit k, int slot, Vec3 from, Vec3 to, double strength) {
        Vec3 span = to.subtract(from);
        if (span.length() < 0.05D) {
            return;
        }
        k.mesh(slot, WorldMeshes.band(MeshArt.BAND, from, EDGE_RADIUS, 0.0D, span.length()).axis(span).segments(6)
                .repeat(1.0D).tint(SkillMaterial.AXES_STEEL.packed()).alpha(Math.max(0.0D, 0.7D * strength)));
    }
}
