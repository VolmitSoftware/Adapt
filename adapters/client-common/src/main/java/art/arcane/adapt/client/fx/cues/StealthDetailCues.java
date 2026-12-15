package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;

import static art.arcane.adapt.client.fx.cues.StealthCues.once;
import static art.arcane.adapt.client.fx.cues.StealthCues.quiet;
import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/** A sound or a few material flecks where the action happened. */
final class StealthDetailCues {
    private StealthDetailCues() {
    }

    static void register(CueSet cues) {
        quiet(cues, "sneak_start", "owner_trail", "decoy_lure", "ghost_gather", "snatch_radius",
                "sight_open", "sight_close", "stare_ward", "silent_five");
        once(cues, "backstab", k -> {
            k.scatter(k.brush("minecraft:crit"), k.anchor(), 2, 0.07D, 0.03D);
            k.sound("minecraft:entity.player.attack.crit", 0.34D, 0.88D);
        });
        once(cues, "ghost_break", k -> {
            k.scatter(k.block(Id.minecraft("tinted_glass")), k.anchor(), 3, 0.11D, 0.03D);
            k.sound("minecraft:block.glass.break", 0.25D, 0.86D);
        });
        sound(cues, "ghost_charged", "item.armor.equip_iron", 0.14D, 1.52D);
        sound(cues, "decoy_flinch", "entity.player.hurt", 0.52D, 1.0D);
        sound(cues, "snatch_haul", "entity.item.pickup", 0.17D, 0.82D);
        once(cues, "death_mark_burn", k -> {
            smoke(k, k.anchor(), 2);
            k.sound("minecraft:block.fire.extinguish", 0.27D, 0.72D);
        });
        once(cues, "umbral_enter", k -> smoke(k, k.at(0, -0.64D, 0), 2));
        sound(cues, "snatch_glint", "block.enchantment_table.use", 0.17D, 1.56D);
        once(cues, "golem_wrap", k -> smoke(k, k.at(0, -0.42D, 0), 2));
        once(cues, "lava_cool", k -> {
            smoke(k, k.anchor(), 2);
            k.sound("minecraft:block.lava.pop", 0.25D, 1.33D);
        });
        sound(cues, "enchant_lift", "block.enchantment_table.use", 0.22D, 0.85D);
        sound(cues, "golem_stow", "item.bundle.insert", 0.29D, 0.71D);
        once(cues, "pearl_land", k -> {
            smoke(k, k.anchor(), 1);
            k.sound("minecraft:entity.enderman.teleport", 0.22D, 1.33D);
        });
        sound(cues, "pin_pick", "item.bundle.remove_one", 0.24D, 1.27D);
        once(cues, "disassemble", k -> {
            k.scatter(k.block(Id.minecraft("iron_block")), k.anchor(), 2, 0.12D, 0.025D);
            k.sound("minecraft:block.chain.fall", 0.27D, 1.46D);
        });
        sound(cues, "running_snatch", "entity.item.pickup", 0.18D, 1.52D);
        sound(cues, "decoy_reflect", "item.shield.block", 0.52D, 1.17D);
        sound(cues, "guard_discharge", "entity.player.attack.strong", 0.38D, 0.89D);
        once(cues, "decoy_scorch", k -> smoke(k, k.anchor(), 1));
        once(cues, "mound_pack", k -> earth(k, false));
        once(cues, "mound_crumble", k -> earth(k, true));
    }

    private static void sound(CueSet cues, String cue, String id, double volume, double pitch) {
        once(cues, cue, k -> k.sound(Id.minecraft(id), k.anchor(), volume, pitch));
    }

    private static void earth(CueKit k, boolean crumble) {
        k.scatter(k.block(k.id("block", null)), k.at(0, crumble ? 0.45D : 0.12D, 0),
                crumble ? 5 : 3, crumble ? 0.22D : 0.13D, 0.04D);
        Id sound = Id.minecraft(crumble ? "block.gravel.break" : "block.gravel.place");
        k.sound(k.id("sound", sound), k.anchor(), 0.42D, crumble ? 0.8D : 0.92D);
    }
}
