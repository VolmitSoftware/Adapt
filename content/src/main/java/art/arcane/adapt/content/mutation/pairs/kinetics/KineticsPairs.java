package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.MomentumBank;

/** The abilities of the mutations Kinetics leads. */
public final class KineticsPairs {
  private KineticsPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "kinetics", "agility", AbilitySlot.FIRST, MomentumBank::new);
    PairAbility.register(registrar, "kinetics", "agility", AbilitySlot.SECOND, WallPlantSmash::new);
    PairAbility.register(registrar, "kinetics", "agility", AbilitySlot.THIRD, BracedSprint::new);
    PairAbility.register(registrar, "kinetics", "excavation", AbilitySlot.FIRST, CraterSmash::new);
    PairAbility.register(registrar, "kinetics", "excavation", AbilitySlot.SECOND, KickedDust::new);
    PairAbility.register(registrar, "kinetics", "excavation", AbilitySlot.THIRD, SandbagBrace::new);
    PairAbility.register(registrar, "kinetics", "hunter", AbilitySlot.FIRST, HuntingSmash::new);
    PairAbility.register(registrar, "kinetics", "hunter", AbilitySlot.SECOND, DesperateZone::new);
    PairAbility.register(registrar, "kinetics", "hunter", AbilitySlot.THIRD, CoiledFrame::new);
    PairAbility.register(registrar, "kinetics", "pickaxe", AbilitySlot.FIRST, LungeBore::new);
    PairAbility.register(registrar, "kinetics", "pickaxe", AbilitySlot.SECOND, StoneFrame::new);
    PairAbility.register(registrar, "kinetics", "pickaxe", AbilitySlot.THIRD, SpearChisel::new);
    PairAbility.register(registrar, "kinetics", "taming", AbilitySlot.FIRST, PackLaunch::new);
    PairAbility.register(registrar, "kinetics", "taming", AbilitySlot.SECOND, MountedLunge::new);
    PairAbility.register(registrar, "kinetics", "taming", AbilitySlot.THIRD, PackBrace::new);
    PairAbility.register(registrar, "kinetics", "axes", AbilitySlot.FIRST, SplittingSmash::new);
    PairAbility.register(registrar, "kinetics", "axes", AbilitySlot.SECOND, TimberQuake::new);
    PairAbility.register(registrar, "kinetics", "axes", AbilitySlot.THIRD, PinningSunder::new);
    PairAbility.register(registrar, "kinetics", "discovery", AbilitySlot.FIRST, SeismicSurvey::new);
    PairAbility.register(registrar, "kinetics", "discovery", AbilitySlot.SECOND, PocketBrushing::new);
    PairAbility.register(registrar, "kinetics", "discovery", AbilitySlot.THIRD, MappedGround::new);
    PairAbility.register(registrar, "kinetics", "golemancy", AbilitySlot.FIRST, LanceRally::new);
    PairAbility.register(registrar, "kinetics", "golemancy", AbilitySlot.SECOND, GolemAnchor::new);
    PairAbility.register(registrar, "kinetics", "golemancy", AbilitySlot.THIRD, GolemCatapult::new);
    PairAbility.register(registrar, "kinetics", "herbalism", AbilitySlot.FIRST, SeedingSmash::new);
    PairAbility.register(registrar, "kinetics", "herbalism", AbilitySlot.SECOND, AerialSowing::new);
    PairAbility.register(registrar, "kinetics", "herbalism", AbilitySlot.THIRD, BrambleShove::new);
    PairAbility.register(registrar, "kinetics", "ranged", AbilitySlot.FIRST, QuiverQuake::new);
    PairAbility.register(registrar, "kinetics", "ranged", AbilitySlot.SECOND, DrivenShafts::new);
    PairAbility.register(registrar, "kinetics", "ranged", AbilitySlot.THIRD, BracedDraw::new);
    PairAbility.register(registrar, "kinetics", "tragoul", AbilitySlot.FIRST, GraveSmash::new);
    PairAbility.register(registrar, "kinetics", "tragoul", AbilitySlot.SECOND, LanceDrain::new);
    PairAbility.register(registrar, "kinetics", "tragoul", AbilitySlot.THIRD, BracedMarrow::new);
    PairAbility.register(registrar, "kinetics", "rift", AbilitySlot.FIRST, CarriedFall::new);
    PairAbility.register(registrar, "kinetics", "rift", AbilitySlot.SECOND, SoftPearl::new);
    PairAbility.register(registrar, "kinetics", "rift", AbilitySlot.THIRD, PhaseLunge::new);
    PairAbility.register(registrar, "kinetics", "unarmed", AbilitySlot.FIRST, TitanGrip::new);
    PairAbility.register(registrar, "kinetics", "unarmed", AbilitySlot.SECOND, SmallFists::new);
    PairAbility.register(registrar, "kinetics", "unarmed", AbilitySlot.THIRD, AirCatch::new);
    PairAbility.register(registrar, "kinetics", "blocking", AbilitySlot.FIRST, ShieldComet::new);
    PairAbility.register(registrar, "kinetics", "blocking", AbilitySlot.SECOND, ShieldedCharge::new);
    PairAbility.register(registrar, "kinetics", "blocking", AbilitySlot.THIRD, DeadZoneGuard::new);
    PairAbility.register(registrar, "kinetics", "crafting", AbilitySlot.FIRST, ScrapSmash::new);
    PairAbility.register(registrar, "kinetics", "crafting", AbilitySlot.SECOND, SweepLunge::new);
    PairAbility.register(registrar, "kinetics", "crafting", AbilitySlot.THIRD, ForgedFooting::new);
    PairAbility.register(registrar, "kinetics", "seaborne", AbilitySlot.FIRST, DepthCharge::new);
    PairAbility.register(registrar, "kinetics", "seaborne", AbilitySlot.SECOND, WaterSkim::new);
    PairAbility.register(registrar, "kinetics", "seaborne", AbilitySlot.THIRD, ThunderSmash::new);
    PairAbility.register(registrar, "kinetics", "architect", AbilitySlot.FIRST, ShrapnelSmash::new);
    PairAbility.register(registrar, "kinetics", "architect", AbilitySlot.SECOND, SteppingHop::new);
    PairAbility.register(registrar, "kinetics", "architect", AbilitySlot.THIRD, WallShove::new);
    PairAbility.register(registrar, "kinetics", "brewing", AbilitySlot.FIRST, BrewedImpact::new);
    PairAbility.register(registrar, "kinetics", "brewing", AbilitySlot.SECOND, TippedSpear::new);
    PairAbility.register(registrar, "kinetics", "brewing", AbilitySlot.THIRD, DrivenIn::new);
    PairAbility.register(registrar, "kinetics", "chronos", AbilitySlot.FIRST, PinnedInTime::new);
    PairAbility.register(registrar, "kinetics", "chronos", AbilitySlot.SECOND, BracedDebt::new);
    PairAbility.register(registrar, "kinetics", "chronos", AbilitySlot.THIRD, RecoiledCharge::new);
    PairAbility.register(registrar, "kinetics", "enchanting", AbilitySlot.FIRST, EnchantBreaker::new);
    PairAbility.register(registrar, "kinetics", "enchanting", AbilitySlot.SECOND, LongArmStudy::new);
    PairAbility.register(registrar, "kinetics", "enchanting", AbilitySlot.THIRD, RunningEdge::new);
    PairAbility.register(registrar, "kinetics", "stealth", AbilitySlot.FIRST, ShadowDrop::new);
    PairAbility.register(registrar, "kinetics", "stealth", AbilitySlot.SECOND, LungeShade::new);
    PairAbility.register(registrar, "kinetics", "stealth", AbilitySlot.THIRD, PocketHush::new);
    PairAbility.register(registrar, "kinetics", "nether", AbilitySlot.FIRST, HotLanding::new);
    PairAbility.register(registrar, "kinetics", "nether", AbilitySlot.SECOND, BurningLance::new);
    PairAbility.register(registrar, "kinetics", "nether", AbilitySlot.THIRD, QuakeShelter::new);
    PairAbility.register(registrar, "kinetics", "swords", AbilitySlot.FIRST, RunningWound::new);
    PairAbility.register(registrar, "kinetics", "swords", AbilitySlot.SECOND, AnvilToBlade::new);
    PairAbility.register(registrar, "kinetics", "swords", AbilitySlot.THIRD, PinnedStride::new);
  }
}
