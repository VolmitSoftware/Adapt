package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PrefabCrate;

/** The abilities of the mutations Crafting leads. */
public final class CraftingPairs {
  private CraftingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "crafting", "architect", AbilitySlot.FIRST, PrefabCrate::new);
    PairAbility.register(registrar, "crafting", "axes", AbilitySlot.FIRST, HewnSalvage::new);
    PairAbility.register(registrar, "crafting", "axes", AbilitySlot.THIRD, ThrownTeardown::new);
    PairAbility.register(registrar, "crafting", "chronos", AbilitySlot.FIRST, UndoTheCraft::new);
    PairAbility.register(registrar, "crafting", "chronos", AbilitySlot.THIRD, FamiliarPattern::new);
    PairAbility.register(registrar, "crafting", "enchanting", AbilitySlot.SECOND, UnpickedRunes::new);
    PairAbility.register(registrar, "crafting", "discovery", AbilitySlot.THIRD, DissectedGear::new);
    PairAbility.register(registrar, "crafting", "tragoul", AbilitySlot.THIRD, CharnelCompactor::new);
    PairAbility.register(registrar, "crafting", "excavation", AbilitySlot.FIRST, SiftersGrid::new);
    PairAbility.register(registrar, "crafting", "excavation", AbilitySlot.SECOND, ClayThrift::new);
    PairAbility.register(registrar, "crafting", "pickaxe", AbilitySlot.FIRST, GridSmelter::new);
    PairAbility.register(registrar, "crafting", "architect", AbilitySlot.SECOND, TemplateCopy::new);
    PairAbility.register(registrar, "crafting", "ranged", AbilitySlot.FIRST, MasterworkFletching::new);
    PairAbility.register(registrar, "crafting", "ranged", AbilitySlot.SECOND, TippingBatch::new);
    PairAbility.register(registrar, "crafting", "ranged", AbilitySlot.THIRD, MasterworkBowstring::new);
    PairAbility.register(registrar, "crafting", "blocking", AbilitySlot.FIRST, TunedShield::new);
    PairAbility.register(registrar, "crafting", "blocking", AbilitySlot.SECOND, PatchKit::new);
    PairAbility.register(registrar, "crafting", "seaborne", AbilitySlot.FIRST, TridentPattern::new);
    PairAbility.register(registrar, "crafting", "seaborne", AbilitySlot.THIRD, NetMaker::new);
    PairAbility.register(registrar, "crafting", "taming", AbilitySlot.FIRST, FittedTack::new);
    PairAbility.register(registrar, "crafting", "hunter", AbilitySlot.SECOND, SnareKit::new);
    PairAbility.register(registrar, "crafting", "architect", AbilitySlot.THIRD, FineChalk::new);
    PairAbility.register(registrar, "crafting", "tragoul", AbilitySlot.SECOND, OssuaryRepair::new);
    PairAbility.register(registrar, "crafting", "axes", AbilitySlot.SECOND, TimberMasterwork::new);
    PairAbility.register(registrar, "crafting", "swords", AbilitySlot.FIRST, BladesmithsBench::new);
    PairAbility.register(registrar, "crafting", "swords", AbilitySlot.THIRD, MendedEdge::new);
    PairAbility.register(registrar, "crafting", "excavation", AbilitySlot.THIRD, MasterworkSpade::new);
    PairAbility.register(registrar, "crafting", "pickaxe", AbilitySlot.SECOND, DeepMasterwork::new);
    PairAbility.register(registrar, "crafting", "herbalism", AbilitySlot.FIRST, GardenersMasterwork::new);
    PairAbility.register(registrar, "crafting", "nether", AbilitySlot.FIRST, HellforgedSmithing::new);
    PairAbility.register(registrar, "crafting", "enchanting", AbilitySlot.FIRST, EtchedReforge::new);
    PairAbility.register(registrar, "crafting", "enchanting", AbilitySlot.THIRD, MasterworkDiscount::new);
    PairAbility.register(registrar, "crafting", "rift", AbilitySlot.THIRD, VoidStitchedArmor::new);
    PairAbility.register(registrar, "crafting", "tragoul", AbilitySlot.FIRST, BloodSetCraft::new);
    PairAbility.register(registrar, "crafting", "herbalism", AbilitySlot.SECOND, HomegrownPortions::new);
    PairAbility.register(registrar, "crafting", "hunter", AbilitySlot.THIRD, HuntersRations::new);
    PairAbility.register(registrar, "crafting", "seaborne", AbilitySlot.SECOND, AirRations::new);
    PairAbility.register(registrar, "crafting", "brewing", AbilitySlot.FIRST, BrewedRations::new);
    PairAbility.register(registrar, "crafting", "brewing", AbilitySlot.SECOND, PotionSplice::new);
    PairAbility.register(registrar, "crafting", "brewing", AbilitySlot.THIRD, SteepedLining::new);
    PairAbility.register(registrar, "crafting", "taming", AbilitySlot.SECOND, CraftedTreats::new);
    PairAbility.register(registrar, "crafting", "kinetics", AbilitySlot.SECOND, GustBatch::new);
    PairAbility.register(registrar, "crafting", "nether", AbilitySlot.SECOND, CraftedSkullsBurn::new);
    PairAbility.register(registrar, "crafting", "hunter", AbilitySlot.FIRST, TrophyForging::new);
    PairAbility.register(registrar, "crafting", "chronos", AbilitySlot.SECOND, ClockworkEdge::new);
    PairAbility.register(registrar, "crafting", "rift", AbilitySlot.FIRST, EnderWorkbench::new);
    PairAbility.register(registrar, "crafting", "golemancy", AbilitySlot.SECOND, WorkshopGolems::new);
    PairAbility.register(registrar, "crafting", "golemancy", AbilitySlot.FIRST, BenchRunes::new);
    PairAbility.register(registrar, "crafting", "golemancy", AbilitySlot.THIRD, WalkingWorkshop::new);
    PairAbility.register(registrar, "crafting", "rift", AbilitySlot.SECOND, RiftArtisan::new);
    PairAbility.register(registrar, "crafting", "blocking", AbilitySlot.THIRD, BenchCover::new);
    PairAbility.register(registrar, "crafting", "kinetics", AbilitySlot.FIRST, RollingWorkshop::new);
    PairAbility.register(registrar, "crafting", "agility", AbilitySlot.THIRD, RunningBench::new);
    PairAbility.register(registrar, "crafting", "nether", AbilitySlot.THIRD, FieldSmelter::new);
    PairAbility.register(registrar, "crafting", "swords", AbilitySlot.SECOND, PocketWhetstone::new);
    PairAbility.register(registrar, "crafting", "herbalism", AbilitySlot.THIRD, SeedSatchel::new);
    PairAbility.register(registrar, "crafting", "kinetics", AbilitySlot.THIRD, BallastPacks::new);
    PairAbility.register(registrar, "crafting", "unarmed", AbilitySlot.FIRST, HandWraps::new);
    PairAbility.register(registrar, "crafting", "unarmed", AbilitySlot.SECOND, StitchedCombo::new);
    PairAbility.register(registrar, "crafting", "unarmed", AbilitySlot.THIRD, QuickRewrap::new);
    PairAbility.register(registrar, "crafting", "pickaxe", AbilitySlot.THIRD, ChiselKit::new);
    PairAbility.register(registrar, "crafting", "taming", AbilitySlot.THIRD, PetCollar::new);
    PairAbility.register(registrar, "crafting", "stealth", AbilitySlot.FIRST, FeltLining::new);
    PairAbility.register(registrar, "crafting", "stealth", AbilitySlot.SECOND, SoftSoles::new);
    PairAbility.register(registrar, "crafting", "stealth", AbilitySlot.THIRD, SkullMask::new);
    PairAbility.register(registrar, "crafting", "agility", AbilitySlot.FIRST, WornInBoots::new);
    PairAbility.register(registrar, "crafting", "agility", AbilitySlot.SECOND, HurdleRails::new);
    PairAbility.register(registrar, "crafting", "discovery", AbilitySlot.FIRST, ChartedCompass::new);
    PairAbility.register(registrar, "crafting", "discovery", AbilitySlot.SECOND, SherdMold::new);
  }
}
