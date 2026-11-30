package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairStateCleanup;
import art.arcane.adapt.content.mutation.signature.ShieldbearersPack;

/** The abilities of the mutations Blocking leads. */
public final class BlockingPairs {
  private BlockingPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new PairStateCleanup(ShieldAbility.Guard::forget, ShieldAbility.Guard::clear));
    PairAbility.register(registrar, "blocking", "taming", AbilitySlot.FIRST, ShieldbearersPack::new);
    PairAbility.register(registrar, "blocking", "seaborne", AbilitySlot.SECOND, InkParry::new);
    PairAbility.register(registrar, "blocking", "nether", AbilitySlot.THIRD, WitheringBash::new);
    PairAbility.register(registrar, "blocking", "unarmed", AbilitySlot.THIRD, PressureCounter::new);
    PairAbility.register(registrar, "blocking", "swords", AbilitySlot.SECOND, InterposedMark::new);
    PairAbility.register(registrar, "blocking", "pickaxe", AbilitySlot.THIRD, SplinterGuard::new);
    PairAbility.register(registrar, "blocking", "tragoul", AbilitySlot.THIRD, FinalParry::new);
    PairAbility.register(registrar, "blocking", "swords", AbilitySlot.FIRST, ParryCut::new);
    PairAbility.register(registrar, "blocking", "swords", AbilitySlot.THIRD, SteadyFlow::new);
    PairAbility.register(registrar, "blocking", "nether", AbilitySlot.FIRST, EmberGuard::new);
    PairAbility.register(registrar, "blocking", "nether", AbilitySlot.SECOND, AshStance::new);
    PairAbility.register(registrar, "blocking", "hunter", AbilitySlot.SECOND, SnareBash::new);
    PairAbility.register(registrar, "blocking", "kinetics", AbilitySlot.SECOND, FallingBash::new);
    PairAbility.register(registrar, "blocking", "axes", AbilitySlot.FIRST, SplittingGuard::new);
    PairAbility.register(registrar, "blocking", "axes", AbilitySlot.SECOND, SplittingBash::new);
    PairAbility.register(registrar, "blocking", "axes", AbilitySlot.THIRD, HeartwoodStance::new);
    PairAbility.register(registrar, "blocking", "excavation", AbilitySlot.SECOND, SandBash::new);
    PairAbility.register(registrar, "blocking", "enchanting", AbilitySlot.THIRD, RuneBash::new);
    PairAbility.register(registrar, "blocking", "unarmed", AbilitySlot.SECOND, BashCombo::new);
    PairAbility.register(registrar, "blocking", "stealth", AbilitySlot.FIRST, HunkeredDown::new);
    PairAbility.register(registrar, "blocking", "stealth", AbilitySlot.SECOND, ParryFade::new);
    PairAbility.register(registrar, "blocking", "stealth", AbilitySlot.THIRD, GhostBoard::new);
    PairAbility.register(registrar, "blocking", "tragoul", AbilitySlot.SECOND, MarrowRim::new);
    PairAbility.register(registrar, "blocking", "crafting", AbilitySlot.FIRST, RivetedGuard::new);
    PairAbility.register(registrar, "blocking", "herbalism", AbilitySlot.SECOND, SapMending::new);
    PairAbility.register(registrar, "blocking", "pickaxe", AbilitySlot.FIRST, CobblePatch::new);
    PairAbility.register(registrar, "blocking", "seaborne", AbilitySlot.THIRD, DrenchedShield::new);
    PairAbility.register(registrar, "blocking", "enchanting", AbilitySlot.SECOND, UnbreakingTemper::new);
    PairAbility.register(registrar, "blocking", "rift", AbilitySlot.THIRD, PearlBulwark::new);
    PairAbility.register(registrar, "blocking", "crafting", AbilitySlot.THIRD, ChainFitter::new);
    PairAbility.register(registrar, "blocking", "brewing", AbilitySlot.THIRD, SharedDraught::new);
    PairAbility.register(registrar, "blocking", "herbalism", AbilitySlot.THIRD, SharedLarder::new);
    PairAbility.register(registrar, "blocking", "rift", AbilitySlot.SECOND, FarInterpose::new);
    PairAbility.register(registrar, "blocking", "golemancy", AbilitySlot.SECOND, ShieldedGolems::new);
    PairAbility.register(registrar, "blocking", "taming", AbilitySlot.SECOND, PetInterpose::new);
    PairAbility.register(registrar, "blocking", "kinetics", AbilitySlot.THIRD, CatchTheFall::new);
    PairAbility.register(registrar, "blocking", "agility", AbilitySlot.THIRD, RushToCover::new);
    PairAbility.register(registrar, "blocking", "brewing", AbilitySlot.SECOND, ParryTonic::new);
    PairAbility.register(registrar, "blocking", "golemancy", AbilitySlot.FIRST, IronCounter::new);
    PairAbility.register(registrar, "blocking", "golemancy", AbilitySlot.THIRD, HammerAndAnvil::new);
    PairAbility.register(registrar, "blocking", "ranged", AbilitySlot.THIRD, ReadTheArc::new);
    PairAbility.register(registrar, "blocking", "tragoul", AbilitySlot.FIRST, LeechingGuard::new);
    PairAbility.register(registrar, "blocking", "chronos", AbilitySlot.SECOND, SlowedParry::new);
    PairAbility.register(registrar, "blocking", "discovery", AbilitySlot.FIRST, KnownFoe::new);
    PairAbility.register(registrar, "blocking", "discovery", AbilitySlot.SECOND, StudiedParry::new);
    PairAbility.register(registrar, "blocking", "discovery", AbilitySlot.THIRD, BedrockStance::new);
    PairAbility.register(registrar, "blocking", "herbalism", AbilitySlot.FIRST, HiveGuard::new);
    PairAbility.register(registrar, "blocking", "rift", AbilitySlot.FIRST, RiftParry::new);
    PairAbility.register(registrar, "blocking", "enchanting", AbilitySlot.FIRST, TurnedEnchant::new);
    PairAbility.register(registrar, "blocking", "taming", AbilitySlot.THIRD, PackCounter::new);
    PairAbility.register(registrar, "blocking", "architect", AbilitySlot.THIRD, RampartCounter::new);
    PairAbility.register(registrar, "blocking", "crafting", AbilitySlot.SECOND, ArrowCatcher::new);
    PairAbility.register(registrar, "blocking", "ranged", AbilitySlot.FIRST, CaughtVolley::new);
    PairAbility.register(registrar, "blocking", "brewing", AbilitySlot.FIRST, SplashCatch::new);
    PairAbility.register(registrar, "blocking", "ranged", AbilitySlot.SECOND, RicochetMirror::new);
    PairAbility.register(registrar, "blocking", "chronos", AbilitySlot.FIRST, HeldVolley::new);
    PairAbility.register(registrar, "blocking", "seaborne", AbilitySlot.FIRST, Breakwater::new);
    PairAbility.register(registrar, "blocking", "kinetics", AbilitySlot.FIRST, SpringShield::new);
    PairAbility.register(registrar, "blocking", "architect", AbilitySlot.FIRST, FieldParapet::new);
    PairAbility.register(registrar, "blocking", "architect", AbilitySlot.SECOND, WallSlam::new);
    PairAbility.register(registrar, "blocking", "chronos", AbilitySlot.THIRD, FamiliarBlows::new);
    PairAbility.register(registrar, "blocking", "unarmed", AbilitySlot.FIRST, CatchAndThrow::new);
    PairAbility.register(registrar, "blocking", "agility", AbilitySlot.FIRST, ShieldHop::new);
    PairAbility.register(registrar, "blocking", "agility", AbilitySlot.SECOND, GuardedStride::new);
    PairAbility.register(registrar, "blocking", "hunter", AbilitySlot.FIRST, GuardedInstinct::new);
    PairAbility.register(registrar, "blocking", "hunter", AbilitySlot.THIRD, HideStance::new);
    PairAbility.register(registrar, "blocking", "excavation", AbilitySlot.FIRST, EarthenRampart::new);
    PairAbility.register(registrar, "blocking", "excavation", AbilitySlot.THIRD, KickedClod::new);
    PairAbility.register(registrar, "blocking", "pickaxe", AbilitySlot.SECOND, BreachBash::new);
  }
}
