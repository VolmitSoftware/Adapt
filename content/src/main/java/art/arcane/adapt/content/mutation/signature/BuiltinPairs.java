package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.viewer.Concealment;
import art.arcane.adapt.content.adaptation.crafting.CraftOutput;
import art.arcane.adapt.content.adaptation.crafting.CrafterHeld;
import art.arcane.adapt.content.adaptation.crafting.HeldItems;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBatches;
import art.arcane.adapt.content.adaptation.kinetics.SpearReach;
import art.arcane.adapt.content.mutation.pairs.ActivityClock;
import art.arcane.adapt.content.mutation.pairs.Burial;
import art.arcane.adapt.content.mutation.pairs.ChunkTickets;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.KillRules;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.ProjectileReturn;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityPairs;
import art.arcane.adapt.content.mutation.pairs.architect.ArchitectPairs;
import art.arcane.adapt.content.mutation.pairs.axes.AxesPairs;
import art.arcane.adapt.content.mutation.pairs.blocking.BlockingPairs;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewingPairs;
import art.arcane.adapt.content.mutation.pairs.chronos.ChronosPairs;
import art.arcane.adapt.content.mutation.pairs.crafting.CraftingPairs;
import art.arcane.adapt.content.mutation.pairs.discovery.DiscoveryPairs;
import art.arcane.adapt.content.mutation.pairs.enchanting.EnchantingPairs;
import art.arcane.adapt.content.mutation.pairs.excavation.ExcavationPairs;
import art.arcane.adapt.content.mutation.pairs.golemancy.GolemancyPairs;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismPairs;
import art.arcane.adapt.content.mutation.pairs.hunter.HunterPairs;
import art.arcane.adapt.content.mutation.pairs.kinetics.KineticsPairs;
import art.arcane.adapt.content.mutation.pairs.nether.NetherPairs;
import art.arcane.adapt.content.mutation.pairs.pickaxe.PickaxePairs;
import art.arcane.adapt.content.mutation.pairs.ranged.RangedPairs;
import art.arcane.adapt.content.mutation.pairs.rift.RiftPairs;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeabornePairs;
import art.arcane.adapt.content.mutation.pairs.stealth.StealthPairs;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsPairs;
import art.arcane.adapt.content.mutation.pairs.taming.TamingPairs;
import art.arcane.adapt.content.mutation.pairs.tragoul.TragoulPairs;
import art.arcane.adapt.content.mutation.pairs.unarmed.UnarmedPairs;

/**
 * The mutation abilities Adapt ships, declared through the registrar as any addon declares its own, one class per
 * lead skill. The English is in the built-in messages; {@link PairMessages} builds the keys.
 */
public final class BuiltinPairs {
  private BuiltinPairs() {
  }

  public static void register(ContentRegistrar registrar) {
    helpers(registrar);
    AgilityPairs.register(registrar);
    ArchitectPairs.register(registrar);
    AxesPairs.register(registrar);
    BlockingPairs.register(registrar);
    BrewingPairs.register(registrar);
    ChronosPairs.register(registrar);
    CraftingPairs.register(registrar);
    DiscoveryPairs.register(registrar);
    EnchantingPairs.register(registrar);
    ExcavationPairs.register(registrar);
    GolemancyPairs.register(registrar);
    HerbalismPairs.register(registrar);
    HunterPairs.register(registrar);
    KineticsPairs.register(registrar);
    NetherPairs.register(registrar);
    PickaxePairs.register(registrar);
    RangedPairs.register(registrar);
    RiftPairs.register(registrar);
    SeabornePairs.register(registrar);
    StealthPairs.register(registrar);
    SwordsPairs.register(registrar);
    TamingPairs.register(registrar);
    TragoulPairs.register(registrar);
    UnarmedPairs.register(registrar);
  }

  private static void helpers(ContentRegistrar registrar) {
    CombatTag.register(registrar);
    KillRules.register(registrar);
    ActivityClock.register(registrar);
    MutationStore.register(registrar);
    ChunkTickets.register(registrar);
    TemporaryTerrain.register(registrar);
    Burial.register(registrar);
    Roots.register(registrar);
    NetherBurn.register(registrar);
    MobGoals.register(registrar);
    Concealment.register(registrar);
    FallGuard.register(registrar);
    MaceSmash.register(registrar);
    SpearReach.register(registrar);
    ProjectileReturn.register(registrar);
    CraftOutput.register(registrar);
    CrafterHeld.register(registrar);
    HeldItems.register(registrar);
    ExcavationBatches.register(registrar);
  }
}
