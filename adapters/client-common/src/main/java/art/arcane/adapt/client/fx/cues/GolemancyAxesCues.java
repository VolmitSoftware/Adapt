package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Axes: Felling Crew and Relay Throw. */
final class GolemancyAxesCues {
    private static final int CREW_TICKS = 10;
    private static final int RELAY_TICKS = 8;
    private static final int SWING = 2;
    private static final int BITE = 3;
    private static final double HAND = 1.9D;

    private GolemancyAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("felling_crew", CREW_TICKS, GolemancyAxesCues::fellingCrew);
        cues.cue("relay_throw", RELAY_TICKS, GolemancyAxesCues::relayThrow);
    }

    /**
     * The golem's heavy swing: a steel crescent runs level at its hands and a turquoise rune ring flashes under its feet,
     * then the trunk takes the blow as a bark-brown flash with chips of its own log thrown out and the wood break.
     */
    static void fellingCrew(CueKit k) {
        Vec3 golem = k.anchor().add(k.vector("golem", Vec3.ZERO));
        Vec3 toward = CueKit.flat(k.anchor().subtract(golem));
        Vec3 facing = toward.lengthSquared() < 1.0E-6D ? k.heading() : toward.normalize();
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 5.0D);
        if (k.age() <= BITE) {
            MotionArt.sweep(k, 0, golem.add(0.0D, HAND * 0.6D, 0.0D).add(facing.multiply(0.4D)), facing, 1.3D, 200.0D, 0, BITE + 2,
                    SkillMaterial.AXES_STEEL.packed());
            Vec3 floor = k.groundAt(golem);
            k.mesh(1, GolemArt.runeDisc((floor == null ? golem : floor).add(0.0D, 0.03D, 0.0D), Vec3.UP, 0.4D, 0.9D, k.age() * 0.05D,
                    SkillMaterial.GOLEMANCY_RUNE.packed(), 0.7D * fade));
        }
        Vec3 trunk = k.at(0.0D, 0.9D, 0.0D);
        if (k.age() >= BITE) {
            MotionArt.impact(k, SWING, trunk, 0.7D, BITE, 6, SkillMaterial.AXES_BARK.packed());
        }
        if (k.at(BITE)) {
            Id log = k.id("log", null);
            CueKit.Brush chips = log == null ? k.brush("minecraft:poof") : k.block(log);
            k.cone(chips, trunk, facing.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 70.0D, 14, 0.1D, 0.28D);
            k.sound("minecraft:block.wood.break", 0.9D, 0.8D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.attack", 0.6D, 0.8D);
        }
    }

    /**
     * The catch and throw: the golem's hands flash turquoise where it takes the axe and a trail of bark chips streaks
     * along the line to the next mob. When the axe starts home, a small bark ring pops at the thrower's hand.
     */
    static void relayThrow(CueKit k) {
        if (k.flag("home")) {
            MotionArt.impact(k, 0, k.at(0.0D, 1.0D, 0.0D), 0.3D, 0, 5, SkillMaterial.AXES_BARK.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.item.pickup", 0.3D, 1.1D);
            }
            return;
        }
        Vec3 hand = k.at(0.0D, HAND, 0.0D);
        Vec3 end = k.anchor().add(k.vector("to", Vec3.ZERO));
        MotionArt.impact(k, 0, hand, 0.3D, 0, 5, SkillMaterial.GOLEMANCY_RUNE.packed());
        MotionArt.thrust(k, 1, hand, end, 0.08D * k.nearCamera(hand), 0, RELAY_TICKS, SkillMaterial.AXES_BARK.packed());
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), hand, end.subtract(hand), 20.0D, 4, 0.1D, 0.3D);
            k.sound("minecraft:item.trident.return", 0.4D, 0.7D);
        }
    }
}
