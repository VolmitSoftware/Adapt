package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.CalledShot;
import art.arcane.adapt.content.mutation.signature.PackHunt;

/** The abilities of the mutations Hunter leads. */
public final class HunterPairs {
  private HunterPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "hunter", "ranged", AbilitySlot.FIRST, CalledShot::new);
    PairAbility.register(registrar, "hunter", "taming", AbilitySlot.FIRST, PackHunt::new);
    PairAbility.register(registrar, "hunter", "axes", AbilitySlot.FIRST, WoundedSwing::new);
    PairAbility.register(registrar, "hunter", "axes", AbilitySlot.SECOND, BarkMend::new);
    PairAbility.register(registrar, "hunter", "axes", AbilitySlot.THIRD, BigGameSunder::new);
    PairAbility.register(registrar, "hunter", "discovery", AbilitySlot.FIRST, BigGameCompass::new);
    PairAbility.register(registrar, "hunter", "discovery", AbilitySlot.SECOND, FirstTrophy::new);
    PairAbility.register(registrar, "hunter", "discovery", AbilitySlot.THIRD, SnareAlarm::new);
    PairAbility.register(registrar, "hunter", "golemancy", AbilitySlot.FIRST, SharedInstinct::new);
    PairAbility.register(registrar, "hunter", "golemancy", AbilitySlot.SECOND, GathererSpoils::new);
    PairAbility.register(registrar, "hunter", "golemancy", AbilitySlot.THIRD, IronAdrenaline::new);
    PairAbility.register(registrar, "hunter", "herbalism", AbilitySlot.FIRST, SwarmCall::new);
    PairAbility.register(registrar, "hunter", "herbalism", AbilitySlot.SECOND, BaitedSnare::new);
    PairAbility.register(registrar, "hunter", "herbalism", AbilitySlot.THIRD, RootedStand::new);
    PairAbility.register(registrar, "hunter", "kinetics", AbilitySlot.FIRST, WoundedCharge::new);
    PairAbility.register(registrar, "hunter", "kinetics", AbilitySlot.SECOND, BigGameBreach::new);
    PairAbility.register(registrar, "hunter", "kinetics", AbilitySlot.THIRD, TrailLunge::new);
    PairAbility.register(registrar, "hunter", "stealth", AbilitySlot.FIRST, AmbushInstinct::new);
    PairAbility.register(registrar, "hunter", "stealth", AbilitySlot.SECOND, SmokeFlight::new);
    PairAbility.register(registrar, "hunter", "stealth", AbilitySlot.THIRD, ShadowMend::new);
    PairAbility.register(registrar, "hunter", "nether", AbilitySlot.FIRST, FireBlooded::new);
    PairAbility.register(registrar, "hunter", "nether", AbilitySlot.SECOND, NetherTrophies::new);
    PairAbility.register(registrar, "hunter", "nether", AbilitySlot.THIRD, EmberSnare::new);
    PairAbility.register(registrar, "hunter", "swords", AbilitySlot.FIRST, PatientKill::new);
    PairAbility.register(registrar, "hunter", "swords", AbilitySlot.SECOND, TrailCloser::new);
    PairAbility.register(registrar, "hunter", "swords", AbilitySlot.THIRD, DesperateBleed::new);
    PairAbility.register(registrar, "hunter", "blocking", AbilitySlot.FIRST, CorneredQuarry::new);
    PairAbility.register(registrar, "hunter", "blocking", AbilitySlot.SECOND, TuskGuard::new);
    PairAbility.register(registrar, "hunter", "blocking", AbilitySlot.THIRD, TrailReturn::new);
    PairAbility.register(registrar, "hunter", "crafting", AbilitySlot.FIRST, FieldDressing::new);
    PairAbility.register(registrar, "hunter", "crafting", AbilitySlot.SECOND, LuckyCraft::new);
    PairAbility.register(registrar, "hunter", "crafting", AbilitySlot.THIRD, HonedFocus::new);
    PairAbility.register(registrar, "hunter", "pickaxe", AbilitySlot.FIRST, SpawnerHunt::new);
    PairAbility.register(registrar, "hunter", "pickaxe", AbilitySlot.SECOND, StoneTrail::new);
    PairAbility.register(registrar, "hunter", "pickaxe", AbilitySlot.THIRD, HardHide::new);
    PairAbility.register(registrar, "hunter", "taming", AbilitySlot.SECOND, PackAdrenaline::new);
    PairAbility.register(registrar, "hunter", "taming", AbilitySlot.THIRD, TrophyTreats::new);
    PairAbility.register(registrar, "hunter", "architect", AbilitySlot.FIRST, SuddenBlind::new);
    PairAbility.register(registrar, "hunter", "architect", AbilitySlot.SECOND, ChalkedTrail::new);
    PairAbility.register(registrar, "hunter", "architect", AbilitySlot.THIRD, HomeGround::new);
    PairAbility.register(registrar, "hunter", "brewing", AbilitySlot.FIRST, TrophyReagents::new);
    PairAbility.register(registrar, "hunter", "brewing", AbilitySlot.SECOND, ReflexSwig::new);
    PairAbility.register(registrar, "hunter", "brewing", AbilitySlot.THIRD, BloodedVial::new);
    PairAbility.register(registrar, "hunter", "chronos", AbilitySlot.FIRST, PatientPredator::new);
    PairAbility.register(registrar, "hunter", "chronos", AbilitySlot.SECOND, HuntedMark::new);
    PairAbility.register(registrar, "hunter", "chronos", AbilitySlot.THIRD, CleanHour::new);
    PairAbility.register(registrar, "hunter", "enchanting", AbilitySlot.FIRST, EnchantedQuarry::new);
    PairAbility.register(registrar, "hunter", "enchanting", AbilitySlot.SECOND, TrophyTome::new);
    PairAbility.register(registrar, "hunter", "enchanting", AbilitySlot.THIRD, RuneTrail::new);
    PairAbility.register(registrar, "hunter", "ranged", AbilitySlot.SECOND, SpookedDraw::new);
    PairAbility.register(registrar, "hunter", "ranged", AbilitySlot.THIRD, LongGame::new);
    PairAbility.register(registrar, "hunter", "tragoul", AbilitySlot.FIRST, BleedingKin::new);
    PairAbility.register(registrar, "hunter", "tragoul", AbilitySlot.SECOND, BleedingSnare::new);
    PairAbility.register(registrar, "hunter", "tragoul", AbilitySlot.THIRD, TrophyBones::new);
    PairAbility.register(registrar, "hunter", "rift", AbilitySlot.FIRST, PearlYank::new);
    PairAbility.register(registrar, "hunter", "rift", AbilitySlot.SECOND, HuntedBlink::new);
    PairAbility.register(registrar, "hunter", "rift", AbilitySlot.THIRD, PearlSnare::new);
    PairAbility.register(registrar, "hunter", "unarmed", AbilitySlot.FIRST, CorneredBrawler::new);
    PairAbility.register(registrar, "hunter", "unarmed", AbilitySlot.SECOND, TrailPounce::new);
    PairAbility.register(registrar, "hunter", "unarmed", AbilitySlot.THIRD, CleanFist::new);
    PairAbility.register(registrar, "hunter", "agility", AbilitySlot.FIRST, StartleLeap::new);
    PairAbility.register(registrar, "hunter", "agility", AbilitySlot.SECOND, RunningKill::new);
    PairAbility.register(registrar, "hunter", "agility", AbilitySlot.THIRD, GhostSlide::new);
    PairAbility.register(registrar, "hunter", "excavation", AbilitySlot.FIRST, GoToGround::new);
    PairAbility.register(registrar, "hunter", "excavation", AbilitySlot.SECOND, AmbushShaft::new);
    PairAbility.register(registrar, "hunter", "excavation", AbilitySlot.THIRD, LuckySifting::new);
    PairAbility.register(registrar, "hunter", "seaborne", AbilitySlot.FIRST, BloodInTheWater::new);
    PairAbility.register(registrar, "hunter", "seaborne", AbilitySlot.SECOND, SharkBurst::new);
    PairAbility.register(registrar, "hunter", "seaborne", AbilitySlot.THIRD, SeaTrophies::new);
  }
}
