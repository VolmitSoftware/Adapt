package art.arcane.adapt.client.fx.cues;

/** Registers every skill's coded cues; each wins over a data cue of the same id. */
public final class SkillCues {
    private static boolean registered;

    private SkillCues() {
    }

    public static void registerAll() {
        if (registered) {
            return;
        }
        registered = true;
        AgilityCues.register(new CueSet("agility"));
        ArchitectCues.register(new CueSet("architect"));
        AxesCues.register(new CueSet("axes"));
        BlockingCues.register(new CueSet("blocking"));
        BrewingCues.register(new CueSet("brewing"));
        ChronosCues.register(new CueSet("chronos"));
        CraftingCues.register(new CueSet("crafting"));
        DiscoveryCues.register(new CueSet("discovery"));
        EnchantingCues.register(new CueSet("enchanting"));
        ExcavationCues.register(new CueSet("excavation"));
        GolemancyCues.register(new CueSet("golemancy"));
        HerbalismCues.register(new CueSet("herbalism"));
        HunterCues.register(new CueSet("hunter"));
        KineticsCues.register(new CueSet("kinetics"));
        NetherCues.register(new CueSet("nether"));
        PickaxeCues.register(new CueSet("pickaxe"));
        RangedCues.register(new CueSet("ranged"));
        RiftCues.register(new CueSet("rift"));
        SeaborneCues.register(new CueSet("seaborne"));
        StealthCues.register(new CueSet("stealth"));
        SwordsCues.register(new CueSet("swords"));
        TamingCues.register(new CueSet("taming"));
        TragOulCues.register(new CueSet("tragoul"));
        UnarmedCues.register(new CueSet("unarmed"));
        ChronosStateCues.register(new CueSet("chronos"));
        DiscoveryFindCues.register(new CueSet("discovery"));
        ExcavationDigCues.register(new CueSet("excavation"));
        RiftMomentCues.register(new CueSet("rift"));
        FieldLookCues.register();
        Looks.register();
        TradeArt.register();
        NatureLooks.register();
        ElementLooks.register();
        ProgressCues.register(new CueSet("progress"));
    }
}
