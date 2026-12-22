package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.item.BrewMarks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.adaptation.brewing.BrewerBoundPotions;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.SoulfireDistillery;

/** The abilities of the mutations Brewing leads. */
public final class BrewingPairs {
  private BrewingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    BrewMarks.register(Brews.BREWER);
    registrar.listener(new BrewStamp());
    registrar.listener(new PairStateCleanup(Brews::forget, Brews::clear));
    registrar.listener(new PairStateCleanup(BlastVault::forget, BlastVault::clear));
    registrar.listener(new PairStateCleanup(HomingDraught::forget, HomingDraught::clear));
    registrar.listener(new PairStateCleanup(AdrenalBrew::forget, AdrenalBrew::clear));
    registrar.listener(new PairStateCleanup(SkyCharges::forget, SkyCharges::clear));
    registrar.listener(new SkyCharges.Watch());
    registrar.listener(new BrewHits.Listener());
    registrar.listener(new BrewThrows.Listener());
    registrar.listener(new PotionRecord.Listener());
    registrar.listener(new EffectOwners.Listener());
    registrar.listener(new BrewerBoundPotions.Listener());
    PairAbility.register(registrar, "brewing", "architect", AbilitySlot.FIRST, MortarFlask::new);
    PairAbility.register(registrar, "brewing", "architect", AbilitySlot.SECOND, GlassworkFlask::new);
    PairAbility.register(registrar, "brewing", "architect", AbilitySlot.THIRD, TonicSpire::new);
    PairAbility.register(registrar, "brewing", "enchanting", AbilitySlot.FIRST, EnchantedVials::new);
    PairAbility.register(registrar, "brewing", "enchanting", AbilitySlot.SECOND, BrimmingRunes::new);
    PairAbility.register(registrar, "brewing", "enchanting", AbilitySlot.THIRD, CharmedFlask::new);
    PairAbility.register(registrar, "brewing", "stealth", AbilitySlot.FIRST, VeilCloud::new);
    PairAbility.register(registrar, "brewing", "stealth", AbilitySlot.SECOND, VanishingDraught::new);
    PairAbility.register(registrar, "brewing", "stealth", AbilitySlot.THIRD, ShadedBrew::new);
    PairAbility.register(registrar, "brewing", "kinetics", AbilitySlot.FIRST, ConcussionFlask::new);
    PairAbility.register(registrar, "brewing", "kinetics", AbilitySlot.SECOND, SpringingMist::new);
    PairAbility.register(registrar, "brewing", "kinetics", AbilitySlot.THIRD, WeightedDraught::new);
    PairAbility.register(registrar, "brewing", "discovery", AbilitySlot.FIRST, SeersDraught::new);
    PairAbility.register(registrar, "brewing", "discovery", AbilitySlot.SECOND, LaidBare::new);
    PairAbility.register(registrar, "brewing", "discovery", AbilitySlot.THIRD, SpecimenJar::new);
    PairAbility.register(registrar, "brewing", "axes", AbilitySlot.FIRST, SplittingDraught::new);
    PairAbility.register(registrar, "brewing", "axes", AbilitySlot.SECOND, GroveTonic::new);
    PairAbility.register(registrar, "brewing", "axes", AbilitySlot.THIRD, RendingMist::new);
    PairAbility.register(registrar, "brewing", "seaborne", AbilitySlot.FIRST, ColdSteep::new);
    PairAbility.register(registrar, "brewing", "seaborne", AbilitySlot.SECOND, KelpTincture::new);
    PairAbility.register(registrar, "brewing", "seaborne", AbilitySlot.THIRD, InkBottle::new);
    PairAbility.register(registrar, "brewing", "hunter", AbilitySlot.FIRST, HomingDraught::new);
    PairAbility.register(registrar, "brewing", "hunter", AbilitySlot.SECOND, LureCloud::new);
    PairAbility.register(registrar, "brewing", "hunter", AbilitySlot.THIRD, AdrenalBrew::new);
    PairAbility.register(registrar, "brewing", "crafting", AbilitySlot.FIRST, InfusedGear::new);
    PairAbility.register(registrar, "brewing", "crafting", AbilitySlot.SECOND, CompactVials::new);
    PairAbility.register(registrar, "brewing", "crafting", AbilitySlot.THIRD, MosaicFlask::new);
    PairAbility.register(registrar, "brewing", "agility", AbilitySlot.FIRST, Quicksilver::new);
    PairAbility.register(registrar, "brewing", "agility", AbilitySlot.SECOND, BlastVault::new);
    PairAbility.register(registrar, "brewing", "agility", AbilitySlot.THIRD, HitAndRun::new);
    PairAbility.register(registrar, "brewing", "unarmed", AbilitySlot.FIRST, KnuckleTonic::new);
    PairAbility.register(registrar, "brewing", "unarmed", AbilitySlot.SECOND, BrawlersDraught::new);
    PairAbility.register(registrar, "brewing", "unarmed", AbilitySlot.THIRD, BareTonic::new);
    PairAbility.register(registrar, "brewing", "rift", AbilitySlot.FIRST, BottledBlink::new);
    PairAbility.register(registrar, "brewing", "rift", AbilitySlot.SECOND, BrewedDelivery::new);
    PairAbility.register(registrar, "brewing", "rift", AbilitySlot.THIRD, SteadyRift::new);
    PairAbility.register(registrar, "brewing", "herbalism", AbilitySlot.FIRST, StranglingIvy::new);
    PairAbility.register(registrar, "brewing", "herbalism", AbilitySlot.SECOND, TonicRain::new);
    PairAbility.register(registrar, "brewing", "herbalism", AbilitySlot.THIRD, ReapingSplash::new);
    PairAbility.register(registrar, "brewing", "chronos", AbilitySlot.FIRST, MendedHour::new);
    PairAbility.register(registrar, "brewing", "chronos", AbilitySlot.SECOND, EchoSplash::new);
    PairAbility.register(registrar, "brewing", "chronos", AbilitySlot.THIRD, StopwatchFlask::new);
    PairAbility.register(registrar, "brewing", "tragoul", AbilitySlot.FIRST, SanguineDistill::new);
    PairAbility.register(registrar, "brewing", "tragoul", AbilitySlot.SECOND, LifeTincture::new);
    PairAbility.register(registrar, "brewing", "tragoul", AbilitySlot.THIRD, PactVintage::new);
    PairAbility.register(registrar, "brewing", "ranged", AbilitySlot.FIRST, StandFletching::new);
    PairAbility.register(registrar, "brewing", "ranged", AbilitySlot.SECOND, EagleDraught::new);
    PairAbility.register(registrar, "brewing", "ranged", AbilitySlot.THIRD, TippedRecovery::new);
    PairAbility.register(registrar, "brewing", "blocking", AbilitySlot.FIRST, BashFlask::new);
    PairAbility.register(registrar, "brewing", "blocking", AbilitySlot.SECOND, BulwarkCloud::new);
    PairAbility.register(registrar, "brewing", "blocking", AbilitySlot.THIRD, GuardDraught::new);
    PairAbility.register(registrar, "brewing", "excavation", AbilitySlot.FIRST, Quickmud::new);
    PairAbility.register(registrar, "brewing", "excavation", AbilitySlot.SECOND, SappersFlask::new);
    PairAbility.register(registrar, "brewing", "excavation", AbilitySlot.THIRD, Mudslinger::new);
    PairAbility.register(registrar, "brewing", "pickaxe", AbilitySlot.FIRST, ProspectorsDraught::new);
    PairAbility.register(registrar, "brewing", "pickaxe", AbilitySlot.SECOND, AcidFlask::new);
    PairAbility.register(registrar, "brewing", "pickaxe", AbilitySlot.THIRD, MineralBrew::new);
    PairAbility.register(registrar, "brewing", "golemancy", AbilitySlot.FIRST, QuickenedFrames::new);
    PairAbility.register(registrar, "brewing", "golemancy", AbilitySlot.SECOND, FlaskBearer::new);
    PairAbility.register(registrar, "brewing", "golemancy", AbilitySlot.THIRD, SiegeFlask::new);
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
