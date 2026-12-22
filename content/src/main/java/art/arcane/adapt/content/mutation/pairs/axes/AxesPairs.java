package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.ForestKeeper;

/** The abilities of the mutations Axes leads. */
public final class AxesPairs {
  private AxesPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup(GuardStacks::forget, GuardStacks::clear));
    registrar.listener(new PairStateCleanup(EdgeCoat::forget, EdgeCoat::clear));
    registrar.listener(new AxesAgilityInput());
    PairAbility.register(registrar, "axes", "herbalism", AbilitySlot.FIRST, ForestKeeper::new);
    PairAbility.register(registrar, "axes", "architect", AbilitySlot.FIRST, Transplant::new);
    PairAbility.register(registrar, "axes", "crafting", AbilitySlot.FIRST, SalvageSunder::new);
    PairAbility.register(registrar, "axes", "nether", AbilitySlot.SECOND, SoulfireThrow::new);
    PairAbility.register(registrar, "axes", "rift", AbilitySlot.FIRST, HomingHatchet::new);
    PairAbility.register(registrar, "axes", "hunter", AbilitySlot.FIRST, BloodUp::new);
    PairAbility.register(registrar, "axes", "hunter", AbilitySlot.SECOND, CullingThrow::new);
    PairAbility.register(registrar, "axes", "hunter", AbilitySlot.THIRD, BroughtLow::new);
    PairAbility.register(registrar, "axes", "seaborne", AbilitySlot.FIRST, TideboundAxe::new);
    PairAbility.register(registrar, "axes", "seaborne", AbilitySlot.SECOND, JetCleave::new);
    PairAbility.register(registrar, "axes", "seaborne", AbilitySlot.THIRD, DriftwoodHide::new);
    PairAbility.register(registrar, "axes", "crafting", AbilitySlot.SECOND, SpareHatchets::new);
    PairAbility.register(registrar, "axes", "crafting", AbilitySlot.THIRD, HonedBit::new);
    PairAbility.register(registrar, "axes", "agility", AbilitySlot.FIRST, MomentumSmash::new);
    PairAbility.register(registrar, "axes", "agility", AbilitySlot.SECOND, HatchetTether::new);
    PairAbility.register(registrar, "axes", "agility", AbilitySlot.THIRD, Headlong::new);
    PairAbility.register(registrar, "axes", "discovery", AbilitySlot.FIRST, WeakGrain::new);
    PairAbility.register(registrar, "axes", "discovery", AbilitySlot.SECOND, LongLook::new);
    PairAbility.register(registrar, "axes", "discovery", AbilitySlot.THIRD, Hackles::new);
    PairAbility.register(registrar, "axes", "kinetics", AbilitySlot.FIRST, MomentumThrow::new);
    PairAbility.register(registrar, "axes", "kinetics", AbilitySlot.SECOND, Timber::new);
    PairAbility.register(registrar, "axes", "kinetics", AbilitySlot.THIRD, Counterweight::new);
    PairAbility.register(registrar, "axes", "stealth", AbilitySlot.FIRST, SilentHatchet::new);
    PairAbility.register(registrar, "axes", "stealth", AbilitySlot.SECOND, LeafCurtain::new);
    PairAbility.register(registrar, "axes", "stealth", AbilitySlot.THIRD, BlindingSplinter::new);
    PairAbility.register(registrar, "axes", "enchanting", AbilitySlot.FIRST, ArcaneEdge::new);
    PairAbility.register(registrar, "axes", "enchanting", AbilitySlot.SECOND, Spellbark::new);
    PairAbility.register(registrar, "axes", "enchanting", AbilitySlot.THIRD, InscribedGround::new);
    PairAbility.register(registrar, "axes", "nether", AbilitySlot.FIRST, WitheringBite::new);
    PairAbility.register(registrar, "axes", "nether", AbilitySlot.THIRD, SlagBurst::new);
    PairAbility.register(registrar, "axes", "swords", AbilitySlot.FIRST, RedArc::new);
    PairAbility.register(registrar, "axes", "swords", AbilitySlot.SECOND, AxeRiposte::new);
    PairAbility.register(registrar, "axes", "swords", AbilitySlot.THIRD, FlowingAxe::new);
    PairAbility.register(registrar, "axes", "blocking", AbilitySlot.FIRST, AxeAndBoard::new);
    PairAbility.register(registrar, "axes", "blocking", AbilitySlot.SECOND, BulwarkRush::new);
    PairAbility.register(registrar, "axes", "blocking", AbilitySlot.THIRD, SplinterGuard::new);
    PairAbility.register(registrar, "axes", "excavation", AbilitySlot.FIRST, SappersThrow::new);
    PairAbility.register(registrar, "axes", "excavation", AbilitySlot.SECOND, Uproot::new);
    PairAbility.register(registrar, "axes", "excavation", AbilitySlot.THIRD, RivenEarth::new);
    PairAbility.register(registrar, "axes", "pickaxe", AbilitySlot.FIRST, FloorBreaker::new);
    PairAbility.register(registrar, "axes", "pickaxe", AbilitySlot.SECOND, OreHatchet::new);
    PairAbility.register(registrar, "axes", "pickaxe", AbilitySlot.THIRD, QuarrySwing::new);
    PairAbility.register(registrar, "axes", "taming", AbilitySlot.FIRST, FetchTheHatchet::new);
    PairAbility.register(registrar, "axes", "taming", AbilitySlot.SECOND, LaunchAndSnap::new);
    PairAbility.register(registrar, "axes", "taming", AbilitySlot.THIRD, BarkCoat::new);
    PairAbility.register(registrar, "axes", "brewing", AbilitySlot.FIRST, SteepedEdge::new);
    PairAbility.register(registrar, "axes", "brewing", AbilitySlot.SECOND, DrawnVenom::new);
    PairAbility.register(registrar, "axes", "brewing", AbilitySlot.THIRD, SunderedBrew::new);
    PairAbility.register(registrar, "axes", "golemancy", AbilitySlot.FIRST, IronEchoSlam::new);
    PairAbility.register(registrar, "axes", "golemancy", AbilitySlot.SECOND, IronbarkBond::new);
    PairAbility.register(registrar, "axes", "golemancy", AbilitySlot.THIRD, CarpentersMend::new);
    PairAbility.register(registrar, "axes", "ranged", AbilitySlot.FIRST, RangersHatchet::new);
    PairAbility.register(registrar, "axes", "ranged", AbilitySlot.SECOND, RecoilThrow::new);
    PairAbility.register(registrar, "axes", "ranged", AbilitySlot.THIRD, FellingBlow::new);
    PairAbility.register(registrar, "axes", "tragoul", AbilitySlot.FIRST, BloodCleave::new);
    PairAbility.register(registrar, "axes", "tragoul", AbilitySlot.SECOND, GraveHatchet::new);
    PairAbility.register(registrar, "axes", "tragoul", AbilitySlot.THIRD, BoneBark::new);
    PairAbility.register(registrar, "axes", "architect", AbilitySlot.SECOND, ThrownWall::new);
    PairAbility.register(registrar, "axes", "architect", AbilitySlot.THIRD, Throwline::new);
    PairAbility.register(registrar, "axes", "chronos", AbilitySlot.FIRST, HangingMoment::new);
    PairAbility.register(registrar, "axes", "chronos", AbilitySlot.SECOND, SlowingHatchet::new);
    PairAbility.register(registrar, "axes", "chronos", AbilitySlot.THIRD, GrowthRings::new);
    PairAbility.register(registrar, "axes", "herbalism", AbilitySlot.SECOND, GreenSap::new);
    PairAbility.register(registrar, "axes", "herbalism", AbilitySlot.THIRD, BriarHaft::new);
    PairAbility.register(registrar, "axes", "rift", AbilitySlot.SECOND, LongChop::new);
    PairAbility.register(registrar, "axes", "rift", AbilitySlot.THIRD, SplittingBlink::new);
    PairAbility.register(registrar, "axes", "unarmed", AbilitySlot.FIRST, HaftShove::new);
    PairAbility.register(registrar, "axes", "unarmed", AbilitySlot.SECOND, EmptyHanded::new);
    PairAbility.register(registrar, "axes", "unarmed", AbilitySlot.THIRD, SplinterKnuckles::new);
  }
}
