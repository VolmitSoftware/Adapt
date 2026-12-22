package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;

/** The abilities of the mutations Agility leads. */
public final class AgilityPairs {
  private AgilityPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    AgilityMoves.register(registrar);
    PairAbility.register(registrar, "agility", "architect", AbilitySlot.FIRST, RunningBridge::new);
    PairAbility.register(registrar, "agility", "architect", AbilitySlot.SECOND, SurveyorsRun::new);
    PairAbility.register(registrar, "agility", "architect", AbilitySlot.THIRD, CrowsNest::new);
    PairAbility.register(registrar, "agility", "discovery", AbilitySlot.FIRST, LookoutLeap::new);
    PairAbility.register(registrar, "agility", "discovery", AbilitySlot.SECOND, WaymarkRun::new);
    PairAbility.register(registrar, "agility", "discovery", AbilitySlot.THIRD, StudiedDodge::new);
    PairAbility.register(registrar, "agility", "kinetics", AbilitySlot.FIRST, SidewaysSmash::new);
    PairAbility.register(registrar, "agility", "kinetics", AbilitySlot.SECOND, Hopscotch::new);
    PairAbility.register(registrar, "agility", "kinetics", AbilitySlot.THIRD, HomingComet::new);
    PairAbility.register(registrar, "agility", "stealth", AbilitySlot.FIRST, BlurSprint::new);
    PairAbility.register(registrar, "agility", "stealth", AbilitySlot.SECOND, ShadowDash::new);
    PairAbility.register(registrar, "agility", "stealth", AbilitySlot.THIRD, TuckAndVanish::new);
    PairAbility.register(registrar, "agility", "axes", AbilitySlot.FIRST, SplittingDash::new);
    PairAbility.register(registrar, "agility", "axes", AbilitySlot.SECOND, BarkSprint::new);
    PairAbility.register(registrar, "agility", "axes", AbilitySlot.THIRD, FellingBlow::new);
    PairAbility.register(registrar, "agility", "enchanting", AbilitySlot.FIRST, RuneGlide::new);
    PairAbility.register(registrar, "agility", "enchanting", AbilitySlot.SECOND, GatheredRunes::new);
    PairAbility.register(registrar, "agility", "enchanting", AbilitySlot.THIRD, WardedReflexes::new);
    PairAbility.register(registrar, "agility", "nether", AbilitySlot.FIRST, Hellbounce::new);
    PairAbility.register(registrar, "agility", "nether", AbilitySlot.SECOND, EmberWake::new);
    PairAbility.register(registrar, "agility", "nether", AbilitySlot.THIRD, BlastOff::new);
    PairAbility.register(registrar, "agility", "swords", AbilitySlot.FIRST, WallSpringCut::new);
    PairAbility.register(registrar, "agility", "swords", AbilitySlot.SECOND, LowSlash::new);
    PairAbility.register(registrar, "agility", "swords", AbilitySlot.THIRD, SpringbackRiposte::new);
    PairAbility.register(registrar, "agility", "blocking", AbilitySlot.FIRST, RunningGuard::new);
    PairAbility.register(registrar, "agility", "blocking", AbilitySlot.SECOND, KiteShield::new);
    PairAbility.register(registrar, "agility", "blocking", AbilitySlot.THIRD, SlideTackle::new);
    PairAbility.register(registrar, "agility", "excavation", AbilitySlot.FIRST, Earthswim::new);
    PairAbility.register(registrar, "agility", "excavation", AbilitySlot.SECOND, RollingLoam::new);
    PairAbility.register(registrar, "agility", "excavation", AbilitySlot.THIRD, KickedDirt::new);
    PairAbility.register(registrar, "agility", "pickaxe", AbilitySlot.FIRST, BoreDash::new);
    PairAbility.register(registrar, "agility", "pickaxe", AbilitySlot.SECOND, IceAxe::new);
    PairAbility.register(registrar, "agility", "pickaxe", AbilitySlot.THIRD, TunnelRunner::new);
    PairAbility.register(registrar, "agility", "taming", AbilitySlot.FIRST, SaddleDrop::new);
    PairAbility.register(registrar, "agility", "taming", AbilitySlot.SECOND, RunningPack::new);
    PairAbility.register(registrar, "agility", "taming", AbilitySlot.THIRD, LeapFrog::new);
    PairAbility.register(registrar, "agility", "brewing", AbilitySlot.FIRST, RunningDose::new);
    PairAbility.register(registrar, "agility", "brewing", AbilitySlot.SECOND, CarriedVenom::new);
    PairAbility.register(registrar, "agility", "brewing", AbilitySlot.THIRD, ApexVolley::new);
    PairAbility.register(registrar, "agility", "golemancy", AbilitySlot.FIRST, RallyCharge::new);
    PairAbility.register(registrar, "agility", "golemancy", AbilitySlot.SECOND, IronExchange::new);
    PairAbility.register(registrar, "agility", "golemancy", AbilitySlot.THIRD, IronStampede::new);
    PairAbility.register(registrar, "agility", "ranged", AbilitySlot.FIRST, HangShot::new);
    PairAbility.register(registrar, "agility", "ranged", AbilitySlot.SECOND, RunAndGun::new);
    PairAbility.register(registrar, "agility", "ranged", AbilitySlot.THIRD, ReturnFire::new);
    PairAbility.register(registrar, "agility", "tragoul", AbilitySlot.FIRST, BloodlineDash::new);
    PairAbility.register(registrar, "agility", "tragoul", AbilitySlot.SECOND, HamstringSlide::new);
    PairAbility.register(registrar, "agility", "tragoul", AbilitySlot.THIRD, BoneRoll::new);
    PairAbility.register(registrar, "agility", "chronos", AbilitySlot.FIRST, TimeWake::new);
    PairAbility.register(registrar, "agility", "chronos", AbilitySlot.SECOND, Snapback::new);
    PairAbility.register(registrar, "agility", "chronos", AbilitySlot.THIRD, BankedStride::new);
    PairAbility.register(registrar, "agility", "herbalism", AbilitySlot.FIRST, GrazingStride::new);
    PairAbility.register(registrar, "agility", "herbalism", AbilitySlot.SECOND, BrambleDash::new);
    PairAbility.register(registrar, "agility", "herbalism", AbilitySlot.THIRD, SwarmWake::new);
    PairAbility.register(registrar, "agility", "rift", AbilitySlot.FIRST, PhaseDash::new);
    PairAbility.register(registrar, "agility", "rift", AbilitySlot.SECOND, RiftLine::new);
    PairAbility.register(registrar, "agility", "unarmed", AbilitySlot.FIRST, FlyingKick::new);
    PairAbility.register(registrar, "agility", "unarmed", AbilitySlot.SECOND, WallKick::new);
    PairAbility.register(registrar, "agility", "unarmed", AbilitySlot.THIRD, LightPlating::new);
    PairAbility.register(registrar, "agility", "crafting", AbilitySlot.FIRST, TailoredStride::new);
    PairAbility.register(registrar, "agility", "crafting", AbilitySlot.SECOND, ForgedLine::new);
    PairAbility.register(registrar, "agility", "crafting", AbilitySlot.THIRD, SparePlates::new);
    PairAbility.register(registrar, "agility", "hunter", AbilitySlot.FIRST, RunItDown::new);
    PairAbility.register(registrar, "agility", "hunter", AbilitySlot.SECOND, SlidingTackle::new);
    PairAbility.register(registrar, "agility", "hunter", AbilitySlot.THIRD, NextQuarry::new);
    PairAbility.register(registrar, "agility", "seaborne", AbilitySlot.FIRST, WaterRunner::new);
    PairAbility.register(registrar, "agility", "seaborne", AbilitySlot.SECOND, HarpoonLeap::new);
    PairAbility.register(registrar, "agility", "seaborne", AbilitySlot.THIRD, InkKick::new);
    PairAbility.register(registrar, "agility", "rift", AbilitySlot.THIRD, ReturnRift::new);
  }
}
