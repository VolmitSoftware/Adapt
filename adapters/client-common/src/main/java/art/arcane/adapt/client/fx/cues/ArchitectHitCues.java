package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;

/** Architect's small cues: scaffold warnings, refusals, lift departures and calls. */
final class ArchitectHitCues {

    private ArchitectHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("demolish_tag", 8, ArchitectHitCues::demolishTag);
        cues.cue("lift_depart", 12, ArchitectHitCues::liftDepart);
        cues.cue("scaffold_warn", 12, ArchitectHitCues::scaffoldWarn);
        cues.cue("scaffold_denied", 10, ArchitectHitCues::scaffoldDenied);
        cues.cue("remote_fizzle", 10, ArchitectHitCues::remoteFizzle);
        cues.cue("hod_call", 14, ArchitectHitCues::hodCall);
        cues.cue("high_build", 16, ArchitectHitCues::highBuild);
        cues.cue("golem_lift", 4, ArchitectHitCues::golemLift);
    }

    /** Every placement is remembered for Demolition; nothing marks it. */
    private static void demolishTag(CueKit k) {
    }

    /** The lift leaves: heard, not drawn around the body. */
    private static void liftDepart(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.0D);
            k.sound("minecraft:block.piston.extend", 0.3D, 1.5D);
        }
    }

    /** A golem steps off an elevator on another floor: a soft click where it lands, nothing drawn. */
    private static void golemLift(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.piston.contract", 0.15D, 1.4D);
        }
    }

    /** Hairline cracks run across the scaffold's top: it will not hold long. */
    private static void scaffoldWarn(CueKit k) {
        TradeArt.fracture(k, 0, k.at(0, 0.5D, 0), 0.25D + 0.25D * Shells.ease((k.age() + 1.0D) / 4.0D),
                Shells.ease((k.lifetime() - k.age()) / 4.0D));
        if (k.at(0)) {
            k.sound("minecraft:block.sand.step", 0.3D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.scaffolding.step", 0.35D, 0.7D);
        }
    }

    /** No scaffold here: the refusal is heard, not drawn in front of the eyes. */
    private static void scaffoldDenied(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.dispenser.fail", 0.4D, 0.8D);
        }
    }

    /** The remote coughs: heard at the hand, nothing drawn by the camera. */
    private static void remoteFizzle(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.redstone_torch.burnout", 0.1D, 0.9D);
        }
    }

    /** The carrier answers: heard from the animal. */
    private static void hodCall(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.horse.breathe", 0.7D, 1.1D);
        }
        if (k.at(7)) {
            k.sound("minecraft:block.mud_bricks.place", 0.4D, 1.3D);
        }
    }

    /** Building high is only counted; nothing plays. */
    private static void highBuild(CueKit k) {
    }
}
