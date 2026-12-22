package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility pair cues with Ranged: Hang Shot's air ring and drifting fletching while the body hangs, Run and Gun's wind
 * lines streaming past the drawn bow, and Return Fire's thin guided light behind the answering arrow. Air streaks carry
 * the motion, fletching and Ranged's green light the shot.
 */
final class AgilityPairCuesRanged {
    static final int HANG_TICKS = 20;
    static final int RUN_TICKS = 20;
    static final int TRACER_TICKS = 20;
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    private static final int FLETCHING = SkillMaterial.RANGED_FLETCHING.packed();
    private static final int LIGHT = SkillMaterial.RANGED_LIGHT.packed();
    private static final int FEATHERS = 3;
    private static final double FEATHER_LENGTH = 0.2D;
    private static final double FEATHER_HALF = 0.04D;
    private static final double FEATHER_DROP = 0.9D;
    private static final int WIND_LINES = 3;

    private AgilityPairCuesRanged() {
    }

    static void register(CueSet cues) {
        cues.cue("hang_shot", HANG_TICKS, AgilityPairCuesRanged::hangShot);
        cues.cue("run_and_gun", RUN_TICKS, AgilityPairCuesRanged::runAndGun);
        cues.cue("return_fire", TRACER_TICKS, AgilityPairCuesRanged::returnFire);
    }

    /**
     * Held while hanging: a faint air ring holds under the feet and fletching cards slip off the body and drift down,
     * all fading out over the last ticks of the hang time the server granted. A taut bowstring creak opens it.
     */
    static void hangShot(CueKit k) {
        int granted = Math.max(1, (int) Math.round(k.number("seconds", 1.5D) * 20.0D));
        double rise = k.envelope(3, 5);
        double tail = Math.max(0.0D, Math.min(1.0D, (granted - k.age()) / 5.0D));
        double strength = rise * tail;
        Vec3 feet = k.anchor();
        Vec3 heading = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 side = CueKit.side(heading);
        k.mesh(0, AgilityArt.card(AgilityArt.STREAK, feet.add(0.0D, 0.05D, 0.0D), heading, side, 0.9D, 0.35D)
                .tint(AIR).alpha(0.25D * strength * k.firstPersonFade(feet)));
        for (int i = 0; i < FEATHERS; i++) {
            double cycle = ((k.age() + i * 7) % HANG_TICKS) / (double) HANG_TICKS;
            double angle = i * (Math.PI * 2.0D / FEATHERS) + cycle * 1.5D;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 at = feet.add(out.multiply(0.25D + 0.15D * cycle)).add(0.0D, 0.8D - FEATHER_DROP * cycle, 0.0D);
            Vec3 along = AgilityArt.flatUnit(out.add(0.0D, 0.4D - cycle * 0.8D, 0.0D), Vec3.UP);
            double fade = strength * (1.0D - cycle) * k.firstPersonFade(at);
            k.mesh(1 + i, AgilityArt.card(AgilityArt.STREAK, at, along, CueKit.side(out), FEATHER_LENGTH, FEATHER_HALF)
                    .tint(FLETCHING).alpha(0.85D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.crossbow.loading_middle", 0.4D, 0.8D);
        }
    }

    /**
     * Held while drawing at speed: thin air lines stream back past the bow hand, a fletching fleck riding the lowest.
     * No sound of its own; the vanilla draw creak plays.
     */
    static void runAndGun(CueKit k) {
        Vec3 hand = k.handPoint(false);
        Vec3 back = AgilityArt.flatUnit(k.motion(), k.heading()).multiply(-1.0D);
        double rise = k.envelope(3, 5);
        double flow = (k.age() % 5) / 5.0D;
        for (int i = 0; i < WIND_LINES; i++) {
            Vec3 at = hand.add(back.multiply(0.4D + 0.3D * flow + 0.15D * i)).add(0.0D, 0.12D * (i - 1), 0.0D);
            double fade = rise * (1.0D - 0.25D * i) * k.firstPersonFade(at);
            k.mesh(i, AgilityArt.card(AgilityArt.STREAK, at, back, Vec3.UP, 0.7D, 0.025D).tint(AIR).alpha(0.4D * fade));
        }
        Vec3 fleck = hand.add(back.multiply(0.5D + 0.6D * flow)).add(0.0D, -0.12D, 0.0D);
        k.mesh(WIND_LINES, AgilityArt.card(AgilityArt.STREAK, fleck, back, Vec3.UP, FEATHER_LENGTH, FEATHER_HALF)
                .tint(FLETCHING).alpha(0.7D * rise * (1.0D - flow) * k.firstPersonFade(fleck)));
    }

    /** Follows the answering arrow: a thin green light trails behind it over an air streak, and the string snaps once. */
    static void returnFire(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 back = k.motion().lengthSquared() < 1.0E-6D ? k.heading().multiply(-1.0D) : k.motion().normalize().multiply(-1.0D);
        Vec3 across = CueKit.side(back);
        double rise = k.envelope(1, 5) * k.nearCamera(at);
        k.mesh(0, AgilityArt.card(AgilityArt.STREAK, at.add(back.multiply(0.6D)), back, across, 1.2D, 0.03D)
                .tint(LIGHT).alpha(0.8D * rise));
        k.mesh(1, AgilityArt.card(AgilityArt.STREAK, at.add(back.multiply(1.2D)), back, across, 1.0D, 0.06D)
                .tint(AIR).alpha(0.3D * rise));
        if (k.at(0)) {
            k.sound("minecraft:block.tripwire.click_on", 0.4D, 1.3D);
        }
    }
}
