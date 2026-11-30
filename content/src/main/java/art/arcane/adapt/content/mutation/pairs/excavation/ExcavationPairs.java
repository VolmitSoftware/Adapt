package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.FoundationPour;
import art.arcane.adapt.content.mutation.signature.MixedFace;

/** The abilities of the mutations Excavation leads. */
public final class ExcavationPairs {
  private ExcavationPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "excavation", "pickaxe", AbilitySlot.FIRST, MixedFace::new);
    PairAbility.register(registrar, "excavation", "architect", AbilitySlot.FIRST, FoundationPour::new);
    PairAbility.register(registrar, "excavation", "architect", AbilitySlot.SECOND, LadderedBurrow::new);
    PairAbility.register(registrar, "excavation", "chronos", AbilitySlot.SECOND, RootedLaunch::new);
    PairAbility.register(registrar, "excavation", "enchanting", AbilitySlot.SECOND, EnchantedClods::new);
    PairAbility.register(registrar, "excavation", "brewing", AbilitySlot.FIRST, PotionClods::new);
    PairAbility.register(registrar, "excavation", "nether", AbilitySlot.FIRST, BurningClods::new);
    PairAbility.register(registrar, "excavation", "swords", AbilitySlot.SECOND, DirtInTheEyes::new);
    PairAbility.register(registrar, "excavation", "axes", AbilitySlot.THIRD, BarbedClods::new);
    PairAbility.register(registrar, "excavation", "ranged", AbilitySlot.FIRST, LoadedClods::new);
    PairAbility.register(registrar, "excavation", "tragoul", AbilitySlot.SECOND, PlagueClods::new);
    PairAbility.register(registrar, "excavation", "rift", AbilitySlot.SECOND, SinkholeClod::new);
    PairAbility.register(registrar, "excavation", "unarmed", AbilitySlot.SECOND, ClodCombo::new);
    PairAbility.register(registrar, "excavation", "blocking", AbilitySlot.FIRST, TrenchCounter::new);
    PairAbility.register(registrar, "excavation", "crafting", AbilitySlot.THIRD, BrickLobber::new);
    PairAbility.register(registrar, "excavation", "taming", AbilitySlot.FIRST, ClodCall::new);
    PairAbility.register(registrar, "excavation", "hunter", AbilitySlot.THIRD, MudClod::new);
    PairAbility.register(registrar, "excavation", "kinetics", AbilitySlot.FIRST, HeavyLanding::new);
    PairAbility.register(registrar, "excavation", "stealth", AbilitySlot.THIRD, AmbushLaunch::new);
    PairAbility.register(registrar, "excavation", "agility", AbilitySlot.THIRD, GroundHeave::new);
    PairAbility.register(registrar, "excavation", "ranged", AbilitySlot.SECOND, HangingLaunch::new);
    PairAbility.register(registrar, "excavation", "stealth", AbilitySlot.FIRST, ShaftFoxhole::new);
    PairAbility.register(registrar, "excavation", "agility", AbilitySlot.FIRST, ShaftSpring::new);
    PairAbility.register(registrar, "excavation", "pickaxe", AbilitySlot.THIRD, DeepBurrow::new);
    PairAbility.register(registrar, "excavation", "blocking", AbilitySlot.THIRD, ShieldFoxhole::new);
    PairAbility.register(registrar, "excavation", "nether", AbilitySlot.SECOND, SoulBurrow::new);
    PairAbility.register(registrar, "excavation", "ranged", AbilitySlot.THIRD, FoxholeDraw::new);
    PairAbility.register(registrar, "excavation", "seaborne", AbilitySlot.THIRD, RiverbedBurrow::new);
    PairAbility.register(registrar, "excavation", "axes", AbilitySlot.SECOND, UndercutTrunk::new);
    PairAbility.register(registrar, "excavation", "discovery", AbilitySlot.THIRD, SurveyBurrow::new);
    PairAbility.register(registrar, "excavation", "kinetics", AbilitySlot.THIRD, DiveBurrow::new);
    PairAbility.register(registrar, "excavation", "rift", AbilitySlot.FIRST, EnderSpoil::new);
    PairAbility.register(registrar, "excavation", "brewing", AbilitySlot.THIRD, LuckySieve::new);
    PairAbility.register(registrar, "excavation", "brewing", AbilitySlot.SECOND, BrewedSpelunker::new);
    PairAbility.register(registrar, "excavation", "chronos", AbilitySlot.FIRST, HeldGravel::new);
    PairAbility.register(registrar, "excavation", "chronos", AbilitySlot.THIRD, UnbrokenDig::new);
    PairAbility.register(registrar, "excavation", "enchanting", AbilitySlot.FIRST, BuriedLibrary::new);
    PairAbility.register(registrar, "excavation", "enchanting", AbilitySlot.THIRD, BuriedCurse::new);
    PairAbility.register(registrar, "excavation", "kinetics", AbilitySlot.SECOND, TitanDigger::new);
    PairAbility.register(registrar, "excavation", "stealth", AbilitySlot.SECOND, QuietDigging::new);
    PairAbility.register(registrar, "excavation", "swords", AbilitySlot.FIRST, BarrowBlade::new);
    PairAbility.register(registrar, "excavation", "swords", AbilitySlot.THIRD, MudCoatedEdge::new);
    PairAbility.register(registrar, "excavation", "agility", AbilitySlot.SECOND, DiggingStride::new);
    PairAbility.register(registrar, "excavation", "pickaxe", AbilitySlot.SECOND, DeepPing::new);
    PairAbility.register(registrar, "excavation", "taming", AbilitySlot.SECOND, GraveyardDogs::new);
    PairAbility.register(registrar, "excavation", "taming", AbilitySlot.THIRD, SoftLandingPack::new);
    PairAbility.register(registrar, "excavation", "axes", AbilitySlot.FIRST, RootSpade::new);
    PairAbility.register(registrar, "excavation", "discovery", AbilitySlot.FIRST, DigSite::new);
    PairAbility.register(registrar, "excavation", "discovery", AbilitySlot.SECOND, FossilFind::new);
    PairAbility.register(registrar, "excavation", "golemancy", AbilitySlot.FIRST, SpoilCart::new);
    PairAbility.register(registrar, "excavation", "golemancy", AbilitySlot.SECOND, PitchToTheGuard::new);
    PairAbility.register(registrar, "excavation", "golemancy", AbilitySlot.THIRD, RuneDirt::new);
    PairAbility.register(registrar, "excavation", "tragoul", AbilitySlot.FIRST, RisenGraves::new);
    PairAbility.register(registrar, "excavation", "tragoul", AbilitySlot.THIRD, BoneDirt::new);
    PairAbility.register(registrar, "excavation", "herbalism", AbilitySlot.FIRST, FurrowDigger::new);
    PairAbility.register(registrar, "excavation", "herbalism", AbilitySlot.SECOND, SiftedSeeds::new);
    PairAbility.register(registrar, "excavation", "herbalism", AbilitySlot.THIRD, MudPlanter::new);
    PairAbility.register(registrar, "excavation", "rift", AbilitySlot.THIRD, DirtBallast::new);
    PairAbility.register(registrar, "excavation", "unarmed", AbilitySlot.FIRST, MoleHands::new);
    PairAbility.register(registrar, "excavation", "unarmed", AbilitySlot.THIRD, FistfulOfDirt::new);
    PairAbility.register(registrar, "excavation", "blocking", AbilitySlot.SECOND, GraveGuard::new);
    PairAbility.register(registrar, "excavation", "crafting", AbilitySlot.FIRST, PackedSpoil::new);
    PairAbility.register(registrar, "excavation", "crafting", AbilitySlot.SECOND, MasterworkMerge::new);
    PairAbility.register(registrar, "excavation", "hunter", AbilitySlot.FIRST, PitSnare::new);
    PairAbility.register(registrar, "excavation", "hunter", AbilitySlot.SECOND, GroundListener::new);
    PairAbility.register(registrar, "excavation", "seaborne", AbilitySlot.FIRST, DryDig::new);
    PairAbility.register(registrar, "excavation", "seaborne", AbilitySlot.SECOND, SiltCloud::new);
    PairAbility.register(registrar, "excavation", "architect", AbilitySlot.THIRD, ChalkedPath::new);
    PairAbility.register(registrar, "excavation", "nether", AbilitySlot.THIRD, AshenLanding::new);
  }
}
