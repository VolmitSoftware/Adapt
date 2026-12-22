package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Unarmed leading Blocking: the clap and the parry in Unarmed's linen, and what they win in Blocking's slate and
 * glass: the ripple that turns a volley, the loaded forearm and the ring a loaded finisher leaves.
 */
final class UnarmedBlockingCues {
    static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    static final int TURN_TICKS = 10;
    static final int LOAD_TICKS = 12;
    static final int RING_TICKS = 10;
    /** Ticks the ripple takes to cross its reach, and the tick it starts to fade. */
    private static final int CROSS = 6;
    private static final int PIPS = 3;
    private static final double CHEST = 1.1D;

    private UnarmedBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("turning_palm", TURN_TICKS, UnarmedBlockingCues::turningPalm);
        cues.cue("loaded_palms", LOAD_TICKS, UnarmedBlockingCues::loadedPalms);
    }

    /**
     * Turning Palm: a linen dent at the palm, then a pale slate and glass shield ripple opens from it and runs out
     * across the cone as far as the clap reached, with iron sparks at the palm.
     */
    static void turningPalm(CueKit k) {
        Vec3 flat = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 facing = flat.lengthSquared() > 1.0E-6D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double reach = Math.max(1.0D, k.number("reach", 6.5D));
        Vec3 palm = k.anchor().add(0.0D, CHEST, 0.0D).add(facing.multiply(0.4D));
        UnarmedArt.dent(k, 0, palm, facing, 0.05D, 0.3D, 2, 0.04D, UnarmedArt.LINEN, 0.8D * k.firstPersonFade(palm), 5);
        double run = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / CROSS));
        double fade = 1.0D - Math.max(0.0D, (k.age() - (CROSS - 1.0D)) / (TURN_TICKS - CROSS + 1.0D));
        Vec3 front = palm.add(facing.multiply(0.4D + (reach * 0.6D) * run));
        double radius = 0.5D + 1.0D * run;
        MotionArt.halo(k, 1, front, facing, radius, 0.7D * fade * k.firstPersonFade(front), SLATE);
        MotionArt.halo(k, 2, front.add(facing.multiply(-0.15D)), facing, radius * 1.25D, 0.3D * fade * k.firstPersonFade(front),
                GLASS);
        if (k.at(0)) {
            k.cone(k.brush("steel_spark"), palm, facing, 40.0D, 4, 0.1D, 0.25D);
            k.sound("minecraft:item.shield.block", 0.8D, 1.2D);
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 1.0D);
        }
    }

    /**
     * Loaded Palms, on the parry: a slate wrap flashes on the main forearm and one warm pip lights above the wrist for
     * each stack added. On the loaded finisher: a slate ring with a glass inner edge opens round the target's chest.
     */
    static void loadedPalms(CueKit k) {
        if (k.flag("finish")) {
            finisherRing(k);
            return;
        }
        int stacks = Math.max(1, Math.min(PIPS, k.integer("stacks", PIPS)));
        Vec3 forearm = UnarmedArt.forearm(k, true);
        double flash = MotionArt.strength(k, 0, LOAD_TICKS, 0.7D);
        UnarmedArt.wrap(k, 0, forearm, UnarmedArt.forward(k).add(0.0D, -0.35D, 0.0D), 0.075D, 0.22D, 2, SLATE,
                0.8D * flash * k.firstPersonFade(forearm));
        for (int pip = 0; pip < stacks; pip++) {
            double lit = MotionArt.strength(k, pip * 2, LOAD_TICKS - pip * 2, 0.5D);
            if (lit <= 0.0D) {
                continue;
            }
            Vec3 at = forearm.add(0.0D, 0.14D + 0.07D * pip, 0.0D);
            k.mesh(1 + pip, UnarmedArt.card(at, k.handSide(true), Vec3.UP, 0.05D, 0.05D).tint(UnarmedArt.WARM_WHITE)
                    .alpha(0.9D * lit * k.firstPersonFade(at)));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 1.3D);
        }
    }

    private static void finisherRing(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Vec3 chest = k.anchor().add(0.0D, height * 0.6D, 0.0D);
        double grow = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
        double fade = 1.0D - Math.max(0.0D, (k.age() - 4.0D) / (RING_TICKS - 4.0D));
        UnarmedArt.dent(k, 0, chest, Vec3.UP, 0.2D, 0.2D + 0.5D * grow, 3, 0.05D, SLATE, 0.85D * fade * k.firstPersonFade(chest),
                RING_TICKS);
        UnarmedArt.dent(k, 1, chest, Vec3.UP, 0.15D, 0.15D + 0.45D * grow, 3, 0.03D, GLASS, 0.4D * fade * k.firstPersonFade(chest),
                RING_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.attack", 0.7D, 1.0D);
        }
    }
}
