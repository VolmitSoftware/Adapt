package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Nether finds: the marked stacks piglins throw and the drops that come out of a block hot. */
final class NetherFindCues {
    static final Id HEAT_GLOW = Shells.texture("heat_glow");
    /** Piglin gold, the gold of the bartered ingot itself. */
    static final Rgb GOLD = new Rgb(250, 200, 60);
    /** Where an item model bobs above its entity's feet. */
    static final double ITEM_HEIGHT = 0.25D;
    private static final Rgb WHITE_HOT = SkillMaterial.CRAFTING_SPARK;
    private static final Rgb DARK_EMBER = NetherFootCues.mix(SkillMaterial.NETHER_EMBER, new Rgb(0, 0, 0), 0.65D);

    private NetherFindCues() {
    }

    static void register(CueSet cues) {
        cues.cue("broker_bonus", 10, NetherFindCues::brokerBonus);
        cues.cue("barter_double", 10, NetherFindCues::barterDouble);
        cues.cue("brick_mason_drop", 14, NetherFindCues::brickMasonDrop);
        cues.cue("forge_hands_drop", 14, NetherFindCues::forgeHandsDrop);
    }

    /** Piglin Broker's bonus stack, where it landed: a gold glint, and for a rare bonus a gold ring on the ground. */
    static void brokerBonus(CueKit k) {
        GearMeshes.glint(k, 0, GOLD.packed(), k.at(0.0D, ITEM_HEIGHT, 0.0D), 0.2D, 0, 9);
        if (k.flag("rare") && k.age() < 8) {
            double outer = 0.25D + 0.2D * (k.age() + 1.0D) / 8.0D;
            k.mesh(1, ring(k.at(0.0D, CueKit.GROUND_LIFT, 0.0D), outer, 0.06D).tint(GOLD.packed()).alpha(1.0D - k.age() / 8.0D));
        }
        if (k.at(0) && k.flag("rare")) {
            k.sound("minecraft:entity.piglin.celebrate", 0.5D, 1.1D);
        }
    }

    /** Double Barter's second stack: a ring cooling from ember to warm iron under it, two forge sparks off it. */
    static void barterDouble(CueKit k) {
        if (k.age() < 8) {
            double outer = 0.2D + 0.15D * (k.age() + 1.0D) / 8.0D;
            int tint = NetherFootCues.mix(SkillMaterial.NETHER_EMBER, SkillMaterial.CRAFTING_WARM_IRON, k.age() / 4.0D).packed();
            k.mesh(0, ring(k.at(0.0D, CueKit.GROUND_LIFT, 0.0D), outer, 0.05D).tint(tint).alpha(1.0D - k.age() / 8.0D));
        }
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark", "minecraft:lava"), k.at(0.0D, ITEM_HEIGHT, 0.0D), Vec3.UP, 60.0D, 2, 0.08D, 0.12D);
            k.sound("minecraft:ui.stonecutter.take_result", 0.4D, 1.2D);
        }
    }

    /** Brick Mason: the worked drop lands on a warm glow that cools, and forge sparks flick off it. */
    static void brickMasonDrop(CueKit k) {
        Vec3 drop = heatGlow(k, 0, 0.3D, 0.7D, SkillMaterial.NETHER_EMBER, DARK_EMBER, 12);
        if (drop != null && k.at(2)) {
            k.cone(k.brush("adapt:forge_spark", "minecraft:lava"), drop.add(0.0D, ITEM_HEIGHT, 0.0D), Vec3.UP, 70.0D, 3, 0.1D, 0.12D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.furnace.fire_crackle", 0.4D, 1.2D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.smithing_table.use", 0.3D, 1.3D);
        }
    }

    /** Forge Hands: the ingot lands on a white-hot glow that cools through orange to nothing, and stone chips fly from the ore. */
    static void forgeHandsDrop(CueKit k) {
        Vec3 drop = k.entity("drop");
        if (drop != null && k.age() < 12) {
            int tint = k.age() <= 2 ? WHITE_HOT.packed() : k.age() <= 5
                    ? NetherFootCues.mix(WHITE_HOT, SkillMaterial.NETHER_EMBER, (k.age() - 2) / 3.0D).packed()
                    : NetherFootCues.mix(SkillMaterial.NETHER_EMBER, DARK_EMBER, (k.age() - 5) / 7.0D).packed();
            k.mesh(0, glowDisc(k, drop, 0.3D).tint(tint).alpha(0.8D * (1.0D - k.age() / 12.0D)));
        }
        if (drop != null && (k.at(0) || k.at(2))) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), drop.add(0.0D, ITEM_HEIGHT, 0.0D), new Vec3(0.0D, 0.04D, 0.0D));
        }
        TradeArt.chipsOut(k, 2, k.anchor(), Vec3.UP, k.id("block", Id.minecraft("iron_ore")), TradeArt.Chips.thrown(4, 0.12D), k.age(), 10);
        if (k.at(0)) {
            k.sound("minecraft:block.furnace.fire_crackle", 0.5D, 1.2D);
        }
        if (k.at(10)) {
            k.sound("minecraft:block.lava.extinguish", 0.2D, 1.6D);
        }
    }

    /**
     * A soft glow on the ground under the item named by argument {@code drop}, cooling from {@code hot} to {@code cold}
     * over {@code ticks}, like heat cast on the floor by a hot thing. Drawn only while the item is in view, never at the
     * block. Returns where the item is, or null.
     */
    static Vec3 heatGlow(CueKit k, int slot, double radius, double alpha, Rgb hot, Rgb cold, int ticks) {
        Vec3 drop = k.entity("drop");
        if (drop == null || k.age() >= ticks) {
            return drop;
        }
        double cooled = k.age() / (double) ticks;
        k.mesh(slot, glowDisc(k, drop, radius).tint(NetherFootCues.mix(hot, cold, cooled).packed()).alpha(alpha * (1.0D - cooled)));
        return drop;
    }

    private static WorldMeshes.Mesh glowDisc(CueKit k, Vec3 drop, double radius) {
        Vec3 floor = k.groundAt(drop);
        return WorldMeshes.disc(HEAT_GLOW, floor == null ? drop.add(0.0D, CueKit.GROUND_LIFT, 0.0D) : floor, 0.0D, radius).segments(24);
    }

    private static WorldMeshes.Mesh ring(Vec3 center, double outer, double width) {
        return WorldMeshes.disc(MeshArt.BAND, center, Math.max(0.01D, outer - width), outer).segments(32);
    }
}
