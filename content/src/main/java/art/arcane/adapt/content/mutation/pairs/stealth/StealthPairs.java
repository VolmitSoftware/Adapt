package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.ShadowRiposte;
import art.arcane.adapt.content.mutation.signature.VoidStep;

/** The abilities of the mutations Stealth leads. */
public final class StealthPairs {
  private StealthPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    PairAbility.register(registrar, "stealth", "swords", AbilitySlot.FIRST, ShadowRiposte::new);
    PairAbility.register(registrar, "stealth", "rift", AbilitySlot.FIRST, VoidStep::new);
    PairAbility.register(registrar, "stealth", "nether", AbilitySlot.THIRD, CrouchedEmber::new);
    PairAbility.register(registrar, "stealth", "seaborne", AbilitySlot.SECOND, HeldBreath::new);
    PairAbility.register(registrar, "stealth", "taming", AbilitySlot.THIRD, DenMeal::new);
    PairAbility.register(registrar, "stealth", "tragoul", AbilitySlot.SECOND, UmbralBlood::new);
    PairAbility.register(registrar, "stealth", "brewing", AbilitySlot.THIRD, UmbralRefill::new);
    PairAbility.register(registrar, "stealth", "unarmed", AbilitySlot.THIRD, QuietRecovery::new);
    PairAbility.register(registrar, "stealth", "herbalism", AbilitySlot.THIRD, HiddenForage::new);
    PairAbility.register(registrar, "stealth", "pickaxe", AbilitySlot.SECOND, SneakRations::new);
    PairAbility.register(registrar, "stealth", "agility", AbilitySlot.FIRST, ClingingShadow::new);
    PairAbility.register(registrar, "stealth", "herbalism", AbilitySlot.FIRST, HedgeHide::new);
    PairAbility.register(registrar, "stealth", "seaborne", AbilitySlot.FIRST, BelowTheSurface::new);
    PairAbility.register(registrar, "stealth", "taming", AbilitySlot.FIRST, SilentPack::new);
    PairAbility.register(registrar, "stealth", "kinetics", AbilitySlot.FIRST, LowGlide::new);
    PairAbility.register(registrar, "stealth", "excavation", AbilitySlot.SECOND, MoundDecoy::new);
    PairAbility.register(registrar, "stealth", "hunter", AbilitySlot.SECOND, DecoyInstinct::new);
    PairAbility.register(registrar, "stealth", "axes", AbilitySlot.SECOND, ArmedDecoy::new);
    PairAbility.register(registrar, "stealth", "golemancy", AbilitySlot.FIRST, GolemDouble::new);
    PairAbility.register(registrar, "stealth", "herbalism", AbilitySlot.SECOND, ScarecrowDecoy::new);
    PairAbility.register(registrar, "stealth", "swords", AbilitySlot.SECOND, DecoyBlade::new);
    PairAbility.register(registrar, "stealth", "blocking", AbilitySlot.FIRST, ShieldedDecoy::new);
    PairAbility.register(registrar, "stealth", "seaborne", AbilitySlot.THIRD, BaitDecoy::new);
    PairAbility.register(registrar, "stealth", "taming", AbilitySlot.SECOND, PackSwap::new);
    PairAbility.register(registrar, "stealth", "chronos", AbilitySlot.SECOND, RetracingDecoy::new);
    PairAbility.register(registrar, "stealth", "enchanting", AbilitySlot.SECOND, ThornyDouble::new);
    PairAbility.register(registrar, "stealth", "ranged", AbilitySlot.FIRST, DecoyArcher::new);
    PairAbility.register(registrar, "stealth", "rift", AbilitySlot.SECOND, PearlDecoy::new);
    PairAbility.register(registrar, "stealth", "unarmed", AbilitySlot.SECOND, SwingingDecoy::new);
    PairAbility.register(registrar, "stealth", "excavation", AbilitySlot.FIRST, DustCloud::new);
    PairAbility.register(registrar, "stealth", "nether", AbilitySlot.FIRST, EmberPellet::new);
    PairAbility.register(registrar, "stealth", "blocking", AbilitySlot.SECOND, SmokeWall::new);
    PairAbility.register(registrar, "stealth", "architect", AbilitySlot.FIRST, SmokeBlind::new);
    PairAbility.register(registrar, "stealth", "brewing", AbilitySlot.SECOND, LacedSmoke::new);
    PairAbility.register(registrar, "stealth", "ranged", AbilitySlot.SECOND, SmokeArrow::new);
    PairAbility.register(registrar, "stealth", "tragoul", AbilitySlot.THIRD, PlagueSmoke::new);
    PairAbility.register(registrar, "stealth", "agility", AbilitySlot.THIRD, PounceStrike::new);
    PairAbility.register(registrar, "stealth", "hunter", AbilitySlot.FIRST, StalkersRamp::new);
    PairAbility.register(registrar, "stealth", "hunter", AbilitySlot.THIRD, SnareAmbush::new);
    PairAbility.register(registrar, "stealth", "axes", AbilitySlot.FIRST, AmbushCleave::new);
    PairAbility.register(registrar, "stealth", "golemancy", AbilitySlot.THIRD, FlankingAssassin::new);
    PairAbility.register(registrar, "stealth", "crafting", AbilitySlot.FIRST, QuietDisassembly::new);
    PairAbility.register(registrar, "stealth", "crafting", AbilitySlot.THIRD, StolenPattern::new);
    PairAbility.register(registrar, "stealth", "discovery", AbilitySlot.SECOND, RelicPilfer::new);
    PairAbility.register(registrar, "stealth", "brewing", AbilitySlot.FIRST, CoatedAmbush::new);
    PairAbility.register(registrar, "stealth", "enchanting", AbilitySlot.FIRST, LiftedEnchant::new);
    PairAbility.register(registrar, "stealth", "kinetics", AbilitySlot.SECOND, PinnedPockets::new);
    PairAbility.register(registrar, "stealth", "rift", AbilitySlot.THIRD, QuietSpoils::new);
    PairAbility.register(registrar, "stealth", "tragoul", AbilitySlot.FIRST, SilentHarvest::new);
    PairAbility.register(registrar, "stealth", "unarmed", AbilitySlot.FIRST, SilentChokehold::new);
    PairAbility.register(registrar, "stealth", "agility", AbilitySlot.SECOND, RunningSnatch::new);
    PairAbility.register(registrar, "stealth", "golemancy", AbilitySlot.SECOND, OverflowSnatch::new);
    PairAbility.register(registrar, "stealth", "nether", AbilitySlot.SECOND, LavaSnatch::new);
    PairAbility.register(registrar, "stealth", "enchanting", AbilitySlot.THIRD, EnchantedSnatch::new);
    PairAbility.register(registrar, "stealth", "crafting", AbilitySlot.SECOND, SnatchAndPack::new);
    PairAbility.register(registrar, "stealth", "excavation", AbilitySlot.THIRD, SoundingSteps::new);
    PairAbility.register(registrar, "stealth", "axes", AbilitySlot.THIRD, QuietWoodcutter::new);
    PairAbility.register(registrar, "stealth", "discovery", AbilitySlot.FIRST, ShadowSurvey::new);
    PairAbility.register(registrar, "stealth", "discovery", AbilitySlot.THIRD, StoneGhost::new);
    PairAbility.register(registrar, "stealth", "swords", AbilitySlot.THIRD, SilentLunge::new);
    PairAbility.register(registrar, "stealth", "blocking", AbilitySlot.THIRD, VanishGuard::new);
    PairAbility.register(registrar, "stealth", "pickaxe", AbilitySlot.FIRST, BurglarsPick::new);
    PairAbility.register(registrar, "stealth", "pickaxe", AbilitySlot.THIRD, HideyHole::new);
    PairAbility.register(registrar, "stealth", "architect", AbilitySlot.SECOND, LiftedTraps::new);
    PairAbility.register(registrar, "stealth", "architect", AbilitySlot.THIRD, SafeHouse::new);
    PairAbility.register(registrar, "stealth", "chronos", AbilitySlot.FIRST, StillShadows::new);
    PairAbility.register(registrar, "stealth", "chronos", AbilitySlot.THIRD, FeltBefore::new);
    PairAbility.register(registrar, "stealth", "kinetics", AbilitySlot.THIRD, GroundedGhost::new);
    PairAbility.register(registrar, "stealth", "ranged", AbilitySlot.THIRD, HuntersSightLine::new);
  }
}
