package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;

/** The abilities of the mutations Kinetics leads. */
public final class KineticsPairs {
  private KineticsPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "kinetics", "agility", AbilitySlot.FIRST, BreakfallQuake::new);
    PairAbility.register(registrar, "kinetics", "agility", AbilitySlot.SECOND, WallRun::new);
    PairAbility.register(registrar, "kinetics", "agility", AbilitySlot.THIRD, SkewerSlide::new);
    PairAbility.register(registrar, "kinetics", "excavation", AbilitySlot.FIRST, FaultLine::new);
    PairAbility.register(registrar, "kinetics", "excavation", AbilitySlot.SECOND, MoleStrike::new);
    PairAbility.register(registrar, "kinetics", "excavation", AbilitySlot.THIRD, EarthenMantle::new);
    PairAbility.register(registrar, "kinetics", "hunter", AbilitySlot.FIRST, BroughtToBay::new);
    PairAbility.register(registrar, "kinetics", "hunter", AbilitySlot.SECOND, Pounce::new);
    PairAbility.register(registrar, "kinetics", "hunter", AbilitySlot.THIRD, StakedSnare::new);
    PairAbility.register(registrar, "kinetics", "pickaxe", AbilitySlot.FIRST, DrillLance::new);
    PairAbility.register(registrar, "kinetics", "pickaxe", AbilitySlot.SECOND, ShedStone::new);
    PairAbility.register(registrar, "kinetics", "pickaxe", AbilitySlot.THIRD, StruckRock::new);
    PairAbility.register(registrar, "kinetics", "taming", AbilitySlot.FIRST, PackLaunch::new);
    PairAbility.register(registrar, "kinetics", "taming", AbilitySlot.SECOND, MountedLunge::new);
    PairAbility.register(registrar, "kinetics", "taming", AbilitySlot.THIRD, PackBrace::new);
    PairAbility.register(registrar, "kinetics", "axes", AbilitySlot.FIRST, HurledMaul::new);
    PairAbility.register(registrar, "kinetics", "axes", AbilitySlot.SECOND, HewAndHammer::new);
    PairAbility.register(registrar, "kinetics", "axes", AbilitySlot.THIRD, CleavingLance::new);
    PairAbility.register(registrar, "kinetics", "discovery", AbilitySlot.FIRST, SoundingSlam::new);
    PairAbility.register(registrar, "kinetics", "discovery", AbilitySlot.SECOND, StudiedStrike::new);
    PairAbility.register(registrar, "kinetics", "discovery", AbilitySlot.THIRD, LongHaul::new);
    PairAbility.register(registrar, "kinetics", "golemancy", AbilitySlot.FIRST, LanceRally::new);
    PairAbility.register(registrar, "kinetics", "golemancy", AbilitySlot.SECOND, BulwarkCall::new);
    PairAbility.register(registrar, "kinetics", "golemancy", AbilitySlot.THIRD, GolemCatapult::new);
    PairAbility.register(registrar, "kinetics", "herbalism", AbilitySlot.FIRST, BrambleCrater::new);
    PairAbility.register(registrar, "kinetics", "herbalism", AbilitySlot.SECOND, HeartyBlow::new);
    PairAbility.register(registrar, "kinetics", "herbalism", AbilitySlot.THIRD, ThreshingWind::new);
    PairAbility.register(registrar, "kinetics", "ranged", AbilitySlot.FIRST, SmashVolley::new);
    PairAbility.register(registrar, "kinetics", "ranged", AbilitySlot.SECOND, TetherShot::new);
    PairAbility.register(registrar, "kinetics", "ranged", AbilitySlot.THIRD, SkyJuggle::new);
    PairAbility.register(registrar, "kinetics", "tragoul", AbilitySlot.FIRST, GraveSmash::new);
    PairAbility.register(registrar, "kinetics", "tragoul", AbilitySlot.SECOND, LanceDrain::new);
    PairAbility.register(registrar, "kinetics", "tragoul", AbilitySlot.THIRD, BracedMarrow::new);
    PairAbility.register(registrar, "kinetics", "rift", AbilitySlot.FIRST, BlinkSmash::new);
    PairAbility.register(registrar, "kinetics", "rift", AbilitySlot.SECOND, VoidShove::new);
    PairAbility.register(registrar, "kinetics", "rift", AbilitySlot.THIRD, PhaseLunge::new);
    PairAbility.register(registrar, "kinetics", "unarmed", AbilitySlot.FIRST, TitanGrip::new);
    PairAbility.register(registrar, "kinetics", "unarmed", AbilitySlot.SECOND, SmallFists::new);
    PairAbility.register(registrar, "kinetics", "unarmed", AbilitySlot.THIRD, AirCatch::new);
    PairAbility.register(registrar, "kinetics", "blocking", AbilitySlot.FIRST, LandingGuard::new);
    PairAbility.register(registrar, "kinetics", "blocking", AbilitySlot.SECOND, ShieldedCharge::new);
    PairAbility.register(registrar, "kinetics", "blocking", AbilitySlot.THIRD, PhalanxJab::new);
    PairAbility.register(registrar, "kinetics", "crafting", AbilitySlot.FIRST, ScrapSmash::new);
    PairAbility.register(registrar, "kinetics", "crafting", AbilitySlot.SECOND, AnvilDrop::new);
    PairAbility.register(registrar, "kinetics", "crafting", AbilitySlot.THIRD, OverbuiltCharges::new);
    PairAbility.register(registrar, "kinetics", "seaborne", AbilitySlot.FIRST, DepthCharge::new);
    PairAbility.register(registrar, "kinetics", "seaborne", AbilitySlot.SECOND, WaterSkim::new);
    PairAbility.register(registrar, "kinetics", "seaborne", AbilitySlot.THIRD, ThunderSmash::new);
    PairAbility.register(registrar, "kinetics", "architect", AbilitySlot.FIRST, ShrapnelSmash::new);
    PairAbility.register(registrar, "kinetics", "architect", AbilitySlot.SECOND, PillarLaunch::new);
    PairAbility.register(registrar, "kinetics", "architect", AbilitySlot.THIRD, Palisade::new);
    PairAbility.register(registrar, "kinetics", "brewing", AbilitySlot.FIRST, BrewedImpact::new);
    PairAbility.register(registrar, "kinetics", "brewing", AbilitySlot.SECOND, ShatteredFlask::new);
    PairAbility.register(registrar, "kinetics", "brewing", AbilitySlot.THIRD, BattleBrew::new);
    PairAbility.register(registrar, "kinetics", "chronos", AbilitySlot.FIRST, StoppedImpact::new);
    PairAbility.register(registrar, "kinetics", "chronos", AbilitySlot.SECOND, Aftershock::new);
    PairAbility.register(registrar, "kinetics", "chronos", AbilitySlot.THIRD, RecoiledCharge::new);
    PairAbility.register(registrar, "kinetics", "enchanting", AbilitySlot.FIRST, TornFolio::new);
    PairAbility.register(registrar, "kinetics", "enchanting", AbilitySlot.SECOND, SpellSplash::new);
    PairAbility.register(registrar, "kinetics", "enchanting", AbilitySlot.THIRD, BorrowedWeight::new);
    PairAbility.register(registrar, "kinetics", "stealth", AbilitySlot.FIRST, ShadowDrop::new);
    PairAbility.register(registrar, "kinetics", "stealth", AbilitySlot.SECOND, LungeShade::new);
    PairAbility.register(registrar, "kinetics", "stealth", AbilitySlot.THIRD, PocketHush::new);
    PairAbility.register(registrar, "kinetics", "nether", AbilitySlot.FIRST, WitheringCrater::new);
    PairAbility.register(registrar, "kinetics", "nether", AbilitySlot.SECOND, SoulfireBrand::new);
    PairAbility.register(registrar, "kinetics", "nether", AbilitySlot.THIRD, BlastRider::new);
    PairAbility.register(registrar, "kinetics", "swords", AbilitySlot.FIRST, RunningWound::new);
    PairAbility.register(registrar, "kinetics", "swords", AbilitySlot.SECOND, AnvilToBlade::new);
    PairAbility.register(registrar, "kinetics", "swords", AbilitySlot.THIRD, PinnedStride::new);
  }
}
