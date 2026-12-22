package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking leading Crafting: the shields made at the bench, salvage torn from a parried mob, and the planted pavise. */
final class BlockingCraftingCues {
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final int IRON = SkillMaterial.CRAFTING_WARM_IRON.packed();

    private BlockingCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("shieldwright", 10, BlockingCraftingCues::shieldwright);
        cues.cue("field_salvage", 12, BlockingCraftingCues::fieldSalvage);
        cues.cue("field_pavise", 14, BlockingCraftingCues::fieldPavise);
    }

    /**
     * Shieldwright, on the defender. A tower's side block: a slate wall segment flares on the side the hit came from,
     * dust settles along its edge and the anvil rings low. A buckler parry: a small iron targe pops off the shield with
     * a bright ring of sparks.
     */
    static void shieldwright(CueKit k) {
        if (k.flag("buckler") && !k.flag("tower")) {
            Vec3 facing = BlockingCues.unitLevel(k.look(), NORTH);
            Vec3 shield = k.shieldPoint(false);
            GearMeshes.targe(k, 0, IRON, shield, facing, 0.3D, 0, 8);
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.8D, 1.7D);
                k.ring(k.brush("crit").tint(SkillMaterial.CRAFTING_SPARK), shield, 0.45D, 10, 0.06D, 0.0D);
            }
            return;
        }
        Vec3 toward = BlockingCues.unitLevel(k.vector("toward", null), NORTH);
        double strength = k.envelope(2, 6);
        GearMeshes.wall(k, 0, GearMeshes.WARD, BlockingCues.SLATE, k.at(0.0D, 0.0D, 0.0D), toward, 0.8D, 70.0D, 0.2D, 1.8D,
                0.55D * strength * k.firstPersonFade(k.at(0.0D, 1.0D, 0.0D)), k.age() * 0.05D);
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.25D, 1.4D);
            k.arc(k.dust(SkillMaterial.BLOCKING_SLATE, 1.0F), k.at(0.0D, 1.1D, 0.0D), toward, 0.9D, Math.PI / 3.0D, 7, 0.02D, 0.0D);
        }
    }

    /**
     * Field Salvage, on the parried mob: the stripped piece shatters into its own crumbs, and for salvage, warm iron
     * streaks fly from the mob to the parrying player while the smithing table clinks.
     */
    static void fieldSalvage(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.1D, 0.0D);
        Id item = k.id("item", Id.minecraft("iron_sword"));
        if (k.at(0)) {
            k.sound("minecraft:entity.item.break", 0.8D, 1.0D);
            k.scatter(k.item(item), chest, 10, 0.25D, 0.12D);
        }
        if (k.flag("dropped") || k.integer("parts", 0) <= 0) {
            return;
        }
        Vec3 owner = k.entity("owner");
        if (owner == null) {
            return;
        }
        Vec3 to = owner.add(0.0D, 1.0D, 0.0D);
        double travel = Math.min(1.0D, Math.max(0.0D, (k.age() - 1.0D) / 6.0D));
        int streaks = Math.max(1, Math.min(4, k.integer("parts", 1)));
        for (int i = 0; i < streaks; i++) {
            Vec3 lift = new Vec3(0.0D, 0.25D * Math.sin(Math.PI * travel) + 0.1D * i, 0.0D);
            Vec3 head = chest.add(to.subtract(chest).multiply(travel)).add(lift);
            Vec3 tail = chest.add(to.subtract(chest).multiply(Math.max(0.0D, travel - 0.2D))).add(lift);
            GearMeshes.strand(k, i, GearMeshes.STRAND, IRON, tail, head, 0.04D, 0.8D * (1.0D - travel * 0.5D), 0.0D);
        }
        if (k.at(7)) {
            k.sound("minecraft:block.smithing_table.use", 0.4D, 1.3D);
        }
    }

    /**
     * Field Pavise at its base. Planting: a slate shield face rises over the planks on the side it faces, settling in.
     * Folding: the face sinks away. A returned shot: a white spark burst off the face where it struck.
     */
    static void fieldPavise(CueKit k) {
        Vec3 normal = BlockingCues.unitLevel(k.vector("normal", null), NORTH);
        if (k.flag("reflect")) {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.8D, 1.3D);
                k.cone(k.brush("end_rod"), k.anchor(), normal, 0.6D, 5, 0.08D, 0.18D);
            }
            GearMeshes.targe(k, 0, BlockingCues.SLATE, k.anchor().add(normal.multiply(0.05D)), normal, 0.35D, 0, 6);
            return;
        }
        boolean fold = k.flag("fold");
        double rise = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        double height = fold ? 1.0D - rise : rise;
        Vec3 face = k.at(0.0D, 1.0D * height, 0.0D).add(normal.multiply(0.52D));
        GearMeshes.face(k, 0, GearMeshes.TARGE, BlockingCues.SLATE, face, normal, 0.0D, 0.9D, 0.0D, 0.7D * k.envelope(2, 5));
        GearMeshes.face(k, 1, GearMeshes.WARD, IRON, face.add(normal.multiply(0.01D)), normal, 0.8D, 0.95D, 0.0D,
                0.6D * k.envelope(2, 5));
        if (k.at(0)) {
            k.sound(fold ? "minecraft:block.wood.break" : "minecraft:block.wood.place", 0.9D, 0.9D);
            k.scatter(k.block(Id.minecraft("spruce_planks")), k.at(0.0D, 0.5D, 0.0D), 8, 0.6D, 0.05D);
        }
    }
}
