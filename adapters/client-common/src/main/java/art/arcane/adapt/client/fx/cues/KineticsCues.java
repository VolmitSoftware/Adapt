package art.arcane.adapt.client.fx.cues;

/** Kinetics's coded cues. */
public final class KineticsCues {
    private KineticsCues() {
    }

    public static void register(CueSet cues) {
        KineticsMoveCues.register(cues);
        KineticsPairCuesA.register(cues);
        KineticsPairCuesB.register(cues);
    }
}
