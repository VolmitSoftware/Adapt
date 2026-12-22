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
    PairAbility.register(registrar, "discovery", "axes", AbilitySlot.THIRD, SeekingThrow::new);
    PairAbility.register(registrar, "discovery", "architect", AbilitySlot.SECOND, PanicRoom::new);
    PairAbility.register(registrar, "discovery", "brewing", AbilitySlot.SECOND, PotionPawn::new);
    PairAbility.register(registrar, "discovery", "tragoul", AbilitySlot.FIRST, BloodLedger::new);
    PairAbility.register(registrar, "discovery", "stealth", AbilitySlot.THIRD, VanishingLesson::new);
    PairAbility.register(registrar, "discovery", "swords", AbilitySlot.SECOND, LastLesson::new);
    PairAbility.register(registrar, "discovery", "agility", AbilitySlot.FIRST, Handhold::new);
    PairAbility.register(registrar, "discovery", "agility", AbilitySlot.SECOND, UnchartedGround::new);
    PairAbility.register(registrar, "discovery", "agility", AbilitySlot.THIRD, CleanGetaway::new);
    PairAbility.register(registrar, "discovery", "hunter", AbilitySlot.FIRST, Sighted::new);
    PairAbility.register(registrar, "discovery", "hunter", AbilitySlot.SECOND, TripwireInstinct::new);
    PairAbility.register(registrar, "discovery", "hunter", AbilitySlot.THIRD, KnownPrey::new);
    PairAbility.register(registrar, "discovery", "seaborne", AbilitySlot.FIRST, SeafloorSurvey::new);
    PairAbility.register(registrar, "discovery", "seaborne", AbilitySlot.SECOND, TidalBrush::new);
    PairAbility.register(registrar, "discovery", "seaborne", AbilitySlot.THIRD, BrineMending::new);
    PairAbility.register(registrar, "discovery", "axes", AbilitySlot.FIRST, PackCleave::new);
    PairAbility.register(registrar, "discovery", "axes", AbilitySlot.SECOND, ReadTheGrain::new);
    PairAbility.register(registrar, "discovery", "kinetics", AbilitySlot.FIRST, PulseLeap::new);
    PairAbility.register(registrar, "discovery", "kinetics", AbilitySlot.SECOND, SummitSurvey::new);
    PairAbility.register(registrar, "discovery", "kinetics", AbilitySlot.THIRD, FirstFootfall::new);
    PairAbility.register(registrar, "discovery", "stealth", AbilitySlot.FIRST, UnseenStudy::new);
    PairAbility.register(registrar, "discovery", "stealth", AbilitySlot.SECOND, BlindsideNotes::new);
    PairAbility.register(registrar, "discovery", "enchanting", AbilitySlot.SECOND, FarTravelled::new);
    PairAbility.register(registrar, "discovery", "enchanting", AbilitySlot.THIRD, StudiedRunes::new);
    PairAbility.register(registrar, "discovery", "nether", AbilitySlot.FIRST, EmberEye::new);
    PairAbility.register(registrar, "discovery", "nether", AbilitySlot.SECOND, BasaltArmor::new);
    PairAbility.register(registrar, "discovery", "nether", AbilitySlot.THIRD, LavaReading::new);
    PairAbility.register(registrar, "discovery", "swords", AbilitySlot.FIRST, StudiedStrike::new);
    PairAbility.register(registrar, "discovery", "swords", AbilitySlot.THIRD, GroundTruth::new);
    PairAbility.register(registrar, "discovery", "blocking", AbilitySlot.FIRST, ReadTheStrike::new);
    PairAbility.register(registrar, "discovery", "blocking", AbilitySlot.SECOND, KnownHabits::new);
    PairAbility.register(registrar, "discovery", "crafting", AbilitySlot.FIRST, RememberedStores::new);
    PairAbility.register(registrar, "discovery", "crafting", AbilitySlot.SECOND, PatternBook::new);
    PairAbility.register(registrar, "discovery", "crafting", AbilitySlot.THIRD, TrimLore::new);
    PairAbility.register(registrar, "discovery", "excavation", AbilitySlot.FIRST, Unearth::new);
    PairAbility.register(registrar, "discovery", "excavation", AbilitySlot.SECOND, Underway::new);
    PairAbility.register(registrar, "discovery", "excavation", AbilitySlot.THIRD, DigIn::new);
    PairAbility.register(registrar, "discovery", "pickaxe", AbilitySlot.FIRST, ProspectorsEye::new);
    PairAbility.register(registrar, "discovery", "pickaxe", AbilitySlot.SECOND, LodeCompass::new);
    PairAbility.register(registrar, "discovery", "pickaxe", AbilitySlot.THIRD, StoneBound::new);
    PairAbility.register(registrar, "discovery", "taming", AbilitySlot.FIRST, PackScouts::new);
    PairAbility.register(registrar, "discovery", "taming", AbilitySlot.SECOND, StudiedTaming::new);
    PairAbility.register(registrar, "discovery", "taming", AbilitySlot.THIRD, PackNotes::new);
    PairAbility.register(registrar, "discovery", "architect", AbilitySlot.FIRST, BorrowedPlans::new);
    PairAbility.register(registrar, "discovery", "architect", AbilitySlot.THIRD, FalseDoor::new);
    PairAbility.register(registrar, "discovery", "brewing", AbilitySlot.FIRST, ReadyRemedy::new);
    PairAbility.register(registrar, "discovery", "brewing", AbilitySlot.THIRD, TailoredBrew::new);
    PairAbility.register(registrar, "discovery", "chronos", AbilitySlot.FIRST, FirstSightMark::new);
    PairAbility.register(registrar, "discovery", "chronos", AbilitySlot.SECOND, SeenItComing::new);
    PairAbility.register(registrar, "discovery", "chronos", AbilitySlot.THIRD, SpentYears::new);
    PairAbility.register(registrar, "discovery", "golemancy", AbilitySlot.FIRST, SharedFieldNotes::new);
    PairAbility.register(registrar, "discovery", "golemancy", AbilitySlot.SECOND, BreachTeam::new);
    PairAbility.register(registrar, "discovery", "golemancy", AbilitySlot.THIRD, PointedGaze::new);
    PairAbility.register(registrar, "discovery", "ranged", AbilitySlot.FIRST, StudiedTarget::new);
    PairAbility.register(registrar, "discovery", "ranged", AbilitySlot.SECOND, PulseFlare::new);
    PairAbility.register(registrar, "discovery", "ranged", AbilitySlot.THIRD, DistantLessons::new);
    PairAbility.register(registrar, "discovery", "tragoul", AbilitySlot.SECOND, LearnedBleeding::new);
    PairAbility.register(registrar, "discovery", "tragoul", AbilitySlot.THIRD, PilgrimsServant::new);
    PairAbility.register(registrar, "discovery", "herbalism", AbilitySlot.FIRST, WhileYouWander::new);
    PairAbility.register(registrar, "discovery", "herbalism", AbilitySlot.SECOND, HarvestLessons::new);
    PairAbility.register(registrar, "discovery", "herbalism", AbilitySlot.THIRD, NativeThicket::new);
    PairAbility.register(registrar, "discovery", "rift", AbilitySlot.FIRST, SeekersEye::new);
    PairAbility.register(registrar, "discovery", "rift", AbilitySlot.SECOND, SurveyPearl::new);
    PairAbility.register(registrar, "discovery", "rift", AbilitySlot.THIRD, AtlasRecall::new);
    PairAbility.register(registrar, "discovery", "unarmed", AbilitySlot.FIRST, StoneKnuckles::new);
    PairAbility.register(registrar, "discovery", "unarmed", AbilitySlot.SECOND, WeakPoint::new);
    PairAbility.register(registrar, "discovery", "unarmed", AbilitySlot.THIRD, BareBrushing::new);
  }
}
