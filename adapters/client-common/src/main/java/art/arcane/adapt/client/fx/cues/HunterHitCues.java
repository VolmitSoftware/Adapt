package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter's smaller coded cues: kill beats, snare stages, catches and finishing cuts. */
final class HunterHitCues {
    private static final Rgb BLOOD = new Rgb(154, 18, 24);
    private static final Rgb GOLD = new Rgb(242, 193, 78);
    private static final Rgb SNARE = new Rgb(120, 170, 80);
    private static final Rgb STEEL = new Rgb(168, 176, 184);

    private HunterHitCues() {
    }

    static void register(CueSet cues) {
        kills(cues);
        snares(cues);
    }

    private static void kills(CueSet cues) {
        cues.cue("adrenaline_kill", 10, (CueKit k) -> {
            Vec3 at = k.vector("at", k.anchor());
            if (k.at(0)) {
                k.sound(Id.minecraft("entity.player.attack.strong"), at, 0.7D, 0.9D);
            }
            if (k.at(4)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:crit").tint(BLOOD), at, Vec3.ZERO);
                k.sound(Id.minecraft("entity.warden.heartbeat"), at, 0.5D, 1.4D);
            }
        });
        cues.cue("big_game_fall", 14, (CueKit k) -> {
            Vec3 at = k.vector("at", k.anchor());
            Vec3 ground = at.add(0.0D, -k.number("half", 1.0D) + 0.05D, 0.0D);
            if (k.at(0)) {
                k.point(k.brush("adapt:impact_ring", "minecraft:glow").tint(GOLD), ground, Vec3.ZERO);
                k.sound(Id.minecraft("entity.player.levelup"), at, 0.5D, 0.9D);
                k.sound(Id.minecraft("block.note_block.chime"), at, 0.6D, 1.4D);
            }
        });
        cues.cue("drop_haul", 1, (CueKit k) -> {
        });
        cues.cue("precise_mark", 1, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 at = k.vector("at", k.anchor());
                k.sound(Id.minecraft("block.note_block.pling"), at, 0.7D, k.number("pitch", 1.4D));
                k.sound(Id.minecraft("block.note_block.hat"), at, 0.4D, 1.9D);
            }
        });
        cues.cue("head_trophy", 10, (CueKit k) -> {
            Vec3 at = k.vector("at", k.anchor());
            if (k.at(0)) {
                k.sound(Id.minecraft("entity.player.levelup"), at, 0.4D, 1.2D);
            }
            if (k.at(6)) {
                k.sound(Id.minecraft("block.note_block.chime"), at, 0.6D, 1.5D);
            }
        });
        cues.cue("patient_finish", 10, (CueKit k) -> {
            Vec3 cut = CueKit.side(k.heading());
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.3D);
            }
            if (k.at(3)) {
                k.line(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.anchor().add(cut.multiply(0.4D)),
                        k.anchor().add(cut.multiply(-0.4D)), 4, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.crit", 0.4D, 0.8D);
            }
        });
    }

    private static void snares(CueSet cues) {
        cues.cue("snare_set", 6, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 1.5D));
            Vec3 ground = k.at(0.0D, 0.05D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.attach", 0.7D, 1.1D);
                k.sound("minecraft:item.armor.equip_leather", 0.5D, 1.3D);
            }
            if (k.at(3)) {
                k.ring(k.brush("adapt:web_strand", "minecraft:happy_villager").tint(SNARE), ground, radius, 10, 0.0D, 0.0D);
            }
        });
        cues.cue("snare_bind", 12, (CueKit k) -> {
            double height = Math.max(0.5D, k.number("height", 1.0D));
            Vec3 feet = k.at(0.0D, -height * 0.4D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.click_on", 0.8D, 0.8D);
            }
            if (k.at(5)) {
                k.ring(k.brush("adapt:steel_spark", "minecraft:crit").tint(STEEL), feet.add(0.0D, 0.1D, 0.0D), 0.35D, 6, 0.08D, 0.04D);
                k.sound("minecraft:item.lead.tied", 0.6D, 0.9D);
            }
        });
        cues.cue("snare_break", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.detach", 0.6D, 0.9D);
            }
        });
    }
}
