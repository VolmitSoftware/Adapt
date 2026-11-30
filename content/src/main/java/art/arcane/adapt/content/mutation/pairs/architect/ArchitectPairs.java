package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.CuttingOnTheFly;

/** The abilities of the mutations Architect leads. */
public final class ArchitectPairs {
  private ArchitectPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "architect", "agility", AbilitySlot.FIRST, HandholdMasonry::new);
    PairAbility.register(registrar, "architect", "agility", AbilitySlot.SECOND, RunningBrickbat::new);
    PairAbility.register(registrar, "architect", "agility", AbilitySlot.THIRD, DemolitionSlide::new);
    PairAbility.register(registrar, "architect", "blocking", AbilitySlot.FIRST, MirroredMasonry::new);
    PairAbility.register(registrar, "architect", "blocking", AbilitySlot.SECOND, GateGuard::new);
    PairAbility.register(registrar, "architect", "blocking", AbilitySlot.THIRD, ReturnBrick::new);
    PairAbility.register(registrar, "architect", "excavation", AbilitySlot.FIRST, GroundSourced::new);
    PairAbility.register(registrar, "architect", "excavation", AbilitySlot.SECOND, WideEraser::new);
    PairAbility.register(registrar, "architect", "excavation", AbilitySlot.THIRD, SurveyChalk::new);
    PairAbility.register(registrar, "architect", "pickaxe", AbilitySlot.FIRST, FaceCarver::new);
    PairAbility.register(registrar, "architect", "pickaxe", AbilitySlot.SECOND, CobbleFoundation::new);
    PairAbility.register(registrar, "architect", "pickaxe", AbilitySlot.THIRD, KilnEraser::new);
    PairAbility.register(registrar, "architect", "taming", AbilitySlot.FIRST, HodCarrier::new);
    PairAbility.register(registrar, "architect", "taming", AbilitySlot.SECOND, KennelYard::new);
    PairAbility.register(registrar, "architect", "taming", AbilitySlot.THIRD, ChalkLeash::new);
    PairAbility.register(registrar, "architect", "brewing", AbilitySlot.FIRST, TincturedMortar::new);
    PairAbility.register(registrar, "architect", "brewing", AbilitySlot.SECOND, PotionSupplyLine::new);
    PairAbility.register(registrar, "architect", "brewing", AbilitySlot.THIRD, SealedStillroom::new);
    PairAbility.register(registrar, "architect", "golemancy", AbilitySlot.FIRST, MasonsGolem::new);
    PairAbility.register(registrar, "architect", "golemancy", AbilitySlot.SECOND, GolemStairwell::new);
    PairAbility.register(registrar, "architect", "golemancy", AbilitySlot.THIRD, CatchScaffold::new);
    PairAbility.register(registrar, "architect", "ranged", AbilitySlot.FIRST, MasonryBolt::new);
    PairAbility.register(registrar, "architect", "ranged", AbilitySlot.SECOND, ArrowSlit::new);
    PairAbility.register(registrar, "architect", "ranged", AbilitySlot.THIRD, SignalArrow::new);
    PairAbility.register(registrar, "architect", "tragoul", AbilitySlot.FIRST, ThornedMasonry::new);
    PairAbility.register(registrar, "architect", "tragoul", AbilitySlot.SECOND, MarrowMasonry::new);
    PairAbility.register(registrar, "architect", "tragoul", AbilitySlot.THIRD, SplinteringBrick::new);
    PairAbility.register(registrar, "architect", "chronos", AbilitySlot.FIRST, BuildMemory::new);
    PairAbility.register(registrar, "architect", "chronos", AbilitySlot.SECOND, DelayFuse::new);
    PairAbility.register(registrar, "architect", "chronos", AbilitySlot.THIRD, EchoFill::new);
    PairAbility.register(registrar, "architect", "herbalism", AbilitySlot.FIRST, GardenWand::new);
    PairAbility.register(registrar, "architect", "herbalism", AbilitySlot.SECOND, BrambleThrow::new);
    PairAbility.register(registrar, "architect", "herbalism", AbilitySlot.THIRD, HandPick::new);
    PairAbility.register(registrar, "architect", "rift", AbilitySlot.FIRST, FarElevator::new);
    PairAbility.register(registrar, "architect", "rift", AbilitySlot.SECOND, PocketWand::new);
    PairAbility.register(registrar, "architect", "rift", AbilitySlot.THIRD, RiftPlacement::new);
    PairAbility.register(registrar, "architect", "unarmed", AbilitySlot.FIRST, KnuckleEraser::new);
    PairAbility.register(registrar, "architect", "unarmed", AbilitySlot.SECOND, BrickFists::new);
    PairAbility.register(registrar, "architect", "unarmed", AbilitySlot.THIRD, HandChisel::new);
    PairAbility.register(registrar, "architect", "crafting", AbilitySlot.FIRST, CuttingOnTheFly::new);
    PairAbility.register(registrar, "architect", "crafting", AbilitySlot.SECOND, RecutInPlace::new);
    PairAbility.register(registrar, "architect", "crafting", AbilitySlot.THIRD, OffcutRefund::new);
    PairAbility.register(registrar, "architect", "hunter", AbilitySlot.FIRST, PitfallScaffolds::new);
    PairAbility.register(registrar, "architect", "hunter", AbilitySlot.SECOND, SnareFence::new);
    PairAbility.register(registrar, "architect", "hunter", AbilitySlot.THIRD, StoningTheQuarry::new);
    PairAbility.register(registrar, "architect", "seaborne", AbilitySlot.FIRST, DryCaisson::new);
    PairAbility.register(registrar, "architect", "seaborne", AbilitySlot.SECOND, BreathingScaffold::new);
    PairAbility.register(registrar, "architect", "seaborne", AbilitySlot.THIRD, SeaElevator::new);
    PairAbility.register(registrar, "architect", "discovery", AbilitySlot.FIRST, BuiltBulwark::new);
    PairAbility.register(registrar, "architect", "discovery", AbilitySlot.SECOND, LookoutTower::new);
    PairAbility.register(registrar, "architect", "discovery", AbilitySlot.THIRD, StudiedBrickbat::new);
    PairAbility.register(registrar, "architect", "kinetics", AbilitySlot.FIRST, BouncePad::new);
    PairAbility.register(registrar, "architect", "kinetics", AbilitySlot.SECOND, MomentumBrick::new);
    PairAbility.register(registrar, "architect", "kinetics", AbilitySlot.THIRD, BracedBlock::new);
    PairAbility.register(registrar, "architect", "stealth", AbilitySlot.FIRST, HideWall::new);
    PairAbility.register(registrar, "architect", "stealth", AbilitySlot.SECOND, MortarDust::new);
    PairAbility.register(registrar, "architect", "stealth", AbilitySlot.THIRD, ThrownDistraction::new);
    PairAbility.register(registrar, "architect", "axes", AbilitySlot.FIRST, SawyersFill::new);
    PairAbility.register(registrar, "architect", "axes", AbilitySlot.SECOND, LogToss::new);
    PairAbility.register(registrar, "architect", "axes", AbilitySlot.THIRD, TimberBrace::new);
    PairAbility.register(registrar, "architect", "enchanting", AbilitySlot.FIRST, LibraryWing::new);
    PairAbility.register(registrar, "architect", "enchanting", AbilitySlot.SECOND, LapisFooting::new);
    PairAbility.register(registrar, "architect", "enchanting", AbilitySlot.THIRD, EfficientEraser::new);
    PairAbility.register(registrar, "architect", "nether", AbilitySlot.FIRST, LavaFooting::new);
    PairAbility.register(registrar, "architect", "nether", AbilitySlot.SECOND, MagmaBrick::new);
    PairAbility.register(registrar, "architect", "nether", AbilitySlot.THIRD, GhastBulwark::new);
    PairAbility.register(registrar, "architect", "swords", AbilitySlot.FIRST, SharpMasonry::new);
    PairAbility.register(registrar, "architect", "swords", AbilitySlot.SECOND, HighGround::new);
    PairAbility.register(registrar, "architect", "swords", AbilitySlot.THIRD, IronBarPikes::new);
  }
}
