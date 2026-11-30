package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.RiftHarvest;
import art.arcane.adapt.content.mutation.signature.ShepherdsField;

/** The abilities of the mutations Herbalism leads. */
public final class HerbalismPairs {
  private HerbalismPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "herbalism", "taming", AbilitySlot.FIRST, ShepherdsField::new);
    PairAbility.register(registrar, "herbalism", "rift", AbilitySlot.FIRST, RiftHarvest::new);
    PairAbility.register(registrar, "herbalism", "agility", AbilitySlot.FIRST, SecondBreakfast::new);
    PairAbility.register(registrar, "herbalism", "agility", AbilitySlot.SECOND, HungrySidestep::new);
    PairAbility.register(registrar, "herbalism", "agility", AbilitySlot.THIRD, GrownFootholds::new);
    PairAbility.register(registrar, "herbalism", "architect", AbilitySlot.FIRST, OvergrowthPass::new);
    PairAbility.register(registrar, "herbalism", "architect", AbilitySlot.SECOND, RowSowing::new);
    PairAbility.register(registrar, "herbalism", "architect", AbilitySlot.THIRD, PlanterBoxes::new);
    PairAbility.register(registrar, "herbalism", "axes", AbilitySlot.FIRST, OrchardShake::new);
    PairAbility.register(registrar, "herbalism", "axes", AbilitySlot.SECOND, GroveAura::new);
    PairAbility.register(registrar, "herbalism", "axes", AbilitySlot.THIRD, MelonSweep::new);
    PairAbility.register(registrar, "herbalism", "blocking", AbilitySlot.FIRST, WellFedGuard::new);
    PairAbility.register(registrar, "herbalism", "blocking", AbilitySlot.SECOND, MushroomWall::new);
    PairAbility.register(registrar, "herbalism", "blocking", AbilitySlot.THIRD, RootedShield::new);
    PairAbility.register(registrar, "herbalism", "brewing", AbilitySlot.FIRST, SteepedMeal::new);
    PairAbility.register(registrar, "herbalism", "brewing", AbilitySlot.SECOND, WildPantry::new);
    PairAbility.register(registrar, "herbalism", "brewing", AbilitySlot.THIRD, SporeCloud::new);
    PairAbility.register(registrar, "herbalism", "chronos", AbilitySlot.FIRST, HeadStart::new);
    PairAbility.register(registrar, "herbalism", "chronos", AbilitySlot.SECOND, EchoHarvest::new);
    PairAbility.register(registrar, "herbalism", "chronos", AbilitySlot.THIRD, DandelionDrift::new);
    PairAbility.register(registrar, "herbalism", "crafting", AbilitySlot.FIRST, FieldBaker::new);
    PairAbility.register(registrar, "herbalism", "crafting", AbilitySlot.SECOND, HandBakedMeals::new);
    PairAbility.register(registrar, "herbalism", "crafting", AbilitySlot.THIRD, BalingComposter::new);
    PairAbility.register(registrar, "herbalism", "discovery", AbilitySlot.FIRST, HeirloomCrops::new);
    PairAbility.register(registrar, "herbalism", "discovery", AbilitySlot.SECOND, FieldSurvey::new);
    PairAbility.register(registrar, "herbalism", "discovery", AbilitySlot.THIRD, TastingNotes::new);
    PairAbility.register(registrar, "herbalism", "enchanting", AbilitySlot.FIRST, HarvestLore::new);
    PairAbility.register(registrar, "herbalism", "enchanting", AbilitySlot.SECOND, LoreCompost::new);
    PairAbility.register(registrar, "herbalism", "enchanting", AbilitySlot.THIRD, BluePetals::new);
    PairAbility.register(registrar, "herbalism", "excavation", AbilitySlot.FIRST, RootHunter::new);
    PairAbility.register(registrar, "herbalism", "excavation", AbilitySlot.SECOND, ShovelSowing::new);
    PairAbility.register(registrar, "herbalism", "excavation", AbilitySlot.THIRD, SoftGroundFooting::new);
    PairAbility.register(registrar, "herbalism", "golemancy", AbilitySlot.FIRST, HarvestCrew::new);
    PairAbility.register(registrar, "herbalism", "golemancy", AbilitySlot.SECOND, SharedCompost::new);
    PairAbility.register(registrar, "herbalism", "golemancy", AbilitySlot.THIRD, HomegrownHeads::new);
    PairAbility.register(registrar, "herbalism", "hunter", AbilitySlot.FIRST, ForagersEdge::new);
    PairAbility.register(registrar, "herbalism", "hunter", AbilitySlot.SECOND, ThornHedge::new);
    PairAbility.register(registrar, "herbalism", "hunter", AbilitySlot.THIRD, BloodMeal::new);
    PairAbility.register(registrar, "herbalism", "kinetics", AbilitySlot.FIRST, StompHarvest::new);
    PairAbility.register(registrar, "herbalism", "kinetics", AbilitySlot.SECOND, FedSpring::new);
    PairAbility.register(registrar, "herbalism", "kinetics", AbilitySlot.THIRD, SkatingBloom::new);
    PairAbility.register(registrar, "herbalism", "nether", AbilitySlot.FIRST, Hellgarden::new);
    PairAbility.register(registrar, "herbalism", "nether", AbilitySlot.SECOND, NyliumBloom::new);
    PairAbility.register(registrar, "herbalism", "nether", AbilitySlot.THIRD, RootedInAsh::new);
    PairAbility.register(registrar, "herbalism", "pickaxe", AbilitySlot.FIRST, CaveGarden::new);
    PairAbility.register(registrar, "herbalism", "pickaxe", AbilitySlot.SECOND, MossBloom::new);
    PairAbility.register(registrar, "herbalism", "pickaxe", AbilitySlot.THIRD, MinersLunch::new);
    PairAbility.register(registrar, "herbalism", "ranged", AbilitySlot.FIRST, HiveMark::new);
    PairAbility.register(registrar, "herbalism", "ranged", AbilitySlot.SECOND, SeededArrows::new);
    PairAbility.register(registrar, "herbalism", "ranged", AbilitySlot.THIRD, FedQuiver::new);
    PairAbility.register(registrar, "herbalism", "rift", AbilitySlot.SECOND, VoidCompost::new);
    PairAbility.register(registrar, "herbalism", "rift", AbilitySlot.THIRD, ChorusLuck::new);
    PairAbility.register(registrar, "herbalism", "seaborne", AbilitySlot.FIRST, MonsoonFields::new);
    PairAbility.register(registrar, "herbalism", "seaborne", AbilitySlot.SECOND, FishFertilizer::new);
    PairAbility.register(registrar, "herbalism", "seaborne", AbilitySlot.THIRD, RainShield::new);
    PairAbility.register(registrar, "herbalism", "stealth", AbilitySlot.FIRST, SwarmCover::new);
    PairAbility.register(registrar, "herbalism", "stealth", AbilitySlot.SECOND, QuietHarvest::new);
    PairAbility.register(registrar, "herbalism", "stealth", AbilitySlot.THIRD, NightSnack::new);
    PairAbility.register(registrar, "herbalism", "swords", AbilitySlot.FIRST, SwarmBlade::new);
    PairAbility.register(registrar, "herbalism", "swords", AbilitySlot.SECOND, TanglingPulse::new);
    PairAbility.register(registrar, "herbalism", "swords", AbilitySlot.THIRD, RootedStance::new);
    PairAbility.register(registrar, "herbalism", "taming", AbilitySlot.SECOND, SharedSupper::new);
    PairAbility.register(registrar, "herbalism", "taming", AbilitySlot.THIRD, FlowerLure::new);
    PairAbility.register(registrar, "herbalism", "tragoul", AbilitySlot.FIRST, GraveCompost::new);
    PairAbility.register(registrar, "herbalism", "tragoul", AbilitySlot.SECOND, BloodFertilizer::new);
    PairAbility.register(registrar, "herbalism", "tragoul", AbilitySlot.THIRD, HungryReservoir::new);
    PairAbility.register(registrar, "herbalism", "unarmed", AbilitySlot.FIRST, WellFedFists::new);
    PairAbility.register(registrar, "herbalism", "unarmed", AbilitySlot.SECOND, GroundedBreath::new);
    PairAbility.register(registrar, "herbalism", "unarmed", AbilitySlot.THIRD, PlantedFeet::new);
  }
}
