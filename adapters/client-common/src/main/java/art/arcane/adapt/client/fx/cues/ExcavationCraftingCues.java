package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Crafting: the Field Kiln's flame and fired chips, the Spoil Satchel's soil flowing into the hip, and
 * the Buried Charge's sinking cell and bursting ground. Soil carries the action, the warm spark of Crafting the result.
 */
final class ExcavationCraftingCues {
    static final int KILN_TICKS = 12;
    static final int SATCHEL_TICKS = 10;
    static final int CHARGE_TICKS = 16;
    static final int BURST_RISE = 12;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id GLASS = Id.minecraft("glass");
    private static final int RING_POINTS = 20;
    private static final double SINK = 0.25D;

    private ExcavationCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("field_kiln", KILN_TICKS, ExcavationCraftingCues::fieldKiln);
        cues.cue("spoil_satchel", SATCHEL_TICKS, ExcavationCraftingCues::spoilSatchel);
        cues.cue("buried_charge", CHARGE_TICKS, ExcavationCraftingCues::buriedCharge);
    }

    /**
     * Field Kiln. Lighting or banking it (flag {@code toggle}, {@code lit}): a flame licks up at the shovel's head,
     * or a breath of smoke where the flame was. A fired drop: ember flecks lift off the dig and chips of the fired
     * block hop out on the ground under a quiet crackle.
     */
    static void fieldKiln(CueKit k) {
        if (k.flag("toggle")) {
            boolean lit = k.flag("lit");
            Vec3 head = k.toolHead();
            if (k.at(0)) {
                if (lit) {
                    k.sound("minecraft:block.furnace.fire_crackle", 0.4D, 1.0D);
                    k.sound("minecraft:item.firecharge.use", 0.25D, 1.4D);
                } else {
                    k.sound("minecraft:block.fire.extinguish", 0.35D, 1.4D);
                }
            }
            double fade = k.firstPersonFade(head);
            if (fade > 0.0D && k.age() < KILN_TICKS / 2) {
                k.scatter(k.brush(lit ? "minecraft:flame" : "minecraft:smoke"), head.add(0.0D, 0.1D, 0.0D), 2, 0.05D, 0.01D);
            }
            return;
        }
        Id block = k.id("block", GLASS);
        Vec3 at = k.anchor();
        Vec3 floor = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.furnace.fire_crackle", 0.3D, 1.2D);
            k.scatter(k.dust(SkillMaterial.CRAFTING_SPARK, 0.7F), at.add(0.0D, 0.2D, 0.0D), 4, 0.15D, 0.03D);
        }
        if (k.age() < KILN_TICKS / 2) {
            k.point(k.brush("minecraft:flame"), at.add(k.gauss(0.12D), 0.1D, k.gauss(0.12D)), new Vec3(0.0D, 0.03D, 0.0D));
        }
        TradeArt.chipsOut(k, 0, at.add(0.0D, 0.1D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.settle(4, 0.06D, 0.14D, floor.y()), k.age(), KILN_TICKS);
    }

    /**
     * Spoil Satchel. The dug soil's chips arc from the dig into the hip in a short line, one more chip the more went
     * in, with the bundle's soft rustle and a faint brass glint at the hip.
     */
    static void spoilSatchel(CueKit k) {
        Id block = k.id("block", DIRT);
        Vec3 hip = k.anchor();
        Vec3 from = hip.add(k.vector("from", k.heading().multiply(1.2D)));
        int chips = Math.max(1, Math.min(6, 1 + k.integer("stored", 1) / 8));
        if (k.at(0)) {
            k.sound("minecraft:item.bundle.insert", 0.5D, 1.1D);
            k.scatter(k.dust(SkillMaterial.CRAFTING_SPARK, 0.6F), hip, 2, 0.08D, 0.02D);
        }
        TradeArt.chipTrail(k, 0, from, hip, block, chips, (k.age() + 1.0D) / SATCHEL_TICKS * 1.4D, 0.12D);
    }

    /**
     * Buried Charge, by {@code phase}. Armed (0): the cell's top sinks a quarter block and settles under a puff of loose
     * soil with a gravel thud. Waiting (1): a thin puff of loose soil off the cell. Burst (2): the ground heaves up in
     * a disc as wide as {@code radius} and drops back, a ring of the cell's own crumbs jumps outward, and chips fly
     * off thrown, more of them for each mob caught.
     */
    static void buriedCharge(CueKit k) {
        Id block = k.id("block", DIRT);
        int phase = k.integer("phase", 0);
        Vec3 top = k.anchor().add(0.0D, 0.5D, 0.0D);
        if (phase == 1) {
            k.scatter(k.block(block), top, 2, 0.3D, 0.01D);
            return;
        }
        if (phase == 0) {
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.place", 0.6D, 0.8D);
            }
            TradeArt.heaveRun(k, 0, top.add(0.0D, -SINK, 0.0D), 0.0D, 0.5D, SINK, 0, 8, block);
            TradeArt.chipsOut(k, 1, top, Vec3.UP, block, TradeArt.Chips.settle(5, 0.04D, 0.1D, top.y() - SINK), k.age(), 8);
            return;
        }
        double radius = Math.max(1.0D, Math.min(4.0D, k.number("radius", 2.0D)));
        int caught = Math.max(0, Math.min(6, k.integer("caught", 0)));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.7D);
            k.sound("minecraft:entity.generic.explode", 0.25D, 1.4D);
        }
        TradeArt.heaveRun(k, 0, top, 0.0D, radius, 1.1D, 0, BURST_RISE, block);
        if (k.at(1)) {
            k.ring(k.block(block), top.add(0.0D, 0.1D, 0.0D), radius * 0.6D, RING_POINTS, 0.2D, 0.12D);
        }
        TradeArt.chipsOut(k, 1, top.add(0.0D, 0.2D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.thrown(6 + caught * 2, 0.22D).floor(top.y()), k.age(), CHARGE_TICKS);
    }
}
