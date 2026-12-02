package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Crafting's secondary cues: worn and broken shears, refused hides, bundle cinches, hungry stations, fitted tack. */
final class CraftingHitCues {
    private static final Rgb STEEL = Rgb.of(0xC9D0D7);

    private CraftingHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("backpack_cinch", 10, CraftingHitCues::backpackCinch);
        cues.cue("shears_break", 12, CraftingHitCues::shearsBreak);
        cues.cue("shears_worn", 8, CraftingHitCues::shearsWorn);
        cues.cue("leather_refused", 12, CraftingHitCues::leatherRefused);
        cues.cue("station_hungry", 10, CraftingHitCues::stationHungry);
        cues.cue("fitted_tack", 16, CraftingHitCues::fittedTack);
        cues.cue("craft_spark", 8, CraftingHitCues::craftSpark);
        cues.cue("furnace_puff", 12, CraftingHitCues::furnacePuff);
    }

    /** The new bundle is cinched shut: insert, wool and a leather tie, nothing drawn round the crafter. */
    private static void backpackCinch(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.bundle.insert", 0.8D, 0.8D);
            k.sound("minecraft:block.wool.place", 0.6D, 1.2D);
        }
        if (k.at(7)) {
            k.sound("minecraft:item.armor.equip_leather", 0.5D, 1.0D);
        }
    }

    /** The shears' two blades spring apart at the pivot and spin off, trailing steel chips. */
    private static void shearsBreak(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        Vec3 pivot = k.anchor().add(0.0D, 0.15D, 0.0D);
        CueKit.Brush chip = k.brush("adapt:steel_spark", "minecraft:crit");
        double spread = 0.4D * Shells.ease(k.age() / 8.0D);
        double strength = Shells.ease((12.0D - k.age()) / 5.0D);
        Vec3 drop = new Vec3(0.0D, -spread * 0.3D, 0.0D);
        Vec3 right = pivot.add(side.multiply(spread)).add(drop);
        Vec3 left = pivot.subtract(side.multiply(spread)).add(drop);
        Looks.tether(k, 0, right.subtract(side.multiply(0.25D)).add(0.0D, 0.2D, 0.0D), right.add(side.multiply(0.25D)).add(0.0D, -0.2D, 0.0D),
                0.03D, strength, STEEL.packed());
        Looks.tether(k, 1, left.add(side.multiply(0.25D)).add(0.0D, 0.2D, 0.0D), left.subtract(side.multiply(0.25D)).add(0.0D, -0.2D, 0.0D),
                0.03D, strength, STEEL.packed());
        if (k.at(0)) {
            k.point(k.brush("adapt:impact_ring", "minecraft:crit"), pivot, Vec3.ZERO);
            k.sound("minecraft:entity.item.break", 0.8D, 1.0D);
        }
        if (k.during(2, 7)) {
            k.cone(chip, pivot, Vec3.UP, 60.0D, 1, 0.05D, 0.12D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.chain.fall", 0.35D, 1.6D);
        }
    }

    /** The shears are nearly done: a dry break tick, nothing drawn. */
    private static void shearsWorn(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.item.break", 0.4D, 1.6D);
        }
    }

    /** The flesh hisses on the fire; a sour smoke ball sags and settles back down instead of curling up. */
    private static void leatherRefused(CueKit k) {
        CueKit.Brush smoke = k.brush("adapt:smoke_volume", "minecraft:smoke");
        Looks.wave(k, 0, k.anchor(), 0.2D, 0.55D, 0, 4, 3, 0x6E6A58);
        if (k.during(4, 10)) {
            double fade = 1.0D - (k.age() - 4) / 7.0D;
            if (k.random().nextDouble() < fade) {
                k.point(smoke, k.anchor().add(k.gauss(0.12D), 0.3D, k.gauss(0.12D)), new Vec3(0.0D, -0.02D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.4D, 1.6D);
        }
    }

    /** Too hungry to open the station: a low note and the panels heard dropping shut. */
    private static void stationHungry(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bass", 0.5D, 0.6D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.wooden_trapdoor.close", 0.35D, 0.7D);
        }
    }

    /** Fires on the pet's regeneration ticks; the health bar is the feedback, so nothing is drawn or played. */
    private static void fittedTack(CueKit k) {
    }

    /** Every finished craft; the result in the grid is the feedback, so nothing is drawn or played. */
    private static void craftSpark(CueKit k) {
    }

    /** Every smelt; the furnace already smokes and crackles, so nothing is drawn or played. */
    private static void furnacePuff(CueKit k) {
    }
}
