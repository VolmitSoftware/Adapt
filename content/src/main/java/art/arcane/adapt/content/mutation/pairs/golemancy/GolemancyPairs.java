package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.BoneLegion;
import art.arcane.adapt.content.mutation.signature.KennelCore;

/** The abilities of the mutations Golemancy leads. */
public final class GolemancyPairs {
  private GolemancyPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "golemancy", "tragoul", AbilitySlot.FIRST, BoneLegion::new);
    PairAbility.register(registrar, "golemancy", "architect", AbilitySlot.FIRST, BuilderGolem::new);
    PairAbility.register(registrar, "golemancy", "taming", AbilitySlot.FIRST, KennelCore::new);
    PairAbility.register(registrar, "golemancy", "tragoul", AbilitySlot.SECOND, BoneShift::new);
    PairAbility.register(registrar, "golemancy", "tragoul", AbilitySlot.THIRD, PainfulGuard::new);
    PairAbility.register(registrar, "golemancy", "hunter", AbilitySlot.THIRD, GiantKillers::new);
    PairAbility.register(registrar, "golemancy", "kinetics", AbilitySlot.SECOND, GroundPound::new);
    PairAbility.register(registrar, "golemancy", "swords", AbilitySlot.FIRST, DrilledGolems::new);
    PairAbility.register(registrar, "golemancy", "swords", AbilitySlot.SECOND, GolemRiposte::new);
    PairAbility.register(registrar, "golemancy", "excavation", AbilitySlot.SECOND, GolemStomp::new);
    PairAbility.register(registrar, "golemancy", "axes", AbilitySlot.SECOND, GolemCleave::new);
    PairAbility.register(registrar, "golemancy", "unarmed", AbilitySlot.FIRST, BrawlerFrame::new);
    PairAbility.register(registrar, "golemancy", "unarmed", AbilitySlot.THIRD, OpeningBell::new);
    PairAbility.register(registrar, "golemancy", "ranged", AbilitySlot.SECOND, PinningSnow::new);
    PairAbility.register(registrar, "golemancy", "ranged", AbilitySlot.THIRD, ReturnedFire::new);
    PairAbility.register(registrar, "golemancy", "stealth", AbilitySlot.SECOND, SmokingFrame::new);
    PairAbility.register(registrar, "golemancy", "agility", AbilitySlot.SECOND, PounceOrder::new);
    PairAbility.register(registrar, "golemancy", "blocking", AbilitySlot.FIRST, ShieldbearingGolems::new);
    PairAbility.register(registrar, "golemancy", "blocking", AbilitySlot.SECOND, TowerShields::new);
    PairAbility.register(registrar, "golemancy", "blocking", AbilitySlot.THIRD, BastionRally::new);
    PairAbility.register(registrar, "golemancy", "nether", AbilitySlot.THIRD, GhastGuard::new);
    PairAbility.register(registrar, "golemancy", "unarmed", AbilitySlot.SECOND, GolemClap::new);
    PairAbility.register(registrar, "golemancy", "hunter", AbilitySlot.FIRST, TrailGolems::new);
    PairAbility.register(registrar, "golemancy", "brewing", AbilitySlot.SECOND, CenserWalk::new);
    PairAbility.register(registrar, "golemancy", "chronos", AbilitySlot.THIRD, IronDebt::new);
    PairAbility.register(registrar, "golemancy", "taming", AbilitySlot.SECOND, PetWarden::new);
    PairAbility.register(registrar, "golemancy", "taming", AbilitySlot.THIRD, StasisKennel::new);
    PairAbility.register(registrar, "golemancy", "stealth", AbilitySlot.FIRST, SilentSentry::new);
    PairAbility.register(registrar, "golemancy", "stealth", AbilitySlot.THIRD, SharedShadow::new);
    PairAbility.register(registrar, "golemancy", "ranged", AbilitySlot.FIRST, ArcherGolems::new);
    PairAbility.register(registrar, "golemancy", "kinetics", AbilitySlot.FIRST, GolemSpringboard::new);
    PairAbility.register(registrar, "golemancy", "seaborne", AbilitySlot.THIRD, BrineGolems::new);
    PairAbility.register(registrar, "golemancy", "herbalism", AbilitySlot.THIRD, MossyFrame::new);
    PairAbility.register(registrar, "golemancy", "axes", AbilitySlot.THIRD, RelayThrow::new);
    PairAbility.register(registrar, "golemancy", "discovery", AbilitySlot.THIRD, WatchfulFrames::new);
    PairAbility.register(registrar, "golemancy", "excavation", AbilitySlot.THIRD, SinkholeRetreat::new);
    PairAbility.register(registrar, "golemancy", "agility", AbilitySlot.THIRD, FeintReply::new);
    PairAbility.register(registrar, "golemancy", "agility", AbilitySlot.FIRST, LivingLedge::new);
    PairAbility.register(registrar, "golemancy", "pickaxe", AbilitySlot.THIRD, TemperedFrames::new);
    PairAbility.register(registrar, "golemancy", "chronos", AbilitySlot.FIRST, TickKeeper::new);
    PairAbility.register(registrar, "golemancy", "herbalism", AbilitySlot.FIRST, GreenHands::new);
    PairAbility.register(registrar, "golemancy", "rift", AbilitySlot.THIRD, MagnetGatherers::new);
    PairAbility.register(registrar, "golemancy", "discovery", AbilitySlot.FIRST, Pathfinder::new);
    PairAbility.register(registrar, "golemancy", "kinetics", AbilitySlot.THIRD, PocketRider::new);
    PairAbility.register(registrar, "golemancy", "excavation", AbilitySlot.FIRST, DiggerGolem::new);
    PairAbility.register(registrar, "golemancy", "pickaxe", AbilitySlot.FIRST, MinersCore::new);
    PairAbility.register(registrar, "golemancy", "pickaxe", AbilitySlot.SECOND, GolemSurvey::new);
    PairAbility.register(registrar, "golemancy", "nether", AbilitySlot.SECOND, BasaltBreakers::new);
    PairAbility.register(registrar, "golemancy", "discovery", AbilitySlot.SECOND, HoardedGrit::new);
    PairAbility.register(registrar, "golemancy", "axes", AbilitySlot.FIRST, FellingCrew::new);
    PairAbility.register(registrar, "golemancy", "herbalism", AbilitySlot.SECOND, SowingGolems::new);
    PairAbility.register(registrar, "golemancy", "seaborne", AbilitySlot.FIRST, FortuneAnglers::new);
    PairAbility.register(registrar, "golemancy", "seaborne", AbilitySlot.SECOND, SwimmingGatherers::new);
    PairAbility.register(registrar, "golemancy", "hunter", AbilitySlot.SECOND, CleanCull::new);
    PairAbility.register(registrar, "golemancy", "crafting", AbilitySlot.SECOND, ScrapHands::new);
    PairAbility.register(registrar, "golemancy", "nether", AbilitySlot.FIRST, GolemBarterer::new);
    PairAbility.register(registrar, "golemancy", "architect", AbilitySlot.SECOND, MasonsWatch::new);
    PairAbility.register(registrar, "golemancy", "crafting", AbilitySlot.FIRST, AssemblyGolem::new);
    PairAbility.register(registrar, "golemancy", "crafting", AbilitySlot.THIRD, PowderGallery::new);
    PairAbility.register(registrar, "golemancy", "brewing", AbilitySlot.FIRST, Brewmaster::new);
    PairAbility.register(registrar, "golemancy", "brewing", AbilitySlot.THIRD, BrewedRune::new);
    PairAbility.register(registrar, "golemancy", "enchanting", AbilitySlot.FIRST, EssenceShelves::new);
    PairAbility.register(registrar, "golemancy", "enchanting", AbilitySlot.SECOND, BookboundRunes::new);
    PairAbility.register(registrar, "golemancy", "enchanting", AbilitySlot.THIRD, OrbCollector::new);
    PairAbility.register(registrar, "golemancy", "chronos", AbilitySlot.SECOND, StillSentry::new);
    PairAbility.register(registrar, "golemancy", "rift", AbilitySlot.FIRST, VoidDeposit::new);
    PairAbility.register(registrar, "golemancy", "rift", AbilitySlot.SECOND, PocketStasis::new);
    PairAbility.register(registrar, "golemancy", "swords", AbilitySlot.THIRD, GolemWhetstone::new);
    PairAbility.register(registrar, "golemancy", "architect", AbilitySlot.THIRD, SiegeLadder::new);
  }
}
