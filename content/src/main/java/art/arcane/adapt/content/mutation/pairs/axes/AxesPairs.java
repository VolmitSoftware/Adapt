package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.ForestKeeper;
import art.arcane.adapt.content.mutation.signature.TimberFrame;

/** The abilities of the mutations Axes leads. */
public final class AxesPairs {
  private AxesPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup(GuardStacks::forget, GuardStacks::clear));
    registrar.listener(new PairStateCleanup(Placements::forgetOwner, Placements::clear));
    PairAbility.register(registrar, "axes", "herbalism", AbilitySlot.FIRST, ForestKeeper::new);
    PairAbility.register(registrar, "axes", "architect", AbilitySlot.FIRST, TimberFrame::new);
    PairAbility.register(registrar, "axes", "crafting", AbilitySlot.FIRST, SalvageSunder::new);
    PairAbility.register(registrar, "axes", "nether", AbilitySlot.SECOND, AshSmash::new);
    PairAbility.register(registrar, "axes", "rift", AbilitySlot.FIRST, HomingHatchet::new);
    PairAbility.register(registrar, "axes", "hunter", AbilitySlot.FIRST, TrackingThrow::new);
    PairAbility.register(registrar, "axes", "hunter", AbilitySlot.SECOND, ReboundSlam::new);
    PairAbility.register(registrar, "axes", "hunter", AbilitySlot.THIRD, SpreadingWounds::new);
    PairAbility.register(registrar, "axes", "seaborne", AbilitySlot.FIRST, TideboundAxe::new);
    PairAbility.register(registrar, "axes", "seaborne", AbilitySlot.SECOND, JetCleave::new);
    PairAbility.register(registrar, "axes", "seaborne", AbilitySlot.THIRD, DriftwoodHide::new);
    PairAbility.register(registrar, "axes", "crafting", AbilitySlot.SECOND, MillCut::new);
    PairAbility.register(registrar, "axes", "crafting", AbilitySlot.THIRD, TinkeredEdge::new);
    PairAbility.register(registrar, "axes", "agility", AbilitySlot.FIRST, MomentumSmash::new);
    PairAbility.register(registrar, "axes", "agility", AbilitySlot.SECOND, HatchetTether::new);
    PairAbility.register(registrar, "axes", "agility", AbilitySlot.THIRD, ChaseDown::new);
    PairAbility.register(registrar, "axes", "discovery", AbilitySlot.FIRST, ClearingSight::new);
    PairAbility.register(registrar, "axes", "discovery", AbilitySlot.SECOND, ScoutsHatchet::new);
    PairAbility.register(registrar, "axes", "discovery", AbilitySlot.THIRD, ForestArmor::new);
    PairAbility.register(registrar, "axes", "kinetics", AbilitySlot.FIRST, BouncingHatchet::new);
    PairAbility.register(registrar, "axes", "kinetics", AbilitySlot.SECOND, FellingDive::new);
    PairAbility.register(registrar, "axes", "kinetics", AbilitySlot.THIRD, BarkedFooting::new);
    PairAbility.register(registrar, "axes", "stealth", AbilitySlot.FIRST, SilentHatchet::new);
    PairAbility.register(registrar, "axes", "stealth", AbilitySlot.SECOND, LeafCurtain::new);
    PairAbility.register(registrar, "axes", "stealth", AbilitySlot.THIRD, BlindingSplinter::new);
    PairAbility.register(registrar, "axes", "enchanting", AbilitySlot.FIRST, BorrowedEdge::new);
    PairAbility.register(registrar, "axes", "enchanting", AbilitySlot.SECOND, UnwrittenArmor::new);
    PairAbility.register(registrar, "axes", "enchanting", AbilitySlot.THIRD, LinkedThrow::new);
    PairAbility.register(registrar, "axes", "nether", AbilitySlot.FIRST, StemFeller::new);
    PairAbility.register(registrar, "axes", "nether", AbilitySlot.THIRD, CharredBark::new);
    PairAbility.register(registrar, "axes", "swords", AbilitySlot.FIRST, RedArc::new);
    PairAbility.register(registrar, "axes", "swords", AbilitySlot.SECOND, AxeRiposte::new);
    PairAbility.register(registrar, "axes", "swords", AbilitySlot.THIRD, FlowingAxe::new);
    PairAbility.register(registrar, "axes", "blocking", AbilitySlot.FIRST, AxeAndBoard::new);
    PairAbility.register(registrar, "axes", "blocking", AbilitySlot.SECOND, BarkBoard::new);
    PairAbility.register(registrar, "axes", "blocking", AbilitySlot.THIRD, BoardCatch::new);
    PairAbility.register(registrar, "axes", "excavation", AbilitySlot.FIRST, StumpPuller::new);
    PairAbility.register(registrar, "axes", "excavation", AbilitySlot.SECOND, RootingSmash::new);
    PairAbility.register(registrar, "axes", "excavation", AbilitySlot.THIRD, SpadeHaft::new);
    PairAbility.register(registrar, "axes", "pickaxe", AbilitySlot.FIRST, FloorBreaker::new);
    PairAbility.register(registrar, "axes", "pickaxe", AbilitySlot.SECOND, OreHatchet::new);
    PairAbility.register(registrar, "axes", "pickaxe", AbilitySlot.THIRD, QuarrySwing::new);
    PairAbility.register(registrar, "axes", "taming", AbilitySlot.FIRST, FetchTheHatchet::new);
    PairAbility.register(registrar, "axes", "taming", AbilitySlot.SECOND, LaunchAndSnap::new);
    PairAbility.register(registrar, "axes", "taming", AbilitySlot.THIRD, BarkCoat::new);
    PairAbility.register(registrar, "axes", "brewing", AbilitySlot.FIRST, FlaskAxe::new);
    PairAbility.register(registrar, "axes", "brewing", AbilitySlot.SECOND, SapBottling::new);
    PairAbility.register(registrar, "axes", "brewing", AbilitySlot.THIRD, SunderedBrew::new);
    PairAbility.register(registrar, "axes", "golemancy", AbilitySlot.FIRST, IronEchoSlam::new);
    PairAbility.register(registrar, "axes", "golemancy", AbilitySlot.SECOND, OverflowCart::new);
    PairAbility.register(registrar, "axes", "golemancy", AbilitySlot.THIRD, BarkPlating::new);
    PairAbility.register(registrar, "axes", "ranged", AbilitySlot.FIRST, RangersHatchet::new);
    PairAbility.register(registrar, "axes", "ranged", AbilitySlot.SECOND, RecoilThrow::new);
    PairAbility.register(registrar, "axes", "ranged", AbilitySlot.THIRD, FellingBlow::new);
    PairAbility.register(registrar, "axes", "tragoul", AbilitySlot.FIRST, BloodCleave::new);
    PairAbility.register(registrar, "axes", "tragoul", AbilitySlot.SECOND, GraveHatchet::new);
    PairAbility.register(registrar, "axes", "tragoul", AbilitySlot.THIRD, BoneBark::new);
    PairAbility.register(registrar, "axes", "architect", AbilitySlot.SECOND, WreckingThrow::new);
    PairAbility.register(registrar, "axes", "architect", AbilitySlot.THIRD, FelledBridge::new);
    PairAbility.register(registrar, "axes", "chronos", AbilitySlot.FIRST, HangingMoment::new);
    PairAbility.register(registrar, "axes", "chronos", AbilitySlot.SECOND, SlowingHatchet::new);
    PairAbility.register(registrar, "axes", "chronos", AbilitySlot.THIRD, GrowthRings::new);
    PairAbility.register(registrar, "axes", "herbalism", AbilitySlot.SECOND, LeafLitter::new);
    PairAbility.register(registrar, "axes", "herbalism", AbilitySlot.THIRD, PollardCut::new);
    PairAbility.register(registrar, "axes", "rift", AbilitySlot.SECOND, LongChop::new);
    PairAbility.register(registrar, "axes", "rift", AbilitySlot.THIRD, SplittingBlink::new);
    PairAbility.register(registrar, "axes", "unarmed", AbilitySlot.FIRST, HaftShove::new);
    PairAbility.register(registrar, "axes", "unarmed", AbilitySlot.SECOND, EmptyHanded::new);
    PairAbility.register(registrar, "axes", "unarmed", AbilitySlot.THIRD, BarkKnuckles::new);
  }
}
