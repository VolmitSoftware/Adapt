package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.AirDraw;
import art.arcane.adapt.content.mutation.signature.ReplayedShot;

/** The abilities of the mutations Ranged leads. */
public final class RangedPairs {
  private RangedPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "ranged", "agility", AbilitySlot.FIRST, AirDraw::new);
    PairAbility.register(registrar, "ranged", "chronos", AbilitySlot.FIRST, ReplayedShot::new);
    PairAbility.register(registrar, "ranged", "blocking", AbilitySlot.FIRST, PaviseArcher::new);
    PairAbility.register(registrar, "ranged", "blocking", AbilitySlot.SECOND, BashShot::new);
    PairAbility.register(registrar, "ranged", "blocking", AbilitySlot.THIRD, GrudgeSeeker::new);
    PairAbility.register(registrar, "ranged", "crafting", AbilitySlot.FIRST, QuiverCraft::new);
    PairAbility.register(registrar, "ranged", "crafting", AbilitySlot.SECOND, KeptTips::new);
    PairAbility.register(registrar, "ranged", "crafting", AbilitySlot.THIRD, BundledVolley::new);
    PairAbility.register(registrar, "ranged", "pickaxe", AbilitySlot.FIRST, MiningArrow::new);
    PairAbility.register(registrar, "ranged", "pickaxe", AbilitySlot.SECOND, StoneRecovery::new);
    PairAbility.register(registrar, "ranged", "pickaxe", AbilitySlot.THIRD, SightedOre::new);
    PairAbility.register(registrar, "ranged", "taming", AbilitySlot.FIRST, MarkingShot::new);
    PairAbility.register(registrar, "ranged", "taming", AbilitySlot.SECOND, HorseArcher::new);
    PairAbility.register(registrar, "ranged", "taming", AbilitySlot.THIRD, SpotterParrot::new);
    PairAbility.register(registrar, "ranged", "architect", AbilitySlot.FIRST, BankShotWalls::new);
    PairAbility.register(registrar, "ranged", "architect", AbilitySlot.SECOND, NailedDown::new);
    PairAbility.register(registrar, "ranged", "architect", AbilitySlot.THIRD, LadderArrow::new);
    PairAbility.register(registrar, "ranged", "brewing", AbilitySlot.FIRST, VialArrow::new);
    PairAbility.register(registrar, "ranged", "brewing", AbilitySlot.SECOND, ShatteringShot::new);
    PairAbility.register(registrar, "ranged", "brewing", AbilitySlot.THIRD, LoftedDose::new);
    PairAbility.register(registrar, "ranged", "chronos", AbilitySlot.SECOND, UnspentQuiver::new);
    PairAbility.register(registrar, "ranged", "chronos", AbilitySlot.THIRD, SlowingPin::new);
    PairAbility.register(registrar, "ranged", "enchanting", AbilitySlot.FIRST, DisenchantingShot::new);
    PairAbility.register(registrar, "ranged", "enchanting", AbilitySlot.SECOND, WardBreaker::new);
    PairAbility.register(registrar, "ranged", "enchanting", AbilitySlot.THIRD, RerollShot::new);
    PairAbility.register(registrar, "ranged", "kinetics", AbilitySlot.FIRST, PlungingShot::new);
    PairAbility.register(registrar, "ranged", "kinetics", AbilitySlot.SECOND, RecoilHop::new);
    PairAbility.register(registrar, "ranged", "kinetics", AbilitySlot.THIRD, DroppedWeight::new);
    PairAbility.register(registrar, "ranged", "tragoul", AbilitySlot.FIRST, MarrowArrows::new);
    PairAbility.register(registrar, "ranged", "tragoul", AbilitySlot.SECOND, WoundSeeker::new);
    PairAbility.register(registrar, "ranged", "tragoul", AbilitySlot.THIRD, FrailShot::new);
    PairAbility.register(registrar, "ranged", "rift", AbilitySlot.FIRST, ArrowPearl::new);
    PairAbility.register(registrar, "ranged", "rift", AbilitySlot.SECOND, RiftFetch::new);
    PairAbility.register(registrar, "ranged", "rift", AbilitySlot.THIRD, AnchorShot::new);
    PairAbility.register(registrar, "ranged", "unarmed", AbilitySlot.FIRST, SofteningShot::new);
    PairAbility.register(registrar, "ranged", "unarmed", AbilitySlot.SECOND, DisarmingShot::new);
    PairAbility.register(registrar, "ranged", "unarmed", AbilitySlot.THIRD, BareDraw::new);
    PairAbility.register(registrar, "ranged", "agility", AbilitySlot.SECOND, KickShot::new);
    PairAbility.register(registrar, "ranged", "agility", AbilitySlot.THIRD, RunningRelease::new);
    PairAbility.register(registrar, "ranged", "excavation", AbilitySlot.FIRST, DiggingShot::new);
    PairAbility.register(registrar, "ranged", "excavation", AbilitySlot.SECOND, SoftLandingRecovery::new);
    PairAbility.register(registrar, "ranged", "excavation", AbilitySlot.THIRD, SprayRicochet::new);
    PairAbility.register(registrar, "ranged", "hunter", AbilitySlot.FIRST, BloodFletching::new);
    PairAbility.register(registrar, "ranged", "hunter", AbilitySlot.SECOND, SnareBolt::new);
    PairAbility.register(registrar, "ranged", "hunter", AbilitySlot.THIRD, SteadyAim::new);
    PairAbility.register(registrar, "ranged", "seaborne", AbilitySlot.FIRST, WetFletching::new);
    PairAbility.register(registrar, "ranged", "seaborne", AbilitySlot.SECOND, SinkerArrows::new);
    PairAbility.register(registrar, "ranged", "seaborne", AbilitySlot.THIRD, SkippingShot::new);
    PairAbility.register(registrar, "ranged", "axes", AbilitySlot.FIRST, SplittingArrows::new);
    PairAbility.register(registrar, "ranged", "axes", AbilitySlot.SECOND, CleavingShot::new);
    PairAbility.register(registrar, "ranged", "axes", AbilitySlot.THIRD, FellingArrow::new);
    PairAbility.register(registrar, "ranged", "discovery", AbilitySlot.FIRST, ScoutArrow::new);
    PairAbility.register(registrar, "ranged", "discovery", AbilitySlot.SECOND, WeakSpot::new);
    PairAbility.register(registrar, "ranged", "discovery", AbilitySlot.THIRD, BrushShot::new);
    PairAbility.register(registrar, "ranged", "golemancy", AbilitySlot.FIRST, SpotterShot::new);
    PairAbility.register(registrar, "ranged", "golemancy", AbilitySlot.SECOND, GolemRicochet::new);
    PairAbility.register(registrar, "ranged", "golemancy", AbilitySlot.THIRD, AvengingShot::new);
    PairAbility.register(registrar, "ranged", "herbalism", AbilitySlot.FIRST, BrambleArrow::new);
    PairAbility.register(registrar, "ranged", "herbalism", AbilitySlot.SECOND, PollenArrow::new);
    PairAbility.register(registrar, "ranged", "herbalism", AbilitySlot.THIRD, ScarecrowStance::new);
    PairAbility.register(registrar, "ranged", "nether", AbilitySlot.FIRST, SkullArrow::new);
    PairAbility.register(registrar, "ranged", "nether", AbilitySlot.SECOND, HotRicochet::new);
    PairAbility.register(registrar, "ranged", "nether", AbilitySlot.THIRD, GoldenShot::new);
    PairAbility.register(registrar, "ranged", "stealth", AbilitySlot.FIRST, SilentShot::new);
    PairAbility.register(registrar, "ranged", "stealth", AbilitySlot.SECOND, TripShot::new);
    PairAbility.register(registrar, "ranged", "stealth", AbilitySlot.THIRD, SpottedPin::new);
    PairAbility.register(registrar, "ranged", "swords", AbilitySlot.FIRST, BarbedArrows::new);
    PairAbility.register(registrar, "ranged", "swords", AbilitySlot.SECOND, HamstringShot::new);
    PairAbility.register(registrar, "ranged", "swords", AbilitySlot.THIRD, JugglingShot::new);
  }
}
