package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.IronGuard;

/** The abilities of the mutations Unarmed leads. */
public final class UnarmedPairs {
  private UnarmedPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "unarmed", "blocking", AbilitySlot.FIRST, IronGuard::new);
    PairAbility.register(registrar, "unarmed", "blocking", AbilitySlot.SECOND, ShieldCrackerClap::new);
    PairAbility.register(registrar, "unarmed", "chronos", AbilitySlot.SECOND, HungThrow::new);
    PairAbility.register(registrar, "unarmed", "hunter", AbilitySlot.SECOND, WoundedCalm::new);
    PairAbility.register(registrar, "unarmed", "rift", AbilitySlot.SECOND, PocketDisarm::new);
    PairAbility.register(registrar, "unarmed", "herbalism", AbilitySlot.FIRST, ThreshersFist::new);
    PairAbility.register(registrar, "unarmed", "herbalism", AbilitySlot.SECOND, FieldSnack::new);
    PairAbility.register(registrar, "unarmed", "herbalism", AbilitySlot.THIRD, SnaringFinish::new);
    PairAbility.register(registrar, "unarmed", "nether", AbilitySlot.FIRST, FlintKnuckles::new);
    PairAbility.register(registrar, "unarmed", "nether", AbilitySlot.SECOND, RockBreaker::new);
    PairAbility.register(registrar, "unarmed", "nether", AbilitySlot.THIRD, SmotheringBlow::new);
    PairAbility.register(registrar, "unarmed", "stealth", AbilitySlot.FIRST, PickpocketJab::new);
    PairAbility.register(registrar, "unarmed", "stealth", AbilitySlot.SECOND, NerveStrike::new);
    PairAbility.register(registrar, "unarmed", "stealth", AbilitySlot.THIRD, SmokeClap::new);
    PairAbility.register(registrar, "unarmed", "tragoul", AbilitySlot.FIRST, RedHaymaker::new);
    PairAbility.register(registrar, "unarmed", "tragoul", AbilitySlot.SECOND, StillBlood::new);
    PairAbility.register(registrar, "unarmed", "tragoul", AbilitySlot.THIRD, PlagueClap::new);
    PairAbility.register(registrar, "unarmed", "blocking", AbilitySlot.THIRD, GuardedStillness::new);
    PairAbility.register(registrar, "unarmed", "crafting", AbilitySlot.FIRST, KnuckleBreakdown::new);
    PairAbility.register(registrar, "unarmed", "crafting", AbilitySlot.SECOND, MindfulCraft::new);
    PairAbility.register(registrar, "unarmed", "crafting", AbilitySlot.THIRD, PaddedCannon::new);
    PairAbility.register(registrar, "unarmed", "pickaxe", AbilitySlot.FIRST, KnuckleChisel::new);
    PairAbility.register(registrar, "unarmed", "pickaxe", AbilitySlot.SECOND, WallDriver::new);
    PairAbility.register(registrar, "unarmed", "pickaxe", AbilitySlot.THIRD, QuarryRest::new);
    PairAbility.register(registrar, "unarmed", "seaborne", AbilitySlot.FIRST, DrowningGrip::new);
    PairAbility.register(registrar, "unarmed", "seaborne", AbilitySlot.SECOND, TidalClap::new);
    PairAbility.register(registrar, "unarmed", "seaborne", AbilitySlot.THIRD, BreathTaken::new);
    PairAbility.register(registrar, "unarmed", "architect", AbilitySlot.FIRST, BoxedIn::new);
    PairAbility.register(registrar, "unarmed", "architect", AbilitySlot.SECOND, BreachCharge::new);
    PairAbility.register(registrar, "unarmed", "architect", AbilitySlot.THIRD, QuietRoom::new);
    PairAbility.register(registrar, "unarmed", "brewing", AbilitySlot.FIRST, StolenTonic::new);
    PairAbility.register(registrar, "unarmed", "brewing", AbilitySlot.SECOND, StillWater::new);
    PairAbility.register(registrar, "unarmed", "brewing", AbilitySlot.THIRD, GustDose::new);
    PairAbility.register(registrar, "unarmed", "chronos", AbilitySlot.FIRST, EchoKnuckles::new);
    PairAbility.register(registrar, "unarmed", "chronos", AbilitySlot.THIRD, QuietHours::new);
    PairAbility.register(registrar, "unarmed", "enchanting", AbilitySlot.FIRST, StrippingBlow::new);
    PairAbility.register(registrar, "unarmed", "enchanting", AbilitySlot.SECOND, KnockoutLore::new);
    PairAbility.register(registrar, "unarmed", "enchanting", AbilitySlot.THIRD, UnwrittenGrip::new);
    PairAbility.register(registrar, "unarmed", "kinetics", AbilitySlot.FIRST, FallingClap::new);
    PairAbility.register(registrar, "unarmed", "kinetics", AbilitySlot.SECOND, RunningRam::new);
    PairAbility.register(registrar, "unarmed", "kinetics", AbilitySlot.THIRD, IronBrace::new);
    PairAbility.register(registrar, "unarmed", "ranged", AbilitySlot.FIRST, LivingArrow::new);
    PairAbility.register(registrar, "unarmed", "ranged", AbilitySlot.SECOND, ArrowCatch::new);
    PairAbility.register(registrar, "unarmed", "ranged", AbilitySlot.THIRD, BankedCombo::new);
    PairAbility.register(registrar, "unarmed", "rift", AbilitySlot.FIRST, PuntThrough::new);
    PairAbility.register(registrar, "unarmed", "rift", AbilitySlot.THIRD, BlinkCharge::new);
    PairAbility.register(registrar, "unarmed", "swords", AbilitySlot.FIRST, CatchBlade::new);
    PairAbility.register(registrar, "unarmed", "swords", AbilitySlot.SECOND, HandToHilt::new);
    PairAbility.register(registrar, "unarmed", "swords", AbilitySlot.THIRD, LowTackle::new);
    PairAbility.register(registrar, "unarmed", "agility", AbilitySlot.FIRST, ReboundCharge::new);
    PairAbility.register(registrar, "unarmed", "agility", AbilitySlot.SECOND, GrappleVault::new);
    PairAbility.register(registrar, "unarmed", "agility", AbilitySlot.THIRD, CalmBeforeSprint::new);
    PairAbility.register(registrar, "unarmed", "excavation", AbilitySlot.FIRST, EarthClap::new);
    PairAbility.register(registrar, "unarmed", "excavation", AbilitySlot.SECOND, PlantedThrow::new);
    PairAbility.register(registrar, "unarmed", "excavation", AbilitySlot.THIRD, GraveBrawler::new);
    PairAbility.register(registrar, "unarmed", "hunter", AbilitySlot.FIRST, GroundAndPound::new);
    PairAbility.register(registrar, "unarmed", "hunter", AbilitySlot.THIRD, SnatchedWeapon::new);
    PairAbility.register(registrar, "unarmed", "taming", AbilitySlot.FIRST, PackCombo::new);
    PairAbility.register(registrar, "unarmed", "taming", AbilitySlot.SECOND, TossedToThePack::new);
    PairAbility.register(registrar, "unarmed", "taming", AbilitySlot.THIRD, PackSecondWind::new);
    PairAbility.register(registrar, "unarmed", "axes", AbilitySlot.FIRST, KnuckleFelling::new);
    PairAbility.register(registrar, "unarmed", "axes", AbilitySlot.SECOND, StolenHatchet::new);
    PairAbility.register(registrar, "unarmed", "axes", AbilitySlot.THIRD, ClapShake::new);
    PairAbility.register(registrar, "unarmed", "discovery", AbilitySlot.FIRST, KnockingFist::new);
    PairAbility.register(registrar, "unarmed", "discovery", AbilitySlot.SECOND, StillCompass::new);
    PairAbility.register(registrar, "unarmed", "discovery", AbilitySlot.THIRD, SiftingFists::new);
    PairAbility.register(registrar, "unarmed", "golemancy", AbilitySlot.FIRST, TagTeam::new);
    PairAbility.register(registrar, "unarmed", "golemancy", AbilitySlot.SECOND, SharedCalm::new);
    PairAbility.register(registrar, "unarmed", "golemancy", AbilitySlot.THIRD, GolemToss::new);
  }
}
