package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.EchoStrike;
import art.arcane.adapt.content.mutation.signature.LongUndo;
import art.arcane.adapt.content.mutation.signature.Overclock;
import art.arcane.adapt.content.mutation.signature.PausedPotions;
import art.arcane.adapt.content.mutation.signature.RecallTheBlink;
import art.arcane.adapt.content.mutation.signature.RewoundCompanion;
import art.arcane.adapt.content.mutation.signature.SeasonTurn;

/** The abilities of the mutations Chronos leads. */
public final class ChronosPairs {
  private ChronosPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "chronos", "swords", AbilitySlot.FIRST, EchoStrike::new);
    PairAbility.register(registrar, "chronos", "rift", AbilitySlot.FIRST, RecallTheBlink::new);
    PairAbility.register(registrar, "chronos", "herbalism", AbilitySlot.FIRST, SeasonTurn::new);
    PairAbility.register(registrar, "chronos", "architect", AbilitySlot.FIRST, LongUndo::new);
    PairAbility.register(registrar, "chronos", "brewing", AbilitySlot.FIRST, PausedPotions::new);
    PairAbility.register(registrar, "chronos", "taming", AbilitySlot.FIRST, RewoundCompanion::new);
    PairAbility.register(registrar, "chronos", "golemancy", AbilitySlot.FIRST, Overclock::new);
    PairAbility.register(registrar, "chronos", "blocking", AbilitySlot.FIRST, GuardedDebt::new);
    PairAbility.register(registrar, "chronos", "architect", AbilitySlot.SECOND, HourglassShelter::new);
    PairAbility.register(registrar, "chronos", "crafting", AbilitySlot.THIRD, MendedMoment::new);
    PairAbility.register(registrar, "chronos", "agility", AbilitySlot.THIRD, EscapeHour::new);
    PairAbility.register(registrar, "chronos", "discovery", AbilitySlot.THIRD, SecondLook::new);
    PairAbility.register(registrar, "chronos", "axes", AbilitySlot.THIRD, PetrifiedBark::new);
    PairAbility.register(registrar, "chronos", "swords", AbilitySlot.THIRD, LastSecondParry::new);
    PairAbility.register(registrar, "chronos", "golemancy", AbilitySlot.THIRD, GolemHourglass::new);
    PairAbility.register(registrar, "chronos", "herbalism", AbilitySlot.THIRD, BorrowedHarvest::new);
    PairAbility.register(registrar, "chronos", "unarmed", AbilitySlot.THIRD, PunchInterest::new);
    PairAbility.register(registrar, "chronos", "seaborne", AbilitySlot.THIRD, BorrowedBreath::new);
    PairAbility.register(registrar, "chronos", "stealth", AbilitySlot.SECOND, HiddenDebt::new);
    PairAbility.register(registrar, "chronos", "ranged", AbilitySlot.SECOND, HangingDraw::new);
    PairAbility.register(registrar, "chronos", "rift", AbilitySlot.THIRD, VoidWatch::new);
    PairAbility.register(registrar, "chronos", "agility", AbilitySlot.FIRST, BorrowedAirtime::new);
    PairAbility.register(registrar, "chronos", "kinetics", AbilitySlot.FIRST, SuspendedSmash::new);
    PairAbility.register(registrar, "chronos", "nether", AbilitySlot.SECOND, LavaHover::new);
    PairAbility.register(registrar, "chronos", "ranged", AbilitySlot.THIRD, SeenThisShot::new);
    PairAbility.register(registrar, "chronos", "tragoul", AbilitySlot.THIRD, RememberedDeath::new);
    PairAbility.register(registrar, "chronos", "brewing", AbilitySlot.THIRD, LearnedAntidote::new);
    PairAbility.register(registrar, "chronos", "discovery", AbilitySlot.FIRST, RememberedFoe::new);
    PairAbility.register(registrar, "chronos", "hunter", AbilitySlot.THIRD, OvertimeInstinct::new);
    PairAbility.register(registrar, "chronos", "nether", AbilitySlot.THIRD, LongEmber::new);
    PairAbility.register(registrar, "chronos", "pickaxe", AbilitySlot.THIRD, OreFurnace::new);
    PairAbility.register(registrar, "chronos", "architect", AbilitySlot.THIRD, PatinaClock::new);
    PairAbility.register(registrar, "chronos", "crafting", AbilitySlot.SECOND, PocketHours::new);
    PairAbility.register(registrar, "chronos", "seaborne", AbilitySlot.SECOND, TideAccelerate::new);
    PairAbility.register(registrar, "chronos", "discovery", AbilitySlot.SECOND, PatientBrush::new);
    PairAbility.register(registrar, "chronos", "taming", AbilitySlot.THIRD, BottledRecovery::new);
    PairAbility.register(registrar, "chronos", "herbalism", AbilitySlot.SECOND, BottledSeason::new);
    PairAbility.register(registrar, "chronos", "crafting", AbilitySlot.FIRST, UnwornEdge::new);
    PairAbility.register(registrar, "chronos", "enchanting", AbilitySlot.SECOND, UnworkedIron::new);
    PairAbility.register(registrar, "chronos", "excavation", AbilitySlot.FIRST, EchoClod::new);
    PairAbility.register(registrar, "chronos", "axes", AbilitySlot.SECOND, EchoThrow::new);
    PairAbility.register(registrar, "chronos", "excavation", AbilitySlot.SECOND, RewoundEarth::new);
    PairAbility.register(registrar, "chronos", "enchanting", AbilitySlot.THIRD, SecondThoughts::new);
    PairAbility.register(registrar, "chronos", "hunter", AbilitySlot.SECOND, RootedPrey::new);
    PairAbility.register(registrar, "chronos", "kinetics", AbilitySlot.SECOND, LongTouch::new);
    PairAbility.register(registrar, "chronos", "blocking", AbilitySlot.SECOND, UnwornShield::new);
    PairAbility.register(registrar, "chronos", "golemancy", AbilitySlot.SECOND, RecallRoster::new);
    PairAbility.register(registrar, "chronos", "tragoul", AbilitySlot.FIRST, EchoedDeaths::new);
    PairAbility.register(registrar, "chronos", "unarmed", AbilitySlot.SECOND, RecallGrip::new);
    PairAbility.register(registrar, "chronos", "hunter", AbilitySlot.FIRST, BackToTheWound::new);
    PairAbility.register(registrar, "chronos", "agility", AbilitySlot.SECOND, RewoundStride::new);
    PairAbility.register(registrar, "chronos", "stealth", AbilitySlot.FIRST, RecallDecoy::new);
    PairAbility.register(registrar, "chronos", "enchanting", AbilitySlot.FIRST, UnwornGear::new);
    PairAbility.register(registrar, "chronos", "unarmed", AbilitySlot.FIRST, HeldCombo::new);
    PairAbility.register(registrar, "chronos", "axes", AbilitySlot.FIRST, RewoundThrow::new);
    PairAbility.register(registrar, "chronos", "ranged", AbilitySlot.FIRST, ArrowStop::new);
    PairAbility.register(registrar, "chronos", "excavation", AbilitySlot.THIRD, StalledGraves::new);
    PairAbility.register(registrar, "chronos", "pickaxe", AbilitySlot.FIRST, FastHours::new);
    PairAbility.register(registrar, "chronos", "pickaxe", AbilitySlot.SECOND, StilledFlow::new);
    PairAbility.register(registrar, "chronos", "taming", AbilitySlot.SECOND, PackInStasis::new);
    PairAbility.register(registrar, "chronos", "blocking", AbilitySlot.THIRD, ShieldBubble::new);
    PairAbility.register(registrar, "chronos", "tragoul", AbilitySlot.SECOND, FrozenTithe::new);
    PairAbility.register(registrar, "chronos", "brewing", AbilitySlot.SECOND, SteepedBomb::new);
    PairAbility.register(registrar, "chronos", "rift", AbilitySlot.SECOND, PearlStasis::new);
    PairAbility.register(registrar, "chronos", "seaborne", AbilitySlot.FIRST, StoppedTide::new);
    PairAbility.register(registrar, "chronos", "kinetics", AbilitySlot.THIRD, ShatteredStillness::new);
    PairAbility.register(registrar, "chronos", "stealth", AbilitySlot.THIRD, FrozenPrey::new);
    PairAbility.register(registrar, "chronos", "nether", AbilitySlot.FIRST, HeldFireballs::new);
    PairAbility.register(registrar, "chronos", "swords", AbilitySlot.SECOND, HeldBleed::new);
  }
}
