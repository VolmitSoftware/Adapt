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
 * The cues of the mutation Axes leads with Crafting: Salvage Sunder, Spare Hatchets and Honed Bit. The axe draws the
 * action in bark and steel; Crafting's warm iron and spark mark the result.
 */
final class AxesCraftingCues {
    private static final int WARM_IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();
    private static final int SPARK = SkillMaterial.CRAFTING_SPARK.packed();
    private static final Vec3 FLAKE = new Vec3(0.125D, 0.125D, 0.0625D);
    private static final Vec3 CHIP = new Vec3(0.1875D, 0.0625D, 0.0625D);
    private static final Vec3 HANDLE = new Vec3(0.0625D, 0.0625D, 0.375D);
    private static final Vec3 HEAD = new Vec3(0.0625D, 0.1875D, 0.1875D);
    private static final int FLAKES = 4;
    private static final int FLIGHT_TICKS = 8;

    private AxesCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("salvage_plate", 16, AxesCraftingCues::salvagePlate);
        cues.cue("spare_hatchet", 10, AxesCraftingCues::spareHatchet);
        cues.cue("honed_edge", 12, AxesCraftingCues::honedEdge);
    }

    private static void piece(CueKit k, int slot, Vec3 at, FxPiece piece, Vec3 scale, int tint, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        k.mesh(slot, WorldMeshes.piece(at, piece, new Transform(Vec3.ZERO, Quat.IDENTITY, scale, Quat.IDENTITY)).tint(tint).alpha(alpha));
    }

    /**
     * Salvage Sunder, on each Sunder stack: flakes of the struck gear fly from {@code from} to the player's chest, then a
     * faint steel plating shimmer settles round the body and fades.
     */
    static void salvagePlate(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, 1.0D, 0.0D);
        Vec3 from = k.vector("from", chest.add(k.heading()));
        double fade = k.envelope(3, 6);
        if (k.age() < FLIGHT_TICKS + 2) {
            for (int index = 0; index < FLAKES; index++) {
                double t = Math.min(1.0D, Math.max(0.0D, (k.age() + 1.0D) / FLIGHT_TICKS - index * 0.08D));
                if (t > 0.0D && t < 1.0D) {
                    Vec3 at = AxesPairCues.hop(from, chest, t, 0.25D + 0.1D * index);
                    piece(k, index, at, FxPiece.FRAGMENT, FLAKE, AxesArt.STEEL, Math.min(1.0D, fade * 1.5D));
                }
            }
        }
        if (k.age() >= FLIGHT_TICKS - 2) {
            double settle = Math.min(1.0D, (k.age() - FLIGHT_TICKS + 3.0D) / 3.0D);
            k.mesh(FLAKES, WorldMeshes.band(MeshArt.BAND, k.ground(), 0.55D, 0.0D, 1.9D).segments(24).tint(AxesArt.STEEL)
                    .alpha(0.18D * settle * fade));
        }
        if (k.at(FLIGHT_TICKS - 1)) {
            k.sound("minecraft:item.armor.equip_iron", 0.3D, 1.2D);
        }
    }

    /**
     * Spare Hatchets. At the throw: a puff of wood chips at the main hand while a rough hatchet blank, a handle and a head
     * in bark brown, knocks together there and fades. With flag {@code crumble}: where a spare lands it breaks into a burst
     * of wood chips.
     */
    static void spareHatchet(CueKit k) {
        if (k.flag("crumble")) {
            if (k.at(0)) {
                k.scatter(k.block(Id.minecraft("oak_planks")), k.anchor().add(0.0D, 0.2D, 0.0D), 10, 0.3D, 0.06D);
                k.sound("minecraft:block.wood.break", 0.4D, 1.2D);
            }
            return;
        }
        Vec3 hand = k.handPoint(true);
        double formed = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        double fade = k.envelope(3, 5);
        piece(k, 0, hand, FxPiece.STRUT, HANDLE.multiply(formed), AxesArt.BARK, fade);
        piece(k, 1, hand.add(0.0D, 0.0D, 0.0D).add(k.look().multiply(0.18D * formed)), FxPiece.PLATE, HEAD.multiply(formed),
                AxesArt.BARK, fade);
        if (k.at(0)) {
            k.scatter(k.block(Id.minecraft("oak_planks")), hand, 6, 0.12D, 0.04D);
            k.sound("minecraft:block.wood.break", 0.4D, 1.1D);
        }
    }

    /**
     * Honed Bit. With flag {@code apply}: sparks run along the axe edge and a steel band flares round the head as the
     * grindstone bites. Otherwise a honed hit: a few sparks and a thin warm seam at the struck point.
     */
    static void honedEdge(CueKit k) {
        if (k.flag("apply")) {
            Vec3 head = k.toolHead();
            Vec3 axis = k.toolAxis();
            double share = GearMeshes.window(k, 0, 8);
            if (share >= 0.0D) {
                k.mesh(0, WorldMeshes.disc(MeshArt.BAND, head, 0.08D, 0.14D + 0.08D * share).axis(axis).segments(20)
                        .tint(AxesArt.STEEL).alpha(GearMeshes.flare(share) * 0.7D * k.firstPersonFade(head)));
            }
            if (k.age() < 6 && k.every(2)) {
                k.line(k.brush("adapt:forge_spark", "minecraft:crit"), head.subtract(axis.multiply(0.2D)), head.add(axis.multiply(0.2D)), 5,
                        new Vec3(0.0D, 0.04D, 0.0D));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.grindstone.use", 0.4D, 1.4D);
            }
            return;
        }
        Vec3 out = GearMeshes.unit(CueKit.flat(k.vector("from", k.anchor().add(k.heading())).subtract(k.anchor())),
                k.heading().multiply(-1.0D));
        double alpha = k.envelope(2, 5);
        piece(k, 0, k.anchor().add(out.multiply(0.25D)), FxPiece.SEAM, CHIP, mixWarm(k.age() / 6.0D), alpha);
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark", "minecraft:crit"), k.anchor().add(out.multiply(0.25D)), out, 40.0D, 4, 0.08D, 0.18D);
        }
    }

    private static int mixWarm(double share) {
        return AxesPairCues.mix(SPARK, WARM_IRON, share);
    }
}
