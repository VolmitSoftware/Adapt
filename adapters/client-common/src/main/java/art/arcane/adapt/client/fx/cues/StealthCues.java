package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** A trace at the point of departure. Nothing follows the hidden player. */
public final class StealthCues {
    private StealthCues() {
    }

    public static void register(CueSet cues) {
        // The swap starts and ends at chest height. Never trace the path between the two bodies.
        once(cues, "swap", k -> {
            smoke(k, k.at(0, -0.78D, 0), 2);
            k.sound("minecraft:block.wool.step", 0.32D, 0.72D);
        });
        once(cues, "swap_land", k -> k.sound("minecraft:block.wool.step", 0.2D, 1.08D));
        once(cues, "shadow_step", k -> {
            smoke(k, k.at(0, -0.76D, 0), 1);
            k.sound("minecraft:entity.illusioner.mirror_move", 0.16D, 0.88D);
        });
        once(cues, "veil_enter", k -> smoke(k, k.at(0, -0.74D, 0), 1));
        once(cues, "veil_break", k -> smoke(k, k.at(0, -0.45D, 0), 2));
        once(cues, "decoy_split", k -> smoke(k, k.at(0, 0.14D, 0), 1));
        cues.cue("decoy_dissolve", 4, StealthCues::dissolve);
        once(cues, "assassinate", k -> {
            k.scatter(k.brush("minecraft:crit"), k.anchor(), 2, 0.08D, 0.04D);
            k.sound("minecraft:entity.player.attack.crit", 0.42D, 0.72D);
        });
        once(cues, "pellet_burst", k -> {
            haze(k, k.at(0, 0.15D, 0), 0.65D, 0.3D, 4);
            k.sound("minecraft:block.fire.extinguish", 0.36D, 0.64D);
        });
        cues.timed("smoke_cloud", 100, StealthCues::smokeCloud);
        // Only the projectile leaves a trail.
        cues.cue("smoke_trail", 1, k -> {
            if (k.every(5)) {
                smoke(k, k.anchor(), 1);
            }
        });
        // Recovery cues originate on the recipient. A link to the source would give them away.
        quiet(cues, "umbral_recovery", "umbral_blood", "crouched_ember", "den_meal", "quiet_recovery",
                "sneak_rations", "umbral_refill", "growth", "held_breath");
        StealthDetailCues.register(cues);
    }

    static void once(CueSet cues, String name, CueSet.Drawing draw) {
        cues.cue(name, 1, k -> {
            if (k.at(0)) {
                draw.draw(k);
            }
        });
    }

    /** Keep older servers' ambient cues recognized, including attached cues. */
    static void quiet(CueSet cues, String... names) {
        for (String name : names) {
            cues.cue(name, 1, k -> {});
        }
    }

    static void dissolve(CueKit k) {
        if (k.at(0)) {
            smoke(k, k.at(-0.1D, -0.48D, 0), 2);
            k.sound("minecraft:block.wool.break", 0.22D, 0.75D);
        } else if (k.at(3)) {
            smoke(k, k.at(0.12D, 0.26D, 0), 1);
        }
    }

    static void smoke(CueKit k, Vec3 origin, int count) {
        CueKit.Brush puff = k.brush("adapt:stealth/smoke", "minecraft:smoke");
        int total = Math.min(count, k.count(count));
        for (int i = 0; i < total; i++) {
            Vec3 at = origin.add(k.gauss(0.09D), k.gauss(0.06D), k.gauss(0.09D));
            k.point(puff, at, new Vec3(k.gauss(0.006D), 0.013D + k.random().nextDouble() * 0.012D, k.gauss(0.006D)));
        }
    }

    /** One small bank of rising smoke. A larger area spreads the same puffs further apart. */
    static void haze(CueKit k, Vec3 origin, double reach, double height, int count) {
        CueKit.Brush puff = k.brush("adapt:stealth/haze", "minecraft:large_smoke").tint(k.color("tint", null));
        int total = Math.min(count, k.count(count));
        double drift = k.gauss(0.009D);
        for (int i = 0; i < total; i++) {
            Vec3 at = origin.add(k.gauss(reach * 0.36D), k.random().nextDouble() * height, k.gauss(reach * 0.36D));
            k.point(puff, at, new Vec3(drift + k.gauss(0.004D), 0.009D + k.random().nextDouble() * 0.012D, k.gauss(0.007D)));
        }
    }

    static void smokeCloud(CueKit k) {
        if (k.age() >= k.lifetime()) {
            return;
        }
        boolean overlay = k.flag("overlay");
        if (!k.every(overlay ? 12 : 6)) {
            return;
        }
        double radius = Math.max(0.4D, k.number("radius", 3.5D));
        double height = k.number("height", 0D);
        int count = overlay || k.lifetime() - k.age() < 12 ? 1 : 3;
        haze(k, k.anchor(), radius, height > 0D ? height : Math.min(1.3D, radius * 0.45D), count);
        if (k.at(0) && !overlay && k.args().has("block")) {
            k.scatter(k.block(k.id("block", null)), k.at(0, 0.12D, 0), 2, 0.2D, 0.035D);
        }
    }
}
