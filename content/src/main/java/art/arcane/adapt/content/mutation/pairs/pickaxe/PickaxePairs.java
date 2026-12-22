package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;

/** The abilities of the mutations Pickaxes leads. */
public final class PickaxePairs {
  private PickaxePairs() {
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup(StoneSkinBank::forget, StoneSkinBank::reset));
    registrar.listener(new PairStateCleanup(PickaxeSignals::forget, PickaxeSignals::clear));
    PairAbility.register(registrar, "pickaxe", "architect", AbilitySlot.FIRST, TunnelBuilder::new);
    PairAbility.register(registrar, "pickaxe", "architect", AbilitySlot.SECOND, CutToPlan::new);
    PairAbility.register(registrar, "pickaxe", "architect", AbilitySlot.THIRD, Spanwork::new);
    PairAbility.register(registrar, "pickaxe", "brewing", AbilitySlot.FIRST, RushTonic::new);
    PairAbility.register(registrar, "pickaxe", "brewing", AbilitySlot.SECOND, Blackdamp::new);
    PairAbility.register(registrar, "pickaxe", "brewing", AbilitySlot.THIRD, PhilterSkin::new);
    PairAbility.register(registrar, "pickaxe", "chronos", AbilitySlot.FIRST, RewoundPick::new);
    PairAbility.register(registrar, "pickaxe", "chronos", AbilitySlot.SECOND, StoneDebt::new);
    PairAbility.register(registrar, "pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey::new);
    PairAbility.register(registrar, "pickaxe", "enchanting", AbilitySlot.FIRST, BookBoundPick::new);
    PairAbility.register(registrar, "pickaxe", "enchanting", AbilitySlot.SECOND, MendingPact::new);
    PairAbility.register(registrar, "pickaxe", "enchanting", AbilitySlot.THIRD, VeinExperience::new);
    PairAbility.register(registrar, "pickaxe", "kinetics", AbilitySlot.FIRST, DropShaft::new);
    PairAbility.register(registrar, "pickaxe", "kinetics", AbilitySlot.SECOND, Rockhammer::new);
    PairAbility.register(registrar, "pickaxe", "kinetics", AbilitySlot.THIRD, TitanBore::new);
    PairAbility.register(registrar, "pickaxe", "ranged", AbilitySlot.FIRST, StoneSplinters::new);
    PairAbility.register(registrar, "pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot::new);
    PairAbility.register(registrar, "pickaxe", "ranged", AbilitySlot.THIRD, QuarryArcher::new);
    PairAbility.register(registrar, "pickaxe", "tragoul", AbilitySlot.FIRST, BloodedPick::new);
    PairAbility.register(registrar, "pickaxe", "tragoul", AbilitySlot.SECOND, FossilRaise::new);
    PairAbility.register(registrar, "pickaxe", "tragoul", AbilitySlot.THIRD, GraveRobber::new);
    PairAbility.register(registrar, "pickaxe", "rift", AbilitySlot.FIRST, DeepPocketPick::new);
    PairAbility.register(registrar, "pickaxe", "rift", AbilitySlot.SECOND, SparePickPull::new);
    PairAbility.register(registrar, "pickaxe", "rift", AbilitySlot.THIRD, EndStoneRush::new);
    PairAbility.register(registrar, "pickaxe", "unarmed", AbilitySlot.FIRST, QuarryKnuckles::new);
    PairAbility.register(registrar, "pickaxe", "unarmed", AbilitySlot.SECOND, WarmedGrip::new);
    PairAbility.register(registrar, "pickaxe", "unarmed", AbilitySlot.THIRD, RockslideCharge::new);
    PairAbility.register(registrar, "pickaxe", "agility", AbilitySlot.FIRST, Cragbite::new);
    PairAbility.register(registrar, "pickaxe", "agility", AbilitySlot.SECOND, TunnelSprint::new);
    PairAbility.register(registrar, "pickaxe", "agility", AbilitySlot.THIRD, SeamHook::new);
    PairAbility.register(registrar, "pickaxe", "excavation", AbilitySlot.FIRST, PickAndSieve::new);
    PairAbility.register(registrar, "pickaxe", "excavation", AbilitySlot.SECOND, ClayVein::new);
    PairAbility.register(registrar, "pickaxe", "excavation", AbilitySlot.THIRD, SharedRhythm::new);
    PairAbility.register(registrar, "pickaxe", "hunter", AbilitySlot.FIRST, StoneListener::new);
    PairAbility.register(registrar, "pickaxe", "hunter", AbilitySlot.SECOND, SpawnerTrophy::new);
    PairAbility.register(registrar, "pickaxe", "hunter", AbilitySlot.THIRD, PitTrap::new);
    PairAbility.register(registrar, "pickaxe", "seaborne", AbilitySlot.FIRST, DryBore::new);
    PairAbility.register(registrar, "pickaxe", "seaborne", AbilitySlot.SECOND, SalvageScan::new);
    PairAbility.register(registrar, "pickaxe", "seaborne", AbilitySlot.THIRD, QuenchStrike::new);
    PairAbility.register(registrar, "pickaxe", "axes", AbilitySlot.FIRST, PickThrow::new);
    PairAbility.register(registrar, "pickaxe", "axes", AbilitySlot.SECOND, PillarFell::new);
    PairAbility.register(registrar, "pickaxe", "axes", AbilitySlot.THIRD, HaftedPick::new);
    PairAbility.register(registrar, "pickaxe", "discovery", AbilitySlot.FIRST, DeepSurvey::new);
    PairAbility.register(registrar, "pickaxe", "discovery", AbilitySlot.SECOND, MineralNotes::new);
    PairAbility.register(registrar, "pickaxe", "discovery", AbilitySlot.THIRD, CaveMap::new);
    PairAbility.register(registrar, "pickaxe", "golemancy", AbilitySlot.FIRST, EmberSmelter::new);
    PairAbility.register(registrar, "pickaxe", "golemancy", AbilitySlot.SECOND, ChiselFeed::new);
    PairAbility.register(registrar, "pickaxe", "golemancy", AbilitySlot.THIRD, SparePick::new);
    PairAbility.register(registrar, "pickaxe", "herbalism", AbilitySlot.FIRST, GeodePicking::new);
    PairAbility.register(registrar, "pickaxe", "herbalism", AbilitySlot.SECOND, LushSense::new);
    PairAbility.register(registrar, "pickaxe", "herbalism", AbilitySlot.THIRD, FungusVein::new);
    PairAbility.register(registrar, "pickaxe", "nether", AbilitySlot.FIRST, HighwayBore::new);
    PairAbility.register(registrar, "pickaxe", "nether", AbilitySlot.SECOND, HellblastCharge::new);
    PairAbility.register(registrar, "pickaxe", "nether", AbilitySlot.THIRD, HellforgePick::new);
    PairAbility.register(registrar, "pickaxe", "stealth", AbilitySlot.FIRST, MuffledPick::new);
    PairAbility.register(registrar, "pickaxe", "stealth", AbilitySlot.SECOND, CaveAmbush::new);
    PairAbility.register(registrar, "pickaxe", "stealth", AbilitySlot.THIRD, RockSkinGhost::new);
    PairAbility.register(registrar, "pickaxe", "swords", AbilitySlot.FIRST, WhetstoneVein::new);
    PairAbility.register(registrar, "pickaxe", "swords", AbilitySlot.SECOND, SharedPact::new);
    PairAbility.register(registrar, "pickaxe", "swords", AbilitySlot.THIRD, TrophyNotch::new);
    PairAbility.register(registrar, "pickaxe", "blocking", AbilitySlot.FIRST, MinersBulwark::new);
    PairAbility.register(registrar, "pickaxe", "blocking", AbilitySlot.SECOND, QuarriedWall::new);
    PairAbility.register(registrar, "pickaxe", "blocking", AbilitySlot.THIRD, OrePlate::new);
    PairAbility.register(registrar, "pickaxe", "crafting", AbilitySlot.FIRST, VeinToBlock::new);
    PairAbility.register(registrar, "pickaxe", "crafting", AbilitySlot.SECOND, MakerMending::new);
    PairAbility.register(registrar, "pickaxe", "crafting", AbilitySlot.THIRD, FieldMend::new);
    PairAbility.register(registrar, "pickaxe", "taming", AbilitySlot.FIRST, OreHound::new);
    PairAbility.register(registrar, "pickaxe", "taming", AbilitySlot.SECOND, PackAnimal::new);
    PairAbility.register(registrar, "pickaxe", "taming", AbilitySlot.THIRD, RhythmMend::new);
  }
}
