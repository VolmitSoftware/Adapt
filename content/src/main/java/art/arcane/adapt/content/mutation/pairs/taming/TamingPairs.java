package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PackOfIron;

/** The abilities of the mutations Taming leads. */
public final class TamingPairs {
  private TamingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "taming", "golemancy", AbilitySlot.FIRST, PackOfIron::new);
    PairAbility.register(registrar, "taming", "enchanting", AbilitySlot.FIRST, PetSiphon::new);
    PairAbility.register(registrar, "taming", "ranged", AbilitySlot.THIRD, PackVolley::new);
    PairAbility.register(registrar, "taming", "agility", AbilitySlot.THIRD, PackLine::new);
    PairAbility.register(registrar, "taming", "axes", AbilitySlot.SECOND, BloodiedAxe::new);
    PairAbility.register(registrar, "taming", "nether", AbilitySlot.THIRD, PackHarvest::new);
    PairAbility.register(registrar, "taming", "tragoul", AbilitySlot.FIRST, PackCarrion::new);
    PairAbility.register(registrar, "taming", "crafting", AbilitySlot.SECOND, HuntingSpoils::new);
    PairAbility.register(registrar, "taming", "pickaxe", AbilitySlot.THIRD, DenStrength::new);
    PairAbility.register(registrar, "taming", "seaborne", AbilitySlot.THIRD, DrownedGlory::new);
    PairAbility.register(registrar, "taming", "hunter", AbilitySlot.FIRST, HoundsQuarry::new);
    PairAbility.register(registrar, "taming", "ranged", AbilitySlot.FIRST, LlamaArtillery::new);
    PairAbility.register(registrar, "taming", "swords", AbilitySlot.FIRST, BladePack::new);
    PairAbility.register(registrar, "taming", "axes", AbilitySlot.FIRST, Outrider::new);
    PairAbility.register(registrar, "taming", "tragoul", AbilitySlot.THIRD, FrailtyBite::new);
    PairAbility.register(registrar, "taming", "unarmed", AbilitySlot.FIRST, BrawlingPack::new);
    PairAbility.register(registrar, "taming", "stealth", AbilitySlot.FIRST, FlankingPack::new);
    PairAbility.register(registrar, "taming", "chronos", AbilitySlot.SECOND, FrozenQuarry::new);
    PairAbility.register(registrar, "taming", "brewing", AbilitySlot.FIRST, DosedBite::new);
    PairAbility.register(registrar, "taming", "swords", AbilitySlot.THIRD, WhettedFangs::new);
    PairAbility.register(registrar, "taming", "herbalism", AbilitySlot.THIRD, FedForWar::new);
    PairAbility.register(registrar, "taming", "pickaxe", AbilitySlot.FIRST, StonebackedPets::new);
    PairAbility.register(registrar, "taming", "pickaxe", AbilitySlot.SECOND, CaveWarning::new);
    PairAbility.register(registrar, "taming", "brewing", AbilitySlot.THIRD, CarrierFangs::new);
    PairAbility.register(registrar, "taming", "enchanting", AbilitySlot.THIRD, WardedGuardian::new);
    PairAbility.register(registrar, "taming", "kinetics", AbilitySlot.THIRD, LungingGuard::new);
    PairAbility.register(registrar, "taming", "agility", AbilitySlot.FIRST, QuickstepPack::new);
    PairAbility.register(registrar, "taming", "excavation", AbilitySlot.THIRD, DirtShield::new);
    PairAbility.register(registrar, "taming", "stealth", AbilitySlot.THIRD, CoveringSmoke::new);
    PairAbility.register(registrar, "taming", "blocking", AbilitySlot.FIRST, LivingShields::new);
    PairAbility.register(registrar, "taming", "crafting", AbilitySlot.THIRD, ArmoredInterception::new);
    PairAbility.register(registrar, "taming", "blocking", AbilitySlot.SECOND, Phalanx::new);
    PairAbility.register(registrar, "taming", "architect", AbilitySlot.FIRST, HoofedRoad::new);
    PairAbility.register(registrar, "taming", "kinetics", AbilitySlot.FIRST, BouncingPack::new);
    PairAbility.register(registrar, "taming", "chronos", AbilitySlot.THIRD, LingeringAura::new);
    PairAbility.register(registrar, "taming", "rift", AbilitySlot.THIRD, GateHome::new);
    PairAbility.register(registrar, "taming", "hunter", AbilitySlot.THIRD, WoundedPack::new);
    PairAbility.register(registrar, "taming", "golemancy", AbilitySlot.THIRD, IronWard::new);
    PairAbility.register(registrar, "taming", "tragoul", AbilitySlot.SECOND, BoneCollar::new);
    PairAbility.register(registrar, "taming", "unarmed", AbilitySlot.THIRD, AvengedPet::new);
    PairAbility.register(registrar, "taming", "blocking", AbilitySlot.THIRD, AnsweringPack::new);
    PairAbility.register(registrar, "taming", "brewing", AbilitySlot.SECOND, SecondPour::new);
    PairAbility.register(registrar, "taming", "chronos", AbilitySlot.FIRST, PackDebt::new);
    PairAbility.register(registrar, "taming", "axes", AbilitySlot.THIRD, HurledHound::new);
    PairAbility.register(registrar, "taming", "kinetics", AbilitySlot.SECOND, CatapultRecall::new);
    PairAbility.register(registrar, "taming", "rift", AbilitySlot.FIRST, BlinkingPets::new);
    PairAbility.register(registrar, "taming", "unarmed", AbilitySlot.SECOND, SharedStillness::new);
    PairAbility.register(registrar, "taming", "architect", AbilitySlot.THIRD, PackPen::new);
    PairAbility.register(registrar, "taming", "enchanting", AbilitySlot.SECOND, OrbFetch::new);
    PairAbility.register(registrar, "taming", "ranged", AbilitySlot.SECOND, ArrowHounds::new);
    PairAbility.register(registrar, "taming", "rift", AbilitySlot.SECOND, VoidFetch::new);
    PairAbility.register(registrar, "taming", "excavation", AbilitySlot.FIRST, TruffleHound::new);
    PairAbility.register(registrar, "taming", "hunter", AbilitySlot.SECOND, LongFetch::new);
    PairAbility.register(registrar, "taming", "discovery", AbilitySlot.SECOND, RelicHound::new);
    PairAbility.register(registrar, "taming", "nether", AbilitySlot.SECOND, LavaFetch::new);
    PairAbility.register(registrar, "taming", "stealth", AbilitySlot.SECOND, CutpurseHound::new);
    PairAbility.register(registrar, "taming", "crafting", AbilitySlot.FIRST, SaddlebagPets::new);
    PairAbility.register(registrar, "taming", "excavation", AbilitySlot.SECOND, PackMule::new);
    PairAbility.register(registrar, "taming", "architect", AbilitySlot.SECOND, HomeGuard::new);
    PairAbility.register(registrar, "taming", "discovery", AbilitySlot.FIRST, PedigreeBreeding::new);
    PairAbility.register(registrar, "taming", "agility", AbilitySlot.SECOND, AnkleBiters::new);
    PairAbility.register(registrar, "taming", "discovery", AbilitySlot.THIRD, ScoutMount::new);
    PairAbility.register(registrar, "taming", "golemancy", AbilitySlot.SECOND, IronSteed::new);
    PairAbility.register(registrar, "taming", "herbalism", AbilitySlot.FIRST, FullBellies::new);
    PairAbility.register(registrar, "taming", "herbalism", AbilitySlot.SECOND, GrazingHerd::new);
    PairAbility.register(registrar, "taming", "nether", AbilitySlot.FIRST, HoglinTamer::new);
    PairAbility.register(registrar, "taming", "seaborne", AbilitySlot.FIRST, SeaLegs::new);
    PairAbility.register(registrar, "taming", "seaborne", AbilitySlot.SECOND, TideEmpathy::new);
    PairAbility.register(registrar, "taming", "swords", AbilitySlot.SECOND, FlowingPack::new);
  }
}
