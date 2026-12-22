package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.StealthCues.once;
import static art.arcane.adapt.client.fx.cues.StealthCues.quiet;
import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/** A sound or a few material flecks where the action happened. */
final class StealthDetailCues {
    private static final double MARK_LIFT = 0.3D;
    private static final double SIGIL = 0.28D;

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
        cues.cue("death_mark_execute", StealthCues.WOUND_TICKS, k -> {
            StealthCues.exhale(k, k.vector("direction", Vec3.ZERO), 1.3D, StealthCues.Exhale.DRIVEN);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.strong", 0.65D, 0.65D);
                k.sound("minecraft:block.wool.break", 0.45D, 0.55D);
            }
        });
        cues.cue("death_mark_sigil", 1, StealthDetailCues::sigil);
        cues.cue("death_mark_shatter", 12, StealthDetailCues::shatter);
        once(cues, "umbral_enter", k -> smoke(k, k.at(0, -0.64D, 0), 2));
        sound(cues, "snatch_glint", "block.enchantment_table.use", 0.17D, 1.56D);
        once(cues, "lava_cool", k -> {
            smoke(k, k.anchor(), 2);
            k.sound("minecraft:block.lava.pop", 0.25D, 1.33D);
        });
        sound(cues, "enchant_lift", "block.enchantment_table.use", 0.22D, 0.85D);
        once(cues, "pearl_land", k -> {
            smoke(k, k.anchor(), 1);
            k.sound("minecraft:entity.enderman.teleport", 0.22D, 1.33D);
        });
        sound(cues, "pin_pick", "item.bundle.remove_one", 0.24D, 1.27D);
        once(cues, "disassemble", k -> {
            k.scatter(k.block(Id.minecraft("iron_block")), k.anchor(), 2, 0.12D, 0.025D);
            k.sound("minecraft:block.chain.fall", 0.27D, 1.46D);
        });
        once(cues, "decoy_scorch", k -> smoke(k, k.anchor(), 1));
        once(cues, "mound_pack", k -> earth(k, false));
        once(cues, "mound_crumble", k -> earth(k, true));
    }

    /** Where the death mark hangs: over the marked head, read from the target each tick, else the sent head. */
    static Vec3 markPoint(CueKit k) {
        Vec3 feet = k.entity("target");
        if (feet != null) {
            return feet.add(0.0D, k.number("height", 1.8D) + MARK_LIFT, 0.0D);
        }
        Vec3 head = k.vector("head", null);
        return head == null ? null : head.add(0.0D, MARK_LIFT, 0.0D);
    }

    /** The owner's mark: a small tinted-glass sigil turned to them, with a thread of smoke curling round it once a second. */
    private static void sigil(CueKit k) {
        Vec3 feet = k.entity("target");
        if (feet == null || k.flag("shattered")) {
            return;
        }
        Vec3 at = feet.add(0.0D, k.number("height", 1.8D) + MARK_LIFT, 0.0D);
        double alpha = k.envelope(4, 0);
        k.mesh(0, WorldMeshes.sprite(TradeArt.blockTexture(StealthArt.TINTED_GLASS), at, SIGIL, SIGIL).upright()
                .alpha(0.6D * alpha));
        StealthArt.curl(k, 1, at, 0.2D, (k.age() % 20) * 18.0D, 200.0D, 0.04D, StealthArt.SMOKE, 0.4D * alpha);
    }

    /** The sigil splits down its middle and falls in tinted-glass shards. */
    private static void shatter(CueKit k) {
        Vec3 at = markPoint(k);
        if (at == null) {
            return;
        }
        int age = k.age();
        if (age < 2) {
            Vec3 facing = StealthArt.away(k, Vec3.ZERO).multiply(-1.0D);
            Vec3 side = CueKit.side(facing).multiply(0.025D * (age + 1));
            Id glass = TradeArt.blockTexture(StealthArt.TINTED_GLASS);
            k.mesh(0, StealthArt.pane(glass, at.add(side).add(side.normalize().multiply(SIGIL * 0.25D)), facing, SIGIL * 0.25D,
                    SIGIL * 0.5D).alpha(0.6D));
            k.mesh(1, StealthArt.pane(glass, at.subtract(side).subtract(side.normalize().multiply(SIGIL * 0.25D)), facing,
                    SIGIL * 0.25D, SIGIL * 0.5D).alpha(0.6D));
        } else {
            Vec3 floor = k.groundAt(at);
            StealthArt.pieces(k, 2, at, Vec3.UP, StealthArt.TINTED_GLASS, 5, 0.03D, 0.05D,
                    floor == null ? at.y() - 2.0D : floor.y(), age - 2, 10);
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.glass.break"), at, 0.4D, 0.6D);
        }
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
