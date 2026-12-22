package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.signature.RiftHarvest;
import art.arcane.adapt.content.mutation.signature.ShepherdsField;

/** The abilities of the mutations Herbalism leads. */
public final class HerbalismPairs {
  private HerbalismPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "herbalism", "taming", AbilitySlot.FIRST, ShepherdsField::new);
    PairAbility.register(registrar, "herbalism", "rift", AbilitySlot.FIRST, RiftHarvest::new);
    PairAbility.register(registrar, "herbalism", "agility", AbilitySlot.FIRST, TrailMix::new);
    PairAbility.register(registrar, "herbalism", "agility", AbilitySlot.SECOND, Thistledown::new);
    PairAbility.register(registrar, "herbalism", "agility", AbilitySlot.THIRD, CanopySpring::new);
    PairAbility.register(registrar, "herbalism", "architect", AbilitySlot.FIRST, GraftedTemplate::new);
    PairAbility.register(registrar, "herbalism", "architect", AbilitySlot.SECOND, Overgrowth::new);
    PairAbility.register(registrar, "herbalism", "architect", AbilitySlot.THIRD, LivingMortar::new);
    PairAbility.register(registrar, "herbalism", "axes", AbilitySlot.FIRST, CleaversSupper::new);
    PairAbility.register(registrar, "herbalism", "axes", AbilitySlot.SECOND, LumberMoon::new);
    PairAbility.register(registrar, "herbalism", "axes", AbilitySlot.THIRD, HoneyedEdge::new);
    PairAbility.register(registrar, "herbalism", "blocking", AbilitySlot.FIRST, Hedgerow::new);
    PairAbility.register(registrar, "herbalism", "blocking", AbilitySlot.SECOND, GutGuard::new);
    PairAbility.register(registrar, "herbalism", "blocking", AbilitySlot.THIRD, SporeBoss::new);
    PairAbility.register(registrar, "herbalism", "brewing", AbilitySlot.FIRST, SteepedMeal::new);
    PairAbility.register(registrar, "herbalism", "brewing", AbilitySlot.SECOND, FermentedGut::new);
    PairAbility.register(registrar, "herbalism", "brewing", AbilitySlot.THIRD, PhysicGarden::new);
    PairAbility.register(registrar, "herbalism", "chronos", AbilitySlot.FIRST, SapClock::new);
    PairAbility.register(registrar, "herbalism", "chronos", AbilitySlot.SECOND, AutumnFuse::new);
    PairAbility.register(registrar, "herbalism", "chronos", AbilitySlot.THIRD, DeferredWounds::new);
    PairAbility.register(registrar, "herbalism", "crafting", AbilitySlot.FIRST, Fieldfletch::new);
    PairAbility.register(registrar, "herbalism", "crafting", AbilitySlot.SECOND, HerbalTemper::new);
    PairAbility.register(registrar, "herbalism", "crafting", AbilitySlot.THIRD, GreenPoultice::new);
    PairAbility.register(registrar, "herbalism", "discovery", AbilitySlot.FIRST, Terroir::new);
    PairAbility.register(registrar, "herbalism", "discovery", AbilitySlot.SECOND, WhisperingGrass::new);
    PairAbility.register(registrar, "herbalism", "discovery", AbilitySlot.THIRD, TastingNotes::new);
    PairAbility.register(registrar, "herbalism", "enchanting", AbilitySlot.FIRST, HarvestLore::new);
    PairAbility.register(registrar, "herbalism", "enchanting", AbilitySlot.SECOND, Spellseed::new);
    PairAbility.register(registrar, "herbalism", "enchanting", AbilitySlot.THIRD, BrambleMail::new);
    PairAbility.register(registrar, "herbalism", "excavation", AbilitySlot.FIRST, EarthenGut::new);
    PairAbility.register(registrar, "herbalism", "excavation", AbilitySlot.SECOND, SodMortar::new);
    PairAbility.register(registrar, "herbalism", "excavation", AbilitySlot.THIRD, Rootway::new);
    PairAbility.register(registrar, "herbalism", "golemancy", AbilitySlot.FIRST, IronGranary::new);
    PairAbility.register(registrar, "herbalism", "golemancy", AbilitySlot.SECOND, GranaryFed::new);
    PairAbility.register(registrar, "herbalism", "golemancy", AbilitySlot.THIRD, StrawFrame::new);
    PairAbility.register(registrar, "herbalism", "hunter", AbilitySlot.FIRST, WildVigor::new);
    PairAbility.register(registrar, "herbalism", "hunter", AbilitySlot.SECOND, LeashIvy::new);
    PairAbility.register(registrar, "herbalism", "hunter", AbilitySlot.THIRD, HollowHunger::new);
    PairAbility.register(registrar, "herbalism", "kinetics", AbilitySlot.FIRST, VineLash::new);
    PairAbility.register(registrar, "herbalism", "kinetics", AbilitySlot.SECOND, Bulrush::new);
    PairAbility.register(registrar, "herbalism", "kinetics", AbilitySlot.THIRD, CoiledGut::new);
    PairAbility.register(registrar, "herbalism", "nether", AbilitySlot.FIRST, WitherGarden::new);
    PairAbility.register(registrar, "herbalism", "nether", AbilitySlot.SECOND, TwistingAscent::new);
    PairAbility.register(registrar, "herbalism", "nether", AbilitySlot.THIRD, KindlingField::new);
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
    registrar.listener(new SummonedBees.Guard());
    registrar.listener(new PairStateCleanup(SummonedBees::forget, SummonedBees::clear));
  }
}
