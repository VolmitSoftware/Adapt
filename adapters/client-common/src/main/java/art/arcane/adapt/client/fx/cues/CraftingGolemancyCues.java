package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Crafting leading Golemancy: warm iron where the crafter's gear and ingots act, Golemancy copper and turquoise rune
 * light where the golem answers.
 */
final class CraftingGolemancyCues {
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final Id IRON_INGOT = Id.minecraft("iron_ingot");
    private static final Id IRON_CHESTPLATE = Id.minecraft("iron_chestplate");
    private static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();
    private static final int COLD_IRON = SkillMaterial.CRAFTING_COLD_IRON.packed();
    private static final int RUNE = SkillMaterial.GOLEMANCY_RUNE.packed();
    private static final int COPPER = SkillMaterial.GOLEMANCY_COPPER.packed();
    private static final Vec3 PLATE = new Vec3(0.3D, 0.25D, 0.0625D);
    private static final Vec3 FRAME_PLATE = new Vec3(0.5D, 0.3D, 0.125D);
    private static final int ARMORY_TICKS = 12;
    private static final int ASSEMBLY_TICKS = 20;
    private static final int FRAME_ROWS = 5;
    private static final double GOLEM_HEIGHT = 2.7D;

    private CraftingGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("golem_armory", ARMORY_TICKS, CraftingGolemancyCues::golemArmory);
        cues.cue("field_assembly", ASSEMBLY_TICKS, CraftingGolemancyCues::fieldAssembly);
        cues.timed("fuel_surge", 200, CraftingGolemancyCues::fuelSurge);
    }

    /**
     * Golem Armory: handing gear over, two warm-iron plates close on the golem's chest and click shut over a copper seam;
     * a hit with an enchanted weapon lights a small turquoise rune ring at the contact point, with a flame lick for
     * Fire Aspect.
     */
    static void golemArmory(CueKit k) {
        Vec3 at = k.anchor();
        Id item = k.id("item", IRON_CHESTPLATE);
        double alpha = k.envelope(1, 6) * k.firstPersonFade(at);
        if ("hit".equals(k.args().text("kind", "equip"))) {
            double open = Shells.ease((k.age() + 1.0D) / 5.0D);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, at, 0.1D + 0.25D * open, 0.18D + 0.3D * open).axis(Vec3.UP).segments(24)
                    .tint(RUNE).alpha(alpha));
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:enchanted_hit"), at, 4, 0.25D, 0.1D);
                if (k.flag("fire")) {
                    k.scatter(k.brush("minecraft:small_flame"), at, 2, 0.15D, 0.02D);
                }
            }
            return;
        }
        double close = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
        Vec3 side = new Vec3(0.45D * (1.0D - close) + 0.15D, 0.0D, 0.0D);
        k.mesh(0, WorldMeshes.piece(at.add(side), FxPiece.PLATE, new Transform(Vec3.ZERO, Quat.IDENTITY, PLATE, Quat.IDENTITY))
                .tint(WARM_IRON).alpha(alpha));
        k.mesh(1, WorldMeshes.piece(at.subtract(side), FxPiece.PLATE, new Transform(Vec3.ZERO, Quat.IDENTITY, PLATE, Quat.IDENTITY))
                .tint(WARM_IRON).alpha(alpha));
        if (close >= 1.0D) {
            k.mesh(2, WorldMeshes.piece(at, FxPiece.SEAM, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(0.03D, 0.3D, 0.07D),
                    Quat.IDENTITY)).tint(COPPER).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.item(item), at, 3, 0.2D, 0.03D);
            k.sound("minecraft:item.armor.equip_netherite", 0.8D, 1.0D);
        }
        if (k.at(4)) {
            k.scatter(k.dust(SkillMaterial.CRAFTING_SPARK, 0.5F), at, 3, 0.1D, 0.04D);
        }
    }

    /**
     * Field Assembly: ingots fly in from the crafter's side while cold-iron plates stack from the feet up into a golem
     * frame, its seams lighting turquoise as it stands; on the slump the plates drop to the ground and fade.
     */
    static void fieldAssembly(CueKit k) {
        Vec3 base = k.ground();
        double alpha = k.envelope(1, 8) * k.firstPersonFade(base);
        if ("slump".equals(k.args().text("kind", "assemble"))) {
            double fall = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 8.0D));
            for (int row = 0; row < FRAME_ROWS; row++) {
                double height = (row + 0.5D) * GOLEM_HEIGHT / FRAME_ROWS * (1.0D - fall) + 0.06D * row;
                k.mesh(row, WorldMeshes.piece(base.add(0.0D, height, 0.0D), FxPiece.PLATE,
                        new Transform(Vec3.ZERO, Quat.IDENTITY, FRAME_PLATE, Quat.IDENTITY)).tint(COLD_IRON).alpha(alpha));
            }
            if (k.at(0)) {
                k.scatter(k.item(IRON_INGOT), base.add(0.0D, 1.2D, 0.0D), 6, 0.4D, 0.05D);
                k.sound("minecraft:entity.iron_golem.death", 0.4D, 1.1D);
            }
            return;
        }
        Vec3 from = k.vector("from", new Vec3(1.5D, 0.0D, 0.0D));
        int ingots = Math.clamp(k.integer("ingots", 9), 1, 9);
        int built = Math.min(FRAME_ROWS, 1 + k.age() * FRAME_ROWS / 14);
        for (int row = 0; row < built; row++) {
            k.mesh(row, WorldMeshes.piece(base.add(0.0D, (row + 0.5D) * GOLEM_HEIGHT / FRAME_ROWS, 0.0D), FxPiece.PLATE,
                    new Transform(Vec3.ZERO, Quat.IDENTITY, FRAME_PLATE, Quat.IDENTITY))
                    .tint(row == built - 1 ? WARM_IRON : COLD_IRON).alpha(alpha));
        }
        if (built == FRAME_ROWS) {
            k.mesh(FRAME_ROWS, WorldMeshes.piece(base.add(0.0D, GOLEM_HEIGHT * 0.5D, 0.0D), FxPiece.SEAM,
                    new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(0.04D, GOLEM_HEIGHT * 0.8D, 0.14D), Quat.IDENTITY))
                    .tint(RUNE).alpha(alpha));
        }
        if (k.age() < 10 && k.every(2)) {
            Vec3 start = base.add(from).add(0.0D, 1.0D, 0.0D);
            k.cone(k.item(IRON_INGOT), start, base.add(0.0D, 1.2D, 0.0D).subtract(start), 15.0D, Math.max(1, ingots / 4), 0.15D, 0.25D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.repair", 1.0D, 1.0D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.anvil.use", 0.3D, 1.4D);
        }
    }

    /**
     * Fuel Surge: the golem vents a burst of steam from its back with a piston chord and its eyes flash turquoise; for
     * the rest of the surge small forge sparks flick off its body.
     */
    static void fuelSurge(CueKit k) {
        Vec3 base = k.ground();
        Vec3 head = base.add(0.0D, GOLEM_HEIGHT * 0.85D, 0.0D);
        double boost = Math.clamp(k.number("boost", 1.0D), 0.0D, 2.0D);
        if (k.at(0)) {
            k.cone(k.brush("minecraft:cloud"), base.add(0.0D, GOLEM_HEIGHT * 0.7D, 0.0D), Vec3.UP, 30.0D, 6, 0.05D, 0.12D);
            k.scatter(k.brush("minecraft:smoke"), base.add(0.0D, GOLEM_HEIGHT * 0.6D, 0.0D), 4, 0.3D, 0.02D);
            k.sound("minecraft:block.piston.extend", 0.9D, 0.8D + 0.4D * boost);
        }
        if (k.age() < 6) {
            double flash = k.envelope(1, 5) * (1.0D - k.age() / 6.0D);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, head, 0.05D, 0.16D).axis(Vec3.UP).segments(16).tint(RUNE)
                    .alpha(flash * k.firstPersonFade(head)));
        }
        if (k.every(4)) {
            k.scatter(k.dust(SkillMaterial.CRAFTING_SPARK, 0.4F), base.add(0.0D, GOLEM_HEIGHT * 0.5D, 0.0D), 2, 0.4D, 0.03D);
        }
    }
}
