package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;

/** The abilities of the mutations Agility leads. */
public final class AgilityPairs {
  private AgilityPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "agility", "architect", AbilitySlot.FIRST, RunningBridge::new);
    PairAbility.register(registrar, "agility", "architect", AbilitySlot.SECOND, PocketHandhold::new);
    PairAbility.register(registrar, "agility", "architect", AbilitySlot.THIRD, ScaffoldClimber::new);
    PairAbility.register(registrar, "agility", "discovery", AbilitySlot.FIRST, BearingDash::new);
    PairAbility.register(registrar, "agility", "discovery", AbilitySlot.SECOND, StoneStride::new);
    PairAbility.register(registrar, "agility", "discovery", AbilitySlot.THIRD, StudiedDodge::new);
    PairAbility.register(registrar, "agility", "kinetics", AbilitySlot.FIRST, SidewaysSmash::new);
    PairAbility.register(registrar, "agility", "kinetics", AbilitySlot.SECOND, SlickSlide::new);
    PairAbility.register(registrar, "agility", "kinetics", AbilitySlot.THIRD, DiveRoll::new);
    PairAbility.register(registrar, "agility", "stealth", AbilitySlot.FIRST, BlurSprint::new);
    PairAbility.register(registrar, "agility", "stealth", AbilitySlot.SECOND, ShadowDash::new);
    PairAbility.register(registrar, "agility", "stealth", AbilitySlot.THIRD, TuckAndVanish::new);
    PairAbility.register(registrar, "agility", "axes", AbilitySlot.FIRST, SplittingDash::new);
    PairAbility.register(registrar, "agility", "axes", AbilitySlot.SECOND, BarkSprint::new);
    PairAbility.register(registrar, "agility", "axes", AbilitySlot.THIRD, RisingHew::new);
    PairAbility.register(registrar, "agility", "enchanting", AbilitySlot.FIRST, RoadwornRunes::new);
    PairAbility.register(registrar, "agility", "enchanting", AbilitySlot.SECOND, StudiedRoll::new);
    PairAbility.register(registrar, "agility", "enchanting", AbilitySlot.THIRD, WardedReflexes::new);
    PairAbility.register(registrar, "agility", "nether", AbilitySlot.FIRST, EmberSkim::new);
    PairAbility.register(registrar, "agility", "nether", AbilitySlot.SECOND, GapVault::new);
    PairAbility.register(registrar, "agility", "nether", AbilitySlot.THIRD, BlastRider::new);
    PairAbility.register(registrar, "agility", "swords", AbilitySlot.FIRST, WallSpringCut::new);
    PairAbility.register(registrar, "agility", "swords", AbilitySlot.SECOND, LowSlash::new);
    PairAbility.register(registrar, "agility", "swords", AbilitySlot.THIRD, SpringbackRiposte::new);
    PairAbility.register(registrar, "agility", "blocking", AbilitySlot.FIRST, KiteShield::new);
    PairAbility.register(registrar, "agility", "blocking", AbilitySlot.SECOND, ShieldRoll::new);
    PairAbility.register(registrar, "agility", "blocking", AbilitySlot.THIRD, SlideTackle::new);
    PairAbility.register(registrar, "agility", "excavation", AbilitySlot.FIRST, SandSwimmer::new);
    PairAbility.register(registrar, "agility", "excavation", AbilitySlot.SECOND, DuneRunner::new);
    PairAbility.register(registrar, "agility", "excavation", AbilitySlot.THIRD, KickedDirt::new);
    PairAbility.register(registrar, "agility", "pickaxe", AbilitySlot.FIRST, BreachingDash::new);
    PairAbility.register(registrar, "agility", "pickaxe", AbilitySlot.SECOND, PickBrake::new);
    PairAbility.register(registrar, "agility", "pickaxe", AbilitySlot.THIRD, QuarryLegs::new);
    PairAbility.register(registrar, "agility", "taming", AbilitySlot.FIRST, SaddleDrop::new);
    PairAbility.register(registrar, "agility", "taming", AbilitySlot.SECOND, RunningPack::new);
    PairAbility.register(registrar, "agility", "taming", AbilitySlot.THIRD, LeapFrog::new);
    PairAbility.register(registrar, "agility", "brewing", AbilitySlot.FIRST, RunningDose::new);
    PairAbility.register(registrar, "agility", "brewing", AbilitySlot.SECOND, CloudSkimmer::new);
    PairAbility.register(registrar, "agility", "brewing", AbilitySlot.THIRD, BottleDodge::new);
    PairAbility.register(registrar, "agility", "golemancy", AbilitySlot.FIRST, IronSpringboard::new);
    PairAbility.register(registrar, "agility", "golemancy", AbilitySlot.SECOND, FallBack::new);
    PairAbility.register(registrar, "agility", "golemancy", AbilitySlot.THIRD, GolemCatch::new);
    PairAbility.register(registrar, "agility", "ranged", AbilitySlot.FIRST, ArrowPitons::new);
    PairAbility.register(registrar, "agility", "ranged", AbilitySlot.SECOND, SlidingDraw::new);
    PairAbility.register(registrar, "agility", "ranged", AbilitySlot.THIRD, ReturnFire::new);
    PairAbility.register(registrar, "agility", "tragoul", AbilitySlot.FIRST, BloodlineDash::new);
    PairAbility.register(registrar, "agility", "tragoul", AbilitySlot.SECOND, HamstringSlide::new);
    PairAbility.register(registrar, "agility", "tragoul", AbilitySlot.THIRD, BoneRoll::new);
    PairAbility.register(registrar, "agility", "chronos", AbilitySlot.FIRST, WallStasis::new);
    PairAbility.register(registrar, "agility", "chronos", AbilitySlot.THIRD, FamiliarVolley::new);
    PairAbility.register(registrar, "agility", "herbalism", AbilitySlot.FIRST, RunningHarvest::new);
    PairAbility.register(registrar, "agility", "herbalism", AbilitySlot.SECOND, HaystackRoll::new);
    PairAbility.register(registrar, "agility", "herbalism", AbilitySlot.THIRD, WellFedStride::new);
    PairAbility.register(registrar, "agility", "rift", AbilitySlot.FIRST, PhaseDash::new);
    PairAbility.register(registrar, "agility", "rift", AbilitySlot.SECOND, SlipstreamPocket::new);
    PairAbility.register(registrar, "agility", "unarmed", AbilitySlot.FIRST, FlyingKick::new);
    PairAbility.register(registrar, "agility", "unarmed", AbilitySlot.SECOND, WallKick::new);
    PairAbility.register(registrar, "agility", "unarmed", AbilitySlot.THIRD, LightPlating::new);
    PairAbility.register(registrar, "agility", "crafting", AbilitySlot.FIRST, TailoredStride::new);
    PairAbility.register(registrar, "agility", "crafting", AbilitySlot.SECOND, RunnersRation::new);
    PairAbility.register(registrar, "agility", "crafting", AbilitySlot.THIRD, ShedPlating::new);
    PairAbility.register(registrar, "agility", "hunter", AbilitySlot.FIRST, RunItDown::new);
    PairAbility.register(registrar, "agility", "hunter", AbilitySlot.SECOND, SlidingTackle::new);
    PairAbility.register(registrar, "agility", "hunter", AbilitySlot.THIRD, QuarryPounce::new);
    PairAbility.register(registrar, "agility", "seaborne", AbilitySlot.FIRST, SkippingStone::new);
    PairAbility.register(registrar, "agility", "seaborne", AbilitySlot.SECOND, WaterfallLatch::new);
    PairAbility.register(registrar, "agility", "seaborne", AbilitySlot.THIRD, InkKick::new);
    PairAbility.register(registrar, "agility", "chronos", AbilitySlot.SECOND, EchoDash::new);
    PairAbility.register(registrar, "agility", "rift", AbilitySlot.THIRD, BlinkReflex::new);
  }
}
