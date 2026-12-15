package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter's smaller coded cues: kill beats, snare stages, catches and finishing cuts. */
final class HunterHitCues {
    private static final Rgb BLOOD = new Rgb(154, 18, 24);
    private static final Rgb GOLD = new Rgb(242, 193, 78);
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
            if (k.at(0)) {
                k.point(k.brush("adapt:ore_glint", "minecraft:glow"), k.anchor(), new Vec3(0, 0.04, 0));
            }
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
            if (k.age() >= 3) {
                double reach = Shells.ease((k.age() - 2.0D) / 2.0D);
                Vec3 start = k.anchor().add(cut.multiply(0.4D)).add(0.0D, 0.2D, 0.0D);
                Vec3 end = k.anchor().add(cut.multiply(-0.4D)).add(0.0D, -0.2D, 0.0D);
                Looks.tether(k, 0, start, start.add(end.subtract(start).multiply(reach)), 0.03D, Shells.ease((10.0D - k.age()) / 4.0D), 0x9A1218);
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.player.attack.crit", 0.4D, 0.8D);
            }
        });
    }

    private static void snares(CueSet cues) {
        cues.cue("snare_set", 16, (CueKit k) -> {
            double radius = Math.max(0.5D, k.number("radius", 1.5D));
            double rise = ElementLooks.stand(k, 4.0D, 7.0D);
            ElementLooks.spikes(k, 0, k.anchor(), ElementLooks.TEETH_TEXTURE, radius, 0.3D * rise, -0.35D, 0.5D, Math.min(1.0D, rise * 2.0D),
                    0xE4ECD8);
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.attach", 0.7D, 1.1D);
                k.sound("minecraft:item.armor.equip_leather", 0.5D, 1.3D);
            }
        });
        cues.cue("snare_bind", 12, (CueKit k) -> {
            double height = Math.max(0.5D, k.number("height", 1.0D));
            Vec3 feet = k.at(0.0D, -height * 0.4D, 0.0D);
            if (k.at(0)) {
                k.sound("minecraft:block.tripwire.click_on", 0.8D, 0.8D);
            }
            if (k.age() >= 4) {
                double snap = Shells.ease((k.age() - 3.0D) / 3.0D);
                ElementLooks.spikes(k, 0, feet, ElementLooks.TEETH_TEXTURE, 0.4D, 0.4D * Math.min(1.0D, snap * 1.5D), -0.2D + 0.9D * snap, 0.5D,
                        Shells.ease((12.0D - k.age()) / 4.0D), STEEL.packed());
            }
            if (k.at(5)) {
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
