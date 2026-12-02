package art.arcane.adapt.client.fx.cues;

/** Agility's coded cues. */
public final class AgilityCues {
    private AgilityCues() {
    }

    public static void register(CueSet cues) {
        AgilityMoveCues.register(cues);
        AgilityPairCuesA.register(cues);
        AgilityPairCuesB.register(cues);
    }
}
