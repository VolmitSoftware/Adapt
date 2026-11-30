package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.TunnelBuilder;

/** The abilities of the mutations Pickaxes leads. */
public final class PickaxePairs {
  private PickaxePairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "pickaxe", "architect", AbilitySlot.FIRST, TunnelBuilder::new);
    PairAbility.register(registrar, "pickaxe", "architect", AbilitySlot.SECOND, ChalkedBore::new);
    PairAbility.register(registrar, "pickaxe", "architect", AbilitySlot.THIRD, BackfillVein::new);
    PairAbility.register(registrar, "pickaxe", "brewing", AbilitySlot.FIRST, BottledVein::new);
    PairAbility.register(registrar, "pickaxe", "brewing", AbilitySlot.SECOND, TemperedDraught::new);
    PairAbility.register(registrar, "pickaxe", "brewing", AbilitySlot.THIRD, BlazingSmelt::new);
    PairAbility.register(registrar, "pickaxe", "chronos", AbilitySlot.FIRST, RewoundPick::new);
    PairAbility.register(registrar, "pickaxe", "chronos", AbilitySlot.SECOND, StoneDebt::new);
    PairAbility.register(registrar, "pickaxe", "chronos", AbilitySlot.THIRD, LastingSurvey::new);
    PairAbility.register(registrar, "pickaxe", "enchanting", AbilitySlot.FIRST, BookBoundPick::new);
    PairAbility.register(registrar, "pickaxe", "enchanting", AbilitySlot.SECOND, MendingPact::new);
    PairAbility.register(registrar, "pickaxe", "enchanting", AbilitySlot.THIRD, VeinExperience::new);
    PairAbility.register(registrar, "pickaxe", "kinetics", AbilitySlot.FIRST, DropShaft::new);
    PairAbility.register(registrar, "pickaxe", "kinetics", AbilitySlot.SECOND, QuarryQuake::new);
    PairAbility.register(registrar, "pickaxe", "kinetics", AbilitySlot.THIRD, VeinBurst::new);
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
    PairAbility.register(registrar, "pickaxe", "unarmed", AbilitySlot.SECOND, LastSwingHands::new);
    PairAbility.register(registrar, "pickaxe", "unarmed", AbilitySlot.THIRD, RockslideCharge::new);
    PairAbility.register(registrar, "pickaxe", "agility", AbilitySlot.FIRST, ChimneyClimb::new);
    PairAbility.register(registrar, "pickaxe", "agility", AbilitySlot.SECOND, OreRush::new);
    PairAbility.register(registrar, "pickaxe", "agility", AbilitySlot.THIRD, SeamLeap::new);
    PairAbility.register(registrar, "pickaxe", "excavation", AbilitySlot.FIRST, PickAndSieve::new);
    PairAbility.register(registrar, "pickaxe", "excavation", AbilitySlot.SECOND, ClayVein::new);
    PairAbility.register(registrar, "pickaxe", "excavation", AbilitySlot.THIRD, SharedRhythm::new);
    PairAbility.register(registrar, "pickaxe", "hunter", AbilitySlot.FIRST, StoneListener::new);
    PairAbility.register(registrar, "pickaxe", "hunter", AbilitySlot.SECOND, SpawnerTrophy::new);
    PairAbility.register(registrar, "pickaxe", "hunter", AbilitySlot.THIRD, PitTrap::new);
    PairAbility.register(registrar, "pickaxe", "seaborne", AbilitySlot.FIRST, DryBore::new);
    PairAbility.register(registrar, "pickaxe", "seaborne", AbilitySlot.SECOND, SalvageScan::new);
    PairAbility.register(registrar, "pickaxe", "seaborne", AbilitySlot.THIRD, QuenchStrike::new);
    PairAbility.register(registrar, "pickaxe", "axes", AbilitySlot.FIRST, BarkChisel::new);
    PairAbility.register(registrar, "pickaxe", "axes", AbilitySlot.SECOND, MineshaftBore::new);
    PairAbility.register(registrar, "pickaxe", "axes", AbilitySlot.THIRD, HaftedPick::new);
    PairAbility.register(registrar, "pickaxe", "discovery", AbilitySlot.FIRST, SeamSurvey::new);
    PairAbility.register(registrar, "pickaxe", "discovery", AbilitySlot.SECOND, PolishedRelic::new);
    PairAbility.register(registrar, "pickaxe", "discovery", AbilitySlot.THIRD, AssayChisel::new);
    PairAbility.register(registrar, "pickaxe", "golemancy", AbilitySlot.FIRST, EmberSmelter::new);
    PairAbility.register(registrar, "pickaxe", "golemancy", AbilitySlot.SECOND, ChiselFeed::new);
    PairAbility.register(registrar, "pickaxe", "golemancy", AbilitySlot.THIRD, SparePick::new);
    PairAbility.register(registrar, "pickaxe", "herbalism", AbilitySlot.FIRST, GeodePicking::new);
    PairAbility.register(registrar, "pickaxe", "herbalism", AbilitySlot.SECOND, LushSense::new);
    PairAbility.register(registrar, "pickaxe", "herbalism", AbilitySlot.THIRD, FungusVein::new);
    PairAbility.register(registrar, "pickaxe", "nether", AbilitySlot.FIRST, MoltenBore::new);
    PairAbility.register(registrar, "pickaxe", "nether", AbilitySlot.SECOND, PiglinPass::new);
    PairAbility.register(registrar, "pickaxe", "nether", AbilitySlot.THIRD, LavaSeal::new);
    PairAbility.register(registrar, "pickaxe", "stealth", AbilitySlot.FIRST, MuffledPick::new);
    PairAbility.register(registrar, "pickaxe", "stealth", AbilitySlot.SECOND, CaveAmbush::new);
    PairAbility.register(registrar, "pickaxe", "stealth", AbilitySlot.THIRD, RockSkinGhost::new);
    PairAbility.register(registrar, "pickaxe", "swords", AbilitySlot.FIRST, WhetstoneVein::new);
    PairAbility.register(registrar, "pickaxe", "swords", AbilitySlot.SECOND, SharedPact::new);
    PairAbility.register(registrar, "pickaxe", "swords", AbilitySlot.THIRD, TrophyNotch::new);
    PairAbility.register(registrar, "pickaxe", "blocking", AbilitySlot.FIRST, MinersBulwark::new);
    PairAbility.register(registrar, "pickaxe", "blocking", AbilitySlot.SECOND, ShieldProp::new);
    PairAbility.register(registrar, "pickaxe", "blocking", AbilitySlot.THIRD, StoneSteady::new);
    PairAbility.register(registrar, "pickaxe", "crafting", AbilitySlot.FIRST, VeinToBlock::new);
    PairAbility.register(registrar, "pickaxe", "crafting", AbilitySlot.SECOND, MakerMending::new);
    PairAbility.register(registrar, "pickaxe", "crafting", AbilitySlot.THIRD, FieldMend::new);
    PairAbility.register(registrar, "pickaxe", "taming", AbilitySlot.FIRST, OreHound::new);
    PairAbility.register(registrar, "pickaxe", "taming", AbilitySlot.SECOND, PackLlama::new);
    PairAbility.register(registrar, "pickaxe", "taming", AbilitySlot.THIRD, RhythmMend::new);
  }
}
