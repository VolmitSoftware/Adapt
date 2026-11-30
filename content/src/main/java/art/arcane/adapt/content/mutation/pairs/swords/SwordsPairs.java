package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.UnseenBlade;

/** The abilities of the mutations Swords leads. */
public final class SwordsPairs {
  private SwordsPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "swords", "stealth", AbilitySlot.FIRST, UnseenBlade::new);
    PairAbility.register(registrar, "swords", "taming", AbilitySlot.FIRST, BloodScent::new);
    PairAbility.register(registrar, "swords", "hunter", AbilitySlot.FIRST, BleedingTrack::new);
    PairAbility.register(registrar, "swords", "stealth", AbilitySlot.SECOND, HamstringFade::new);
    PairAbility.register(registrar, "swords", "stealth", AbilitySlot.THIRD, BlindSide::new);
    PairAbility.register(registrar, "swords", "unarmed", AbilitySlot.THIRD, BrokenBlade::new);
    PairAbility.register(registrar, "swords", "brewing", AbilitySlot.FIRST, CoatedEdge::new);
    PairAbility.register(registrar, "swords", "chronos", AbilitySlot.SECOND, RootingHamstring::new);
    PairAbility.register(registrar, "swords", "enchanting", AbilitySlot.FIRST, StolenRunes::new);
    PairAbility.register(registrar, "swords", "ranged", AbilitySlot.FIRST, MarkedCut::new);
    PairAbility.register(registrar, "swords", "taming", AbilitySlot.THIRD, PetRiposte::new);
    PairAbility.register(registrar, "swords", "excavation", AbilitySlot.THIRD, GroundRiposte::new);
    PairAbility.register(registrar, "swords", "hunter", AbilitySlot.THIRD, RiposteFocus::new);
    PairAbility.register(registrar, "swords", "blocking", AbilitySlot.FIRST, DeflectingEdge::new);
    PairAbility.register(registrar, "swords", "blocking", AbilitySlot.SECOND, RiposteBash::new);
    PairAbility.register(registrar, "swords", "blocking", AbilitySlot.THIRD, CrescentMend::new);
    PairAbility.register(registrar, "swords", "seaborne", AbilitySlot.THIRD, BrineRiposte::new);
    PairAbility.register(registrar, "swords", "architect", AbilitySlot.SECOND, BrickParry::new);
    PairAbility.register(registrar, "swords", "ranged", AbilitySlot.SECOND, ArrowRiposte::new);
    PairAbility.register(registrar, "swords", "rift", AbilitySlot.THIRD, BehindYou::new);
    PairAbility.register(registrar, "swords", "excavation", AbilitySlot.FIRST, TrenchMachete::new);
    PairAbility.register(registrar, "swords", "axes", AbilitySlot.SECOND, JunglePath::new);
    PairAbility.register(registrar, "swords", "herbalism", AbilitySlot.FIRST, ReapingMachete::new);
    PairAbility.register(registrar, "swords", "crafting", AbilitySlot.SECOND, WeaversMachete::new);
    PairAbility.register(registrar, "swords", "seaborne", AbilitySlot.SECOND, KelpMachete::new);
    PairAbility.register(registrar, "swords", "architect", AbilitySlot.FIRST, ClearingCut::new);
    PairAbility.register(registrar, "swords", "brewing", AbilitySlot.THIRD, HerbCutter::new);
    PairAbility.register(registrar, "swords", "discovery", AbilitySlot.SECOND, RuinWhetstone::new);
    PairAbility.register(registrar, "swords", "herbalism", AbilitySlot.SECOND, FlowerOil::new);
    PairAbility.register(registrar, "swords", "unarmed", AbilitySlot.SECOND, HonedKnuckles::new);
    PairAbility.register(registrar, "swords", "pickaxe", AbilitySlot.THIRD, WhettedPick::new);
    PairAbility.register(registrar, "swords", "architect", AbilitySlot.THIRD, StonecutterHone::new);
    PairAbility.register(registrar, "swords", "enchanting", AbilitySlot.SECOND, LapisHone::new);
    PairAbility.register(registrar, "swords", "agility", AbilitySlot.FIRST, SkyDuel::new);
    PairAbility.register(registrar, "swords", "agility", AbilitySlot.SECOND, RisingLunge::new);
    PairAbility.register(registrar, "swords", "axes", AbilitySlot.FIRST, Guardbreaker::new);
    PairAbility.register(registrar, "swords", "golemancy", AbilitySlot.THIRD, PairedLunge::new);
    PairAbility.register(registrar, "swords", "kinetics", AbilitySlot.FIRST, PlungingCut::new);
    PairAbility.register(registrar, "swords", "kinetics", AbilitySlot.THIRD, WindCutter::new);
    PairAbility.register(registrar, "swords", "nether", AbilitySlot.FIRST, CinderCyclone::new);
    PairAbility.register(registrar, "swords", "nether", AbilitySlot.THIRD, LavaLunge::new);
    PairAbility.register(registrar, "swords", "pickaxe", AbilitySlot.FIRST, StoneSplitter::new);
    PairAbility.register(registrar, "swords", "rift", AbilitySlot.FIRST, RiftLunge::new);
    PairAbility.register(registrar, "swords", "seaborne", AbilitySlot.FIRST, WhirlpoolCyclone::new);
    PairAbility.register(registrar, "swords", "tragoul", AbilitySlot.FIRST, ReapingCyclone::new);
    PairAbility.register(registrar, "swords", "excavation", AbilitySlot.SECOND, GravesideKill::new);
    PairAbility.register(registrar, "swords", "tragoul", AbilitySlot.SECOND, ExecutionBurst::new);
    PairAbility.register(registrar, "swords", "axes", AbilitySlot.THIRD, HewnGuard::new);
    PairAbility.register(registrar, "swords", "discovery", AbilitySlot.FIRST, StoriedBlade::new);
    PairAbility.register(registrar, "swords", "golemancy", AbilitySlot.SECOND, SharedCrescent::new);
    PairAbility.register(registrar, "swords", "herbalism", AbilitySlot.THIRD, FedFurrows::new);
    PairAbility.register(registrar, "swords", "nether", AbilitySlot.SECOND, BlazeHeirloom::new);
    PairAbility.register(registrar, "swords", "crafting", AbilitySlot.FIRST, StripTheFallen::new);
    PairAbility.register(registrar, "swords", "crafting", AbilitySlot.THIRD, HeadsmansDue::new);
    PairAbility.register(registrar, "swords", "pickaxe", AbilitySlot.SECOND, DeepKill::new);
    PairAbility.register(registrar, "swords", "ranged", AbilitySlot.THIRD, PulledShafts::new);
    PairAbility.register(registrar, "swords", "rift", AbilitySlot.SECOND, KillingStep::new);
    PairAbility.register(registrar, "swords", "taming", AbilitySlot.SECOND, PackDuel::new);
    PairAbility.register(registrar, "swords", "agility", AbilitySlot.THIRD, FocusedPlating::new);
    PairAbility.register(registrar, "swords", "discovery", AbilitySlot.THIRD, DuelNotes::new);
    PairAbility.register(registrar, "swords", "golemancy", AbilitySlot.FIRST, SecondDuel::new);
    PairAbility.register(registrar, "swords", "brewing", AbilitySlot.SECOND, DuelistsDraught::new);
    PairAbility.register(registrar, "swords", "chronos", AbilitySlot.THIRD, ReadTheDuel::new);
    PairAbility.register(registrar, "swords", "kinetics", AbilitySlot.SECOND, DuelistsSpace::new);
    PairAbility.register(registrar, "swords", "tragoul", AbilitySlot.THIRD, MarrowFlow::new);
    PairAbility.register(registrar, "swords", "unarmed", AbilitySlot.FIRST, PommelStrike::new);
    PairAbility.register(registrar, "swords", "enchanting", AbilitySlot.THIRD, FlowingScript::new);
    PairAbility.register(registrar, "swords", "chronos", AbilitySlot.FIRST, StolenSecond::new);
    PairAbility.register(registrar, "swords", "hunter", AbilitySlot.SECOND, TrophyEdge::new);
  }
}
