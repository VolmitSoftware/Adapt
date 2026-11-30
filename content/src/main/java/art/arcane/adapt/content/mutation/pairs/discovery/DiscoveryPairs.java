package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.Lorekeeper;

/** The abilities of the mutations Discovery leads. */
public final class DiscoveryPairs {
  private DiscoveryPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "discovery", "enchanting", AbilitySlot.FIRST, Lorekeeper::new);
    PairAbility.register(registrar, "discovery", "blocking", AbilitySlot.THIRD, LessonLearned::new);
    PairAbility.register(registrar, "discovery", "axes", AbilitySlot.THIRD, HeartwoodWard::new);
    PairAbility.register(registrar, "discovery", "architect", AbilitySlot.SECOND, RubblePayment::new);
    PairAbility.register(registrar, "discovery", "brewing", AbilitySlot.SECOND, PotionPawn::new);
    PairAbility.register(registrar, "discovery", "tragoul", AbilitySlot.FIRST, BloodLedger::new);
    PairAbility.register(registrar, "discovery", "stealth", AbilitySlot.THIRD, VanishingLesson::new);
    PairAbility.register(registrar, "discovery", "swords", AbilitySlot.SECOND, LastLesson::new);
    PairAbility.register(registrar, "discovery", "agility", AbilitySlot.FIRST, LookoutPulse::new);
    PairAbility.register(registrar, "discovery", "agility", AbilitySlot.SECOND, PerchedEye::new);
    PairAbility.register(registrar, "discovery", "agility", AbilitySlot.THIRD, CalculatedFall::new);
    PairAbility.register(registrar, "discovery", "hunter", AbilitySlot.FIRST, StudiedPrey::new);
    PairAbility.register(registrar, "discovery", "hunter", AbilitySlot.SECOND, CorneredInStone::new);
    PairAbility.register(registrar, "discovery", "hunter", AbilitySlot.THIRD, LuckyDig::new);
    PairAbility.register(registrar, "discovery", "seaborne", AbilitySlot.FIRST, SeafloorSurvey::new);
    PairAbility.register(registrar, "discovery", "seaborne", AbilitySlot.SECOND, TidalBrush::new);
    PairAbility.register(registrar, "discovery", "seaborne", AbilitySlot.THIRD, BrineMending::new);
    PairAbility.register(registrar, "discovery", "axes", AbilitySlot.FIRST, TimberSurvey::new);
    PairAbility.register(registrar, "discovery", "axes", AbilitySlot.SECOND, KeenFelling::new);
    PairAbility.register(registrar, "discovery", "kinetics", AbilitySlot.FIRST, PulseLeap::new);
    PairAbility.register(registrar, "discovery", "kinetics", AbilitySlot.SECOND, SummitSurvey::new);
    PairAbility.register(registrar, "discovery", "kinetics", AbilitySlot.THIRD, FirstFootfall::new);
    PairAbility.register(registrar, "discovery", "stealth", AbilitySlot.FIRST, UnseenStudy::new);
    PairAbility.register(registrar, "discovery", "stealth", AbilitySlot.SECOND, BlindsideNotes::new);
    PairAbility.register(registrar, "discovery", "enchanting", AbilitySlot.SECOND, BrushedTome::new);
    PairAbility.register(registrar, "discovery", "enchanting", AbilitySlot.THIRD, RuneInsight::new);
    PairAbility.register(registrar, "discovery", "nether", AbilitySlot.FIRST, EmberEye::new);
    PairAbility.register(registrar, "discovery", "nether", AbilitySlot.SECOND, BasaltArmor::new);
    PairAbility.register(registrar, "discovery", "nether", AbilitySlot.THIRD, LavaReading::new);
    PairAbility.register(registrar, "discovery", "swords", AbilitySlot.FIRST, StudiedStrike::new);
    PairAbility.register(registrar, "discovery", "swords", AbilitySlot.THIRD, GroundTruth::new);
    PairAbility.register(registrar, "discovery", "blocking", AbilitySlot.FIRST, ReadTheStrike::new);
    PairAbility.register(registrar, "discovery", "blocking", AbilitySlot.SECOND, AimedWarning::new);
    PairAbility.register(registrar, "discovery", "crafting", AbilitySlot.FIRST, NovelCraft::new);
    PairAbility.register(registrar, "discovery", "crafting", AbilitySlot.SECOND, FineBrushwork::new);
    PairAbility.register(registrar, "discovery", "crafting", AbilitySlot.THIRD, AppraisedSalvage::new);
    PairAbility.register(registrar, "discovery", "excavation", AbilitySlot.FIRST, BuriedLead::new);
    PairAbility.register(registrar, "discovery", "excavation", AbilitySlot.SECOND, DeepBrush::new);
    PairAbility.register(registrar, "discovery", "excavation", AbilitySlot.THIRD, EarthenArmor::new);
    PairAbility.register(registrar, "discovery", "pickaxe", AbilitySlot.FIRST, ProspectorsEye::new);
    PairAbility.register(registrar, "discovery", "pickaxe", AbilitySlot.SECOND, LodeCompass::new);
    PairAbility.register(registrar, "discovery", "pickaxe", AbilitySlot.THIRD, StoneBound::new);
    PairAbility.register(registrar, "discovery", "taming", AbilitySlot.FIRST, PackScouts::new);
    PairAbility.register(registrar, "discovery", "taming", AbilitySlot.SECOND, StudiedTaming::new);
    PairAbility.register(registrar, "discovery", "taming", AbilitySlot.THIRD, PackNotes::new);
    PairAbility.register(registrar, "discovery", "architect", AbilitySlot.FIRST, PulseChalkLine::new);
    PairAbility.register(registrar, "discovery", "architect", AbilitySlot.THIRD, OverlookPlatform::new);
    PairAbility.register(registrar, "discovery", "brewing", AbilitySlot.FIRST, LocalRemedy::new);
    PairAbility.register(registrar, "discovery", "brewing", AbilitySlot.THIRD, SpecimenJar::new);
    PairAbility.register(registrar, "discovery", "chronos", AbilitySlot.FIRST, FirstSightMark::new);
    PairAbility.register(registrar, "discovery", "chronos", AbilitySlot.SECOND, TimewornRelics::new);
    PairAbility.register(registrar, "discovery", "chronos", AbilitySlot.THIRD, StalledSpawner::new);
    PairAbility.register(registrar, "discovery", "golemancy", AbilitySlot.FIRST, SharedFieldNotes::new);
    PairAbility.register(registrar, "discovery", "golemancy", AbilitySlot.SECOND, ExplorersEscort::new);
    PairAbility.register(registrar, "discovery", "golemancy", AbilitySlot.THIRD, PointedGaze::new);
    PairAbility.register(registrar, "discovery", "ranged", AbilitySlot.FIRST, StudiedTarget::new);
    PairAbility.register(registrar, "discovery", "ranged", AbilitySlot.SECOND, PulseFlare::new);
    PairAbility.register(registrar, "discovery", "ranged", AbilitySlot.THIRD, DistantLessons::new);
    PairAbility.register(registrar, "discovery", "tragoul", AbilitySlot.SECOND, LearnedBleeding::new);
    PairAbility.register(registrar, "discovery", "tragoul", AbilitySlot.THIRD, PilgrimsServant::new);
    PairAbility.register(registrar, "discovery", "herbalism", AbilitySlot.FIRST, BotanistsAtlas::new);
    PairAbility.register(registrar, "discovery", "herbalism", AbilitySlot.SECOND, SeedVault::new);
    PairAbility.register(registrar, "discovery", "herbalism", AbilitySlot.THIRD, NativeGround::new);
    PairAbility.register(registrar, "discovery", "rift", AbilitySlot.FIRST, SeekersEye::new);
    PairAbility.register(registrar, "discovery", "rift", AbilitySlot.SECOND, SurveyPearl::new);
    PairAbility.register(registrar, "discovery", "rift", AbilitySlot.THIRD, AtlasRecall::new);
    PairAbility.register(registrar, "discovery", "unarmed", AbilitySlot.FIRST, StoneKnuckles::new);
    PairAbility.register(registrar, "discovery", "unarmed", AbilitySlot.SECOND, WeakPoint::new);
    PairAbility.register(registrar, "discovery", "unarmed", AbilitySlot.THIRD, BareBrushing::new);
  }
}
