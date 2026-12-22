package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Blocking abilities: Miner's Bulwark's rock dust off a guarded hit, Quarried Wall's rock edges
 * closing an opening, and Ore Plate's spark of the ore on a plated block. Pickaxe rock is the lead material, so every
 * chip is the rock or ore the ability read.
 */
final class PickaxeBlockingCues {
    static final int BULWARK_TICKS = 8;
    static final int QUARRIED_WALL_TICKS = 14;
    static final int ORE_PLATE_TICKS = 8;
    static final int EQUIP_TICK = 6;
    private static final Id STONE = Id.minecraft("stone");
    private static final Id IRON_ORE = Id.minecraft("iron_ore");
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, -1.0D);
    private static final double BULWARK_REACH = 0.7D;
    private static final double PLATE_REACH = 0.6D;
    private static final int EDGE_SLOT_GAP = 10;

    private PickaxeBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bulwark_block", BULWARK_TICKS, PickaxeBlockingCues::bulwarkBlock);
        cues.cue("quarried_wall", QUARRIED_WALL_TICKS, PickaxeBlockingCues::quarriedWall);
        cues.cue("ore_plate", ORE_PLATE_TICKS, PickaxeBlockingCues::orePlate);
    }

    /** Toward the attacker, level, from the cue's {@code direction}. */
    static Vec3 toward(CueKit k) {
        return RiftArt.unit(CueKit.flat(k.vector("direction", k.look())), NORTH);
    }

    /** Where Miner's Bulwark's impact lands: out from the anchor toward the attacker. */
    static Vec3 impact(Vec3 anchor, Vec3 toward) {
        return anchor.add(toward.multiply(BULWARK_REACH));
    }

    /** The guarded hit cracks the air in front of the shield and throws chips of the rock just mined. */
    static void bulwarkBlock(CueKit k) {
        Vec3 toward = toward(k);
        Vec3 impact = impact(k.anchor(), toward);
        if (!k.firstPersonActor() && k.age() <= 4) {
            TradeArt.fracture(k, 0, impact, toward.multiply(-1.0D), 0.1D + 0.08D * Math.min(1.0D, k.age() / 2.0D),
                    Math.max(0.0D, (5.0D - k.age()) / 5.0D));
        }
        TradeArt.chipsOut(k, 1, impact, toward.add(0.0D, 0.25D, 0.0D).normalize(), k.id("block", STONE),
                TradeArt.Chips.thrown(5, 0.07D), k.age(), BULWARK_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:block.stone.hit", 0.35D, 0.8D);
        }
    }

    /** The rock edges of the opening throw chips inward from both sides and the top as the plug closes, then the shield comes home. */
    static void quarriedWall(CueKit k) {
        Vec3 center = k.vector("center", k.anchor());
        Vec3 facing = RiftArt.unit(CueKit.flat(k.vector("direction", k.look())), NORTH);
        Vec3 across = CueKit.side(facing);
        double halfWidth = Math.max(0.5D, k.integer("width", 1) * 0.5D);
        double height = Math.max(1.0D, k.integer("height", 2));
        Id block = k.id("block", STONE);
        int closing = Math.min(k.age(), QUARRIED_WALL_TICKS);
        TradeArt.Chips inward = TradeArt.Chips.thrown(4, 0.05D).spread(25.0D);
        TradeArt.chipsOut(k, 0, center.add(across.multiply(-halfWidth)), across, block, inward, closing, QUARRIED_WALL_TICKS);
        TradeArt.chipsOut(k, EDGE_SLOT_GAP, center.add(across.multiply(halfWidth)), across.multiply(-1.0D), block, inward,
                closing, QUARRIED_WALL_TICKS);
        TradeArt.chipsOut(k, 2 * EDGE_SLOT_GAP, center.add(0.0D, height * 0.5D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), block,
                inward, closing, QUARRIED_WALL_TICKS);
        if (k.at(0)) {
            k.sound(Id.minecraft("block.deepslate.place"), center, 0.8D, 0.8D);
        }
        if (k.at(EQUIP_TICK)) {
            k.sound("minecraft:item.armor.equip_generic", 0.6D, 1.1D);
        }
    }

    /** A plated block rings low and the shield face throws a spark of the ore's own rock. */
    static void orePlate(CueKit k) {
        Vec3 toward = toward(k);
        Vec3 face = k.anchor().add(toward.multiply(PLATE_REACH));
        TradeArt.chipsOut(k, 0, face, toward.add(0.0D, 0.15D, 0.0D).normalize(), k.id("block", IRON_ORE),
                TradeArt.Chips.thrown(4, 0.08D), k.age(), ORE_PLATE_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.25D, 1.4D);
        }
    }
}
