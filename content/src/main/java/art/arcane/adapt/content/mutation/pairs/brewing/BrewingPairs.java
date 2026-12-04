package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.item.BrewMarks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.SoulfireDistillery;

/** The abilities of the mutations Brewing leads. */
public final class BrewingPairs {
  private BrewingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    BrewMarks.register(Brews.BREWER);
    BrewMarks.register(FleetfootDraught.FOOTWORK);
    registrar.listener(new BrewStamp());
    registrar.listener(new PairStateCleanup(Brews::forget, Brews::clear));
    PairAbility.register(registrar, "brewing", "architect", AbilitySlot.FIRST, SeepingSplash::new);
    PairAbility.register(registrar, "brewing", "architect", AbilitySlot.SECOND, SteadyDraught::new);
    PairAbility.register(registrar, "brewing", "architect", AbilitySlot.THIRD, HastedWand::new);
    PairAbility.register(registrar, "brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials::new);
    PairAbility.register(registrar, "brewing", "enchanting", AbilitySlot.SECOND, DistilledLevels::new);
    PairAbility.register(registrar, "brewing", "enchanting", AbilitySlot.THIRD, CleansingSplash::new);
    PairAbility.register(registrar, "brewing", "stealth", AbilitySlot.FIRST, VeilCloud::new);
    PairAbility.register(registrar, "brewing", "stealth", AbilitySlot.SECOND, VanishingDraught::new);
    PairAbility.register(registrar, "brewing", "stealth", AbilitySlot.THIRD, ShadedBrew::new);
    PairAbility.register(registrar, "brewing", "kinetics", AbilitySlot.FIRST, ConcussionFlask::new);
    PairAbility.register(registrar, "brewing", "kinetics", AbilitySlot.SECOND, SpringingMist::new);
    PairAbility.register(registrar, "brewing", "kinetics", AbilitySlot.THIRD, WeightedDraught::new);
    PairAbility.register(registrar, "brewing", "discovery", AbilitySlot.FIRST, SeersDraught::new);
    PairAbility.register(registrar, "brewing", "discovery", AbilitySlot.SECOND, RevealingSplash::new);
    PairAbility.register(registrar, "brewing", "discovery", AbilitySlot.THIRD, ClimateStill::new);
    PairAbility.register(registrar, "brewing", "axes", AbilitySlot.FIRST, SplittingDraught::new);
    PairAbility.register(registrar, "brewing", "axes", AbilitySlot.SECOND, WoodfireStand::new);
    PairAbility.register(registrar, "brewing", "axes", AbilitySlot.THIRD, CorrodingMist::new);
    PairAbility.register(registrar, "brewing", "seaborne", AbilitySlot.FIRST, ColdSteep::new);
    PairAbility.register(registrar, "brewing", "seaborne", AbilitySlot.SECOND, KelpTincture::new);
    PairAbility.register(registrar, "brewing", "seaborne", AbilitySlot.THIRD, InkBottle::new);
    PairAbility.register(registrar, "brewing", "hunter", AbilitySlot.FIRST, ScentBrew::new);
    PairAbility.register(registrar, "brewing", "hunter", AbilitySlot.SECOND, SnareBait::new);
    PairAbility.register(registrar, "brewing", "hunter", AbilitySlot.THIRD, BrewedInstinct::new);
    PairAbility.register(registrar, "brewing", "crafting", AbilitySlot.FIRST, BatchBrewing::new);
    PairAbility.register(registrar, "brewing", "crafting", AbilitySlot.SECOND, ThriftySteep::new);
    PairAbility.register(registrar, "brewing", "crafting", AbilitySlot.THIRD, PocketStand::new);
    PairAbility.register(registrar, "brewing", "agility", AbilitySlot.FIRST, FleetfootDraught::new);
    PairAbility.register(registrar, "brewing", "agility", AbilitySlot.SECOND, UpdraftCloud::new);
    PairAbility.register(registrar, "brewing", "agility", AbilitySlot.THIRD, HobblingSplash::new);
    PairAbility.register(registrar, "brewing", "unarmed", AbilitySlot.FIRST, KnuckleTonic::new);
    PairAbility.register(registrar, "brewing", "unarmed", AbilitySlot.SECOND, BrawlersDraught::new);
    PairAbility.register(registrar, "brewing", "unarmed", AbilitySlot.THIRD, BareTonic::new);
    PairAbility.register(registrar, "brewing", "rift", AbilitySlot.FIRST, BottledBlink::new);
    PairAbility.register(registrar, "brewing", "rift", AbilitySlot.SECOND, BrewedDelivery::new);
    PairAbility.register(registrar, "brewing", "rift", AbilitySlot.THIRD, SteadyRift::new);
    PairAbility.register(registrar, "brewing", "herbalism", AbilitySlot.FIRST, WildIngredients::new);
    PairAbility.register(registrar, "brewing", "herbalism", AbilitySlot.SECOND, TonicRain::new);
    PairAbility.register(registrar, "brewing", "herbalism", AbilitySlot.THIRD, CompostFuel::new);
    PairAbility.register(registrar, "brewing", "chronos", AbilitySlot.FIRST, CellarAging::new);
    PairAbility.register(registrar, "brewing", "chronos", AbilitySlot.SECOND, EchoSplash::new);
    PairAbility.register(registrar, "brewing", "chronos", AbilitySlot.THIRD, LastDraught::new);
    PairAbility.register(registrar, "brewing", "tragoul", AbilitySlot.FIRST, SanguineDistill::new);
    PairAbility.register(registrar, "brewing", "tragoul", AbilitySlot.SECOND, LifeTincture::new);
    PairAbility.register(registrar, "brewing", "tragoul", AbilitySlot.THIRD, PactVintage::new);
    PairAbility.register(registrar, "brewing", "ranged", AbilitySlot.FIRST, StandFletching::new);
    PairAbility.register(registrar, "brewing", "ranged", AbilitySlot.SECOND, EagleDraught::new);
    PairAbility.register(registrar, "brewing", "ranged", AbilitySlot.THIRD, TippedRecovery::new);
    PairAbility.register(registrar, "brewing", "blocking", AbilitySlot.FIRST, CoatedRim::new);
    PairAbility.register(registrar, "brewing", "blocking", AbilitySlot.SECOND, PlantedCloud::new);
    PairAbility.register(registrar, "brewing", "blocking", AbilitySlot.THIRD, EmergencyDraught::new);
    PairAbility.register(registrar, "brewing", "excavation", AbilitySlot.FIRST, SoakedGround::new);
    PairAbility.register(registrar, "brewing", "excavation", AbilitySlot.SECOND, MudCellar::new);
    PairAbility.register(registrar, "brewing", "excavation", AbilitySlot.THIRD, DiggersDraught::new);
    PairAbility.register(registrar, "brewing", "pickaxe", AbilitySlot.FIRST, ProspectorsDraught::new);
    PairAbility.register(registrar, "brewing", "pickaxe", AbilitySlot.SECOND, AcidFlask::new);
    PairAbility.register(registrar, "brewing", "pickaxe", AbilitySlot.THIRD, MineralBrew::new);
    PairAbility.register(registrar, "brewing", "golemancy", AbilitySlot.FIRST, TonicGolem::new);
    PairAbility.register(registrar, "brewing", "golemancy", AbilitySlot.SECOND, GolemSalve::new);
    PairAbility.register(registrar, "brewing", "golemancy", AbilitySlot.THIRD, PatinaBrew::new);
    PairAbility.register(registrar, "brewing", "taming", AbilitySlot.FIRST, PetTonic::new);
    PairAbility.register(registrar, "brewing", "taming", AbilitySlot.SECOND, SharedBottle::new);
    PairAbility.register(registrar, "brewing", "taming", AbilitySlot.THIRD, SavingDraught::new);
    PairAbility.register(registrar, "brewing", "nether", AbilitySlot.FIRST, SoulfireDistillery::new);
    PairAbility.register(registrar, "brewing", "nether", AbilitySlot.SECOND, FungalBase::new);
    PairAbility.register(registrar, "brewing", "nether", AbilitySlot.THIRD, QuenchingDraught::new);
    PairAbility.register(registrar, "brewing", "swords", AbilitySlot.FIRST, CuttingSplash::new);
    PairAbility.register(registrar, "brewing", "swords", AbilitySlot.SECOND, WhetstoneOil::new);
    PairAbility.register(registrar, "brewing", "swords", AbilitySlot.THIRD, KillDraught::new);
  }
}
