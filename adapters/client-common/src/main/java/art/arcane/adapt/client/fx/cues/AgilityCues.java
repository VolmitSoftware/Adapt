package art.arcane.adapt.client.fx.cues;

/** Agility's coded cues. */
public final class AgilityCues {
    private AgilityCues() {
    }

    public static void register(CueSet cues) {
        AgilityMoveCues.register(cues);
        AgilityPairCuesA.register(cues);
        AgilityPairCuesB.register(cues);
        AgilityPairCuesC.register(cues);
        AgilityPairCuesD.register(cues);
        AgilityPairCuesE.register(cues);
        AgilityPairCuesF.register(cues);
        AgilityPairCuesG.register(cues);
        AgilityPairCuesGolemancy.register(cues);
        AgilityPairCuesCrafting.register(cues);
        AgilityPairCuesDiscovery.register(cues);
        AgilityPairCuesEnchanting.register(cues);
        AgilityPairCuesExcavation.register(cues);
        AgilityPairCuesHerbalism.register(cues);
        AgilityPairCuesKinetics.register(cues);
        AgilityPairCuesNether.register(cues);
        AgilityPairCuesPickaxe.register(cues);
        AgilityPairCuesRanged.register(cues);
        AgilityPairCuesRift.register(cues);
        AgilityPairCuesSeaborne.register(cues);
    }
}
