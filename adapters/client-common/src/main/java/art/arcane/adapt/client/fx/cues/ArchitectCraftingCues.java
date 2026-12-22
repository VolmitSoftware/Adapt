package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Crafting: Breakdown Charge and Workshop Walls. */
final class ArchitectCraftingCues {
    static final int BURST_TICKS = 10;
    static final int WORKSHOP_TICKS = 8;
    static final int FLIGHT_TICKS = 8;
    static final int MAX_SHOWN_PARTS = 6;
    static final double PART_SIZE = 0.09D;
    private static final Id STONE = Id.minecraft("stone");

    private ArchitectCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("breakdown_charge", BURST_TICKS, ArchitectCraftingCues::breakdownCharge);
        cues.cue("workshop_walls", WORKSHOP_TICKS, ArchitectCraftingCues::workshopWalls);
    }

    /**
     * Breakdown Charge at the unmade block. At the first tick the block's chips scatter, a chalk dust ring opens out to
     * {@code radius} over six ticks and one low anvil landing plays. Up to six small pieces of {@code block}, one per
     * {@code parts}, fly outward along the ring for {@value #FLIGHT_TICKS} ticks and fade over the last three; iron
     * sparks mark where they land.
     */
    static void breakdownCharge(CueKit k) {
        Id block = k.id("block", STONE);
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        int shown = Math.min(MAX_SHOWN_PARTS, Math.max(1, k.integer("parts", 1)));
        if (k.at(0)) {
            k.scatter(k.block(block), k.anchor(), k.count(14), 0.3D, 0.12D);
            k.sound("minecraft:block.anvil.land", 0.7D, 0.6D);
        }
        if (k.age() <= 6) {
            double reach = radius * (k.age() + 1) / 7.0D;
            k.ring(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), k.anchor().add(0.0D, 0.1D, 0.0D), reach, k.count(12), 0.0D, 0.0D);
        }
        if (k.age() > FLIGHT_TICKS) {
            return;
        }
        Id texture = TradeArt.blockTexture(block);
        double flown = Shells.ease((k.age() + 1.0D) / FLIGHT_TICKS);
        for (int part = 0; part < shown; part++) {
            double angle = part * Math.PI * 2.0D / shown;
            Vec3 at = k.anchor().add(Math.cos(angle) * radius * 0.5D * flown, 0.35D * Math.sin(Math.PI * flown) + 0.1D,
                    Math.sin(angle) * radius * 0.5D * flown);
            double fade = Math.min(1.0D, (FLIGHT_TICKS + 1.0D - k.age()) / 3.0D);
            k.mesh(part, WorldMeshes.lathe(texture, at, new double[]{0.0D, PART_SIZE, PART_SIZE, 0.0D},
                            new double[]{PART_SIZE, PART_SIZE, -PART_SIZE, -PART_SIZE})
                    .segments(4).turn(angle + k.age() * 0.6D).alpha(fade));
        }
        if (k.at(FLIGHT_TICKS)) {
            k.scatter(k.dust(SkillMaterial.CRAFTING_SPARK, 0.5F), k.anchor().add(0.0D, 0.1D, 0.0D), k.count(shown * 2), radius * 0.4D, 0.02D);
        }
    }

    /**
     * Workshop Walls. With flag {@code set} the crafting table puffs once: a chalk dust ring round it and a barrel
     * closing. Otherwise {@code count} small rings of iron dust rise round the player as pulled ingredients arrive, with
     * one bundle insert sound.
     */
    static void workshopWalls(CueKit k) {
        if (k.flag("set")) {
            if (k.at(0)) {
                k.ring(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.7F), k.anchor().add(0.0D, 0.55D, 0.0D), 0.7D, k.count(14), 0.04D, 0.05D);
                k.scatter(k.dust(SkillMaterial.CRAFTING_WARM_IRON, 0.5F), k.anchor().add(0.0D, 0.6D, 0.0D), k.count(6), 0.25D, 0.03D);
                k.sound("minecraft:block.barrel.close", 0.6D, 1.2D);
            }
            return;
        }
        int rings = Math.min(MAX_SHOWN_PARTS, Math.max(1, k.integer("count", 1)));
        if (k.at(0)) {
            k.sound("minecraft:item.bundle.insert", 0.5D, 1.3D);
        }
        if (k.age() < rings) {
            k.ring(k.dust(SkillMaterial.CRAFTING_COLD_IRON, 0.5F), k.anchor().add(0.0D, 0.2D * k.age() - 0.6D, 0.0D), 0.45D, k.count(6), 0.0D, 0.03D);
        }
    }
}
