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
    PairAbility.register(registrar, "blocking", "seaborne", AbilitySlot.SECOND, SpindriftParry::new);
    PairAbility.register(registrar, "blocking", "nether", AbilitySlot.THIRD, WitheringParry::new);
    PairAbility.register(registrar, "blocking", "unarmed", AbilitySlot.THIRD, PressureCounter::new);
    PairAbility.register(registrar, "blocking", "swords", AbilitySlot.SECOND, InterposedMark::new);
    PairAbility.register(registrar, "blocking", "pickaxe", AbilitySlot.THIRD, WorkingGuard::new);
    PairAbility.register(registrar, "blocking", "tragoul", AbilitySlot.THIRD, FinalParry::new);
    PairAbility.register(registrar, "blocking", "swords", AbilitySlot.FIRST, ParryCut::new);
    PairAbility.register(registrar, "blocking", "swords", AbilitySlot.THIRD, SteadyFlow::new);
    PairAbility.register(registrar, "blocking", "nether", AbilitySlot.FIRST, EmberGuard::new);
    PairAbility.register(registrar, "blocking", "nether", AbilitySlot.SECOND, InfernalBash::new);
    PairAbility.register(registrar, "blocking", "hunter", AbilitySlot.SECOND, SnareBash::new);
    PairAbility.register(registrar, "blocking", "kinetics", AbilitySlot.SECOND, PrimedSmash::new);
    PairAbility.register(registrar, "blocking", "axes", AbilitySlot.FIRST, SplittingGuard::new);
    PairAbility.register(registrar, "blocking", "axes", AbilitySlot.SECOND, FellingBash::new);
    PairAbility.register(registrar, "blocking", "axes", AbilitySlot.THIRD, Heartwood::new);
    PairAbility.register(registrar, "blocking", "excavation", AbilitySlot.SECOND, TurfRam::new);
    PairAbility.register(registrar, "blocking", "enchanting", AbilitySlot.THIRD, UnweavingBash::new);
    PairAbility.register(registrar, "blocking", "unarmed", AbilitySlot.SECOND, BashCombo::new);
    PairAbility.register(registrar, "blocking", "stealth", AbilitySlot.FIRST, HunkeredDown::new);
    PairAbility.register(registrar, "blocking", "stealth", AbilitySlot.SECOND, ParryFade::new);
    PairAbility.register(registrar, "blocking", "stealth", AbilitySlot.THIRD, GhostBoard::new);
    PairAbility.register(registrar, "blocking", "tragoul", AbilitySlot.SECOND, MarrowRim::new);
    PairAbility.register(registrar, "blocking", "crafting", AbilitySlot.FIRST, Shieldwright::new);
    PairAbility.register(registrar, "blocking", "herbalism", AbilitySlot.SECOND, BrambleBash::new);
    PairAbility.register(registrar, "blocking", "pickaxe", AbilitySlot.FIRST, RubbleGuard::new);
    PairAbility.register(registrar, "blocking", "seaborne", AbilitySlot.THIRD, TidalBash::new);
    PairAbility.register(registrar, "blocking", "enchanting", AbilitySlot.SECOND, RunicRiposte::new);
    PairAbility.register(registrar, "blocking", "rift", AbilitySlot.THIRD, Interdiction::new);
    PairAbility.register(registrar, "blocking", "crafting", AbilitySlot.THIRD, FieldPavise::new);
    PairAbility.register(registrar, "blocking", "brewing", AbilitySlot.THIRD, AntidoteRim::new);
    PairAbility.register(registrar, "blocking", "herbalism", AbilitySlot.THIRD, SpidersParlour::new);
    PairAbility.register(registrar, "blocking", "rift", AbilitySlot.SECOND, DisplacerBash::new);
    PairAbility.register(registrar, "blocking", "golemancy", AbilitySlot.SECOND, BulwarkGolem::new);
    PairAbility.register(registrar, "blocking", "taming", AbilitySlot.SECOND, PetInterpose::new);
    PairAbility.register(registrar, "blocking", "kinetics", AbilitySlot.THIRD, MomentumBash::new);
    PairAbility.register(registrar, "blocking", "agility", AbilitySlot.THIRD, Linebreaker::new);
    PairAbility.register(registrar, "blocking", "brewing", AbilitySlot.SECOND, TinctureBash::new);
    PairAbility.register(registrar, "blocking", "golemancy", AbilitySlot.FIRST, IronCounter::new);
    PairAbility.register(registrar, "blocking", "golemancy", AbilitySlot.THIRD, AnvilThrow::new);
    PairAbility.register(registrar, "blocking", "ranged", AbilitySlot.THIRD, BorrowedQuiver::new);
    PairAbility.register(registrar, "blocking", "tragoul", AbilitySlot.FIRST, LeechingGuard::new);
    PairAbility.register(registrar, "blocking", "chronos", AbilitySlot.SECOND, StoppedClock::new);
    PairAbility.register(registrar, "blocking", "discovery", AbilitySlot.FIRST, WeakPoint::new);
    PairAbility.register(registrar, "blocking", "discovery", AbilitySlot.SECOND, Foresight::new);
    PairAbility.register(registrar, "blocking", "discovery", AbilitySlot.THIRD, SpentLore::new);
    PairAbility.register(registrar, "blocking", "herbalism", AbilitySlot.FIRST, HiveGuard::new);
    PairAbility.register(registrar, "blocking", "rift", AbilitySlot.FIRST, RiftParry::new);
    PairAbility.register(registrar, "blocking", "enchanting", AbilitySlot.FIRST, ArcaneAegis::new);
    PairAbility.register(registrar, "blocking", "taming", AbilitySlot.THIRD, PackCounter::new);
    PairAbility.register(registrar, "blocking", "architect", AbilitySlot.THIRD, WardenOfWorks::new);
    PairAbility.register(registrar, "blocking", "crafting", AbilitySlot.SECOND, FieldSalvage::new);
    PairAbility.register(registrar, "blocking", "ranged", AbilitySlot.FIRST, PaviseDraw::new);
    PairAbility.register(registrar, "blocking", "brewing", AbilitySlot.FIRST, GuardedSip::new);
    PairAbility.register(registrar, "blocking", "ranged", AbilitySlot.SECOND, RicochetMirror::new);
    PairAbility.register(registrar, "blocking", "chronos", AbilitySlot.FIRST, HeldVolley::new);
    PairAbility.register(registrar, "blocking", "seaborne", AbilitySlot.FIRST, Breakwater::new);
    PairAbility.register(registrar, "blocking", "kinetics", AbilitySlot.FIRST, Recoil::new);
    PairAbility.register(registrar, "blocking", "architect", AbilitySlot.FIRST, Redoubt::new);
    PairAbility.register(registrar, "blocking", "architect", AbilitySlot.SECOND, MortarBash::new);
    PairAbility.register(registrar, "blocking", "chronos", AbilitySlot.THIRD, Hindsight::new);
    PairAbility.register(registrar, "blocking", "unarmed", AbilitySlot.FIRST, CatchAndThrow::new);
    PairAbility.register(registrar, "blocking", "agility", AbilitySlot.FIRST, Overvault::new);
    PairAbility.register(registrar, "blocking", "agility", AbilitySlot.SECOND, GuardedStride::new);
    PairAbility.register(registrar, "blocking", "hunter", AbilitySlot.FIRST, GuardedInstinct::new);
    PairAbility.register(registrar, "blocking", "hunter", AbilitySlot.THIRD, QuarryMark::new);
    PairAbility.register(registrar, "blocking", "excavation", AbilitySlot.FIRST, GroundSwell::new);
    PairAbility.register(registrar, "blocking", "excavation", AbilitySlot.THIRD, Mudslide::new);
    PairAbility.register(registrar, "blocking", "pickaxe", AbilitySlot.SECOND, CeilingDebt::new);
  }
}
