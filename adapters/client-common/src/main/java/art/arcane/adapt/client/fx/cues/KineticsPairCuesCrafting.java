package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Crafting mutation: Scrap Smash, Anvil Drop and Overbuilt Charges. */
final class KineticsPairCuesCrafting {
    static final int SCRAP_TICKS = 6;
    static final int SETTLE_TICKS = 10;
    static final int BURST_TICKS = 10;
    private static final int SHADOW_IN = 3;
    private static final int SHADOW_OUT = 8;
    private static final double SHADOW_RADIUS = 0.9D;
    private static final double LAND_RING = 2.5D;
    private static final Rgb SHADOW = new Rgb(30, 24, 44);
    private static final Rgb STEEL = new Rgb(214, 222, 232);
    private static final Rgb PLATE = new Rgb(176, 182, 192);
    private static final Rgb GREY = new Rgb(150, 154, 160);
    private static final Id VEIL = Shells.texture("veil");
    private static final Id EDGE = Shells.texture("edge_ring");
    private static final Id STONE = Id.minecraft("stone");
    private static final Id IRON_NUGGET = Id.minecraft("iron_nugget");
    private static final Id IRON_CHESTPLATE = Id.minecraft("iron_chestplate");

    private KineticsPairCuesCrafting() {
    }

    static void register(CueSet cues) {
        cues.cue("scrap_smash", SCRAP_TICKS, KineticsPairCuesCrafting::scrapSmash);
        cues.timed("anvil_drop", SETTLE_TICKS, KineticsPairCuesCrafting::anvilDrop);
        cues.cue("overbuilt_charge", BURST_TICKS, KineticsPairCuesCrafting::overbuiltCharge);
    }

    /**
     * Scrap Smash, at the stripped mob's middle: the piece's plate tears loose, the item itself shatters off in chips,
     * and iron nuggets and steel sparks fly out from it. Only the first mob of a smash voices it.
     */
    static void scrapSmash(CueKit k) {
        Vec3 away = k.heading();
        Id piece = k.id("piece", IRON_CHESTPLATE);
        boolean voiced = k.flag("voice");
        KineticStrokes.PLATE.draw(k, k.anchor(), 1, STEEL.packed());
        if (k.at(0)) {
            k.scatter(k.item(piece), k.anchor(), 6, 0.3D, 0.1D);
            if (voiced) {
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 0.6D);
                k.sound("minecraft:entity.item.break", 0.7D, 0.8D);
            }
        }
        if (k.at(1)) {
            Vec3 out = away.add(0.0D, 0.45D, 0.0D);
            k.cone(k.brush("rock_chip").tint(PLATE), k.anchor(), out, 32.0D, 3, 0.25D, 0.5D);
            k.cone(k.item(IRON_NUGGET), k.anchor(), out, 40.0D, 4, 0.2D, 0.45D);
            k.cone(k.brush("steel_spark"), k.anchor(), out, 45.0D, 3, 0.3D, 0.6D);
        }
    }

    /**
     * Anvil Drop. Phase 0 for the fall: a dark circle with a rim grows on the ground under the target, fading in over 3
     * ticks, with a whistle and the anvil's place sound. Phase 1 on landing: a grey wave and a crack run out from the
     * spot, stone chips and the ground's own crumbs kick up under a vanilla anvil landing, and the shadow fades out
     * over 8 ticks.
     */
    static void anvilDrop(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", LAND_RING));
        Vec3 ground = k.ground();
        if (k.integer("phase", 0) == 0) {
            double grow = Shells.ease((k.age() + 1.0D) / Math.max(1.0D, k.lifetime()));
            shadow(k, ground, SHADOW_RADIUS * (0.55D + 0.45D * grow), Math.min(1.0D, (k.age() + 1.0D) / SHADOW_IN) * (0.4D + 0.4D * grow));
            if (k.at(0)) {
                k.sound("minecraft:entity.firework_rocket.launch", 0.4D, 1.7D);
                k.sound("minecraft:block.anvil.place", 0.5D, 1.0D);
            }
            return;
        }
        shadow(k, ground, SHADOW_RADIUS, 0.8D * Math.max(0.0D, 1.0D - (k.age() + 1.0D) / SHADOW_OUT));
        Looks.wave(k, 2, ground.add(0.0D, 0.05D, 0.0D), 0.4D, radius, 0, 6, 4, SkillMaterial.CRAFTING_COLD_IRON.packed());
        MotionArt.crack(k, 3, ground, 1.2D, 0, 8, SkillMaterial.KINETICS_IMPACT.packed());
        if (k.at(0)) {
            Vec3 floor = ground.add(0.0D, 0.1D, 0.0D);
            k.scatter(k.block(k.id("block", STONE)), floor, 8, 0.5D, 0.12D);
            k.cone(k.brush("rock_chip").tint(PLATE), floor, Vec3.UP, 55.0D, 4, 0.1D, 0.25D);
            k.sound("minecraft:block.anvil.land", 0.9D, 1.0D);
        }
    }

    private static void shadow(CueKit k, Vec3 ground, double radius, double alpha) {
        Vec3 at = ground.add(0.0D, 0.03D, 0.0D);
        k.mesh(0, WorldMeshes.disc(VEIL, at, 0.0D, radius).axis(Vec3.UP).segments(24).tint(SHADOW.packed()).alpha(alpha));
        k.mesh(1, WorldMeshes.disc(EDGE, at.add(0.0D, 0.01D, 0.0D), radius * 0.85D, radius).axis(Vec3.UP).segments(24)
                .tint(SHADOW.packed()).alpha(alpha * 0.8D));
    }

    /**
     * Overbuilt Charges. Phase 0 at the charge's burst: a short iron ring runs out along the ground and a ring of grey
     * dust opens around the burst, with a quiet anvil tick under the vanilla wind sound. Phase 1 at the restocked hand:
     * iron nuggets fall off it with a crafter sound.
     */
    static void overbuiltCharge(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            if (k.at(0)) {
                k.scatter(k.item(IRON_NUGGET), k.anchor(), 5, 0.25D, 0.06D);
                k.sound("minecraft:block.crafter.craft", 0.5D, 1.2D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 2.5D));
        Looks.wave(k, 0, k.ground().add(0.0D, 0.05D, 0.0D), 0.3D, radius, 0, 6, 4, SkillMaterial.CRAFTING_COLD_IRON.packed());
        if (k.at(0)) {
            k.ring(k.dust(GREY, 0.8F), k.anchor(), radius, 18, 0.1D, 0.05D);
            k.sound("minecraft:block.anvil.land", 0.2D, 1.8D);
        }
    }
}
