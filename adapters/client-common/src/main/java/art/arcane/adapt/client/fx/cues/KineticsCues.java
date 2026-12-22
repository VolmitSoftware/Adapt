package art.arcane.adapt.client.fx.cues;

/** Kinetics's coded cues. */
public final class KineticsCues {
    private KineticsCues() {
    }

    public static void register(CueSet cues) {
        KineticsMoveCues.register(cues);
        KineticsPairCuesA.register(cues);
        KineticsPairCuesB.register(cues);
        KineticsPairCuesC.register(cues);
        KineticsPairCuesRift.register(cues);
        KineticsPairCuesD.register(cues);
        KineticsPairCuesE.register(cues);
        KineticsPairCuesCrafting.register(cues);
        KineticsPairCuesEnchanting.register(cues);
        KineticsPairCuesExcavation.register(cues);
        KineticsPairCuesBrewing.register(cues);
        KineticsChronosCues.register(cues);
        KineticsPairCuesDiscovery.register(cues);
        KineticsPairCuesHunter.register(cues);
        KineticsPairCuesNether.register(cues);
        KineticsPairCuesPickaxe.register(cues);
    }
}
