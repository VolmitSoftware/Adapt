package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting's skill-wide moments at the table: the enchant chime and the high-level celebration. */
final class EnchantingHitCues {
    private static final int HIGH = 0xBA78FF;

    private EnchantingHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("enchant_spark", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.2D);
            }
        });
        cues.cue("high_enchant", 24, (CueKit k) -> {
            Vec3 floor = k.at(0.0D, -0.9D, 0.0D);
            double rise = TradeArt.eased(k);
            double strength = Looks.strength(k, 3.0D, 7.0D);
            TradeArt.glyphRing(k, 0, floor.add(0.0D, rise * 1.2D, 0.0D), 1.6D - rise * 0.8D, k.age() * 0.06D, strength, HIGH);
            TradeArt.glyphRing(k, 1, floor.add(0.0D, 0.05D + rise * 0.7D, 0.0D), 1.1D - rise * 0.5D, -k.age() * 0.09D,
                    strength * 0.75D, HIGH);
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.activate", 0.6D, 1.0D);
            }
            if (k.at(10)) {
                k.scatter(k.brush("adapt:xp_glint", "minecraft:end_rod"), k.at(0.0D, 1.2D, 0.0D), 3, 0.2D, 0.03D);
                k.sound("minecraft:entity.player.levelup", 0.5D, 1.3D);
            }
        });
    }
}
