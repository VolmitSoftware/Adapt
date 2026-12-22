package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Axes: Breaching Trident's cracked-armor burst, Timber Tide's felled trunk and Storm Hatchet's strike. */
final class SeaborneAxesCues {
    static final int BURST_TICKS = 10;
    static final int TIDE_TICKS = 20;
    static final int HATCHET_TICKS = 12;
    private static final int STEEL = SkillMaterial.AXES_STEEL.packed();
    private static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    private static final int FOAM = SkillMaterial.SEABORNE_FOAM.packed();
    private static final Id IRON = Id.minecraft("iron_block");
    private static final int SHARD_SLOT = 0;
    private static final int RING_SLOT = 24;
    private static final int TOP_SLOT = 12;
    private static final int ARC_SLOT = 40;
    private static final int ARCS = 2;

    private SeaborneAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("breach_burst", BURST_TICKS, SeaborneAxesCues::breachBurst);
        cues.cue("timber_tide", TIDE_TICKS, SeaborneAxesCues::timberTide);
        cues.cue("storm_hatchet", HATCHET_TICKS, SeaborneAxesCues::stormHatchet);
    }

    /**
     * Breaching Trident spending its stacks. Iron shards of the broken armor fly off the creature, one more handful for
     * each stack spent, with a steel ring flashing at its chest and an anvil landing.
     */
    static void breachBurst(CueKit k) {
        int stacks = Math.max(1, k.integer("stacks", 1));
        Vec3 chest = k.anchor();
        TradeArt.chipsOut(k, SHARD_SLOT, chest, null, IRON, TradeArt.Chips.thrown(Math.min(12, 4 + stacks * 2), 0.18D).tint(STEEL),
                k.age(), k.lifetime());
        double run = Shells.ease((k.age() + 1.0D) / 5.0D);
        ElementLooks.ring(k, RING_SLOT, chest, Vec3.UP, 0.2D + 0.7D * run, 0.1D, k.envelope(1, 5), STEEL);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:crit"), chest, k.count(6 + stacks * 2), 0.3D, 0.2D);
            k.sound("minecraft:block.anvil.land", 0.5D, 1.5D);
        }
    }

    /**
     * Timber Tide. A splash ring opens where the trident struck the trunk, and wood chips of the felled log burst from
     * its foot and again higher up the height of the tree, with one low wood crack as it goes.
     */
    static void timberTide(CueKit k) {
        Id log = k.id("block", Id.minecraft("oak_log"));
        double height = Math.max(1.0D, k.number("height", 4.0D));
        Vec3 foot = k.anchor();
        TradeArt.chipsOut(k, SHARD_SLOT, foot, null, log, TradeArt.Chips.thrown(6, 0.16D), k.age(), k.lifetime());
        TradeArt.chipsOut(k, TOP_SLOT, foot.add(0.0D, Math.min(height, 12.0D) * 0.5D, 0.0D), null, log,
                TradeArt.Chips.thrown(6, 0.14D), Math.max(0, k.age() - 3), k.lifetime());
        double run = Shells.ease((k.age() + 1.0D) / 6.0D);
        ElementLooks.ring(k, RING_SLOT, foot, Vec3.UP, 0.2D + 0.8D * run, 0.1D, k.envelope(1, 6), FOAM);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:splash"), foot, k.count(6), 0.3D, 0.1D);
            k.sound("minecraft:block.wood.break", 0.8D, 0.6D);
        }
    }

    /**
     * Storm Hatchet. Blue sparks crackle off the creature the axe struck, steel shards fly when Sunder stacks were
     * spent, and a bolt forks out to each creature the level 3 arc reached.
     */
    static void stormHatchet(CueKit k) {
        Vec3 body = k.anchor();
        int stacks = k.integer("stacks", 0);
        if (stacks > 0) {
            TradeArt.chipsOut(k, SHARD_SLOT, body, null, IRON, TradeArt.Chips.thrown(Math.min(12, 3 + stacks * 2), 0.16D).tint(STEEL),
                    k.age(), k.lifetime());
        }
        double strike = ElementLooks.strike(k, 2);
        for (int arc = 0; arc < ARCS; arc++) {
            Vec3 to = k.vector("arc" + arc, null);
            if (to != null) {
                ElementLooks.bolt(k, ARC_SLOT + arc * ElementLooks.BOLT_SLOTS, body, to, 0.04D, strike, WATER);
            }
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), body, k.count(8), 0.3D, 0.12D);
            k.sound("minecraft:entity.lightning_bolt.impact", 0.4D, 1.7D);
        }
    }
}
