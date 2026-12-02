package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Enchanting's skill-wide moments at the table: the enchant chime and the high-level celebration. */
final class EnchantingHitCues {

    private EnchantingHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("enchant_spark", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.2D);
            }
        });
        cues.cue("high_enchant", 16, (CueKit k) -> {
            Vec3 book = k.anchor();
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.activate", 0.6D, 1.0D);
            }
            if (k.at(10)) {
                k.sphere(k.brush("adapt:xp_glint", "minecraft:end_rod"), book.add(0.0D, 1.2D, 0.0D), 0.3D, 10, 0.1D, false);
                k.sound("minecraft:entity.player.levelup", 0.5D, 1.3D);
            }
        });
    }
}
