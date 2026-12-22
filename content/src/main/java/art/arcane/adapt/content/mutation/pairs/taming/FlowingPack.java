package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Taming leading Swords, second ability: your Blade Flow stacks also speed your nearby pets' attacks; each stack makes
 * their bites hit harder.
 */
public final class FlowingPack extends PairAbility<FlowingPack.Config> {
  private static final int RIBBON_TICKS = 40;
  public FlowingPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
    requires(TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().stackShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    double radius = byLevel(getConfig().radiusByLevel, getActiveLevel(owner));
    if (pet.location().sameWorld(owner.location()) && pet.location().distanceSquared(owner.location()) <= radius * radius) {
      fire(owner, null, pet.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    TempestFlow tempest = PairAbility.owned(TempestFlow.ID, TempestFlow.class);
    int stacks = tempest == null || !tempest.isEnabled() ? 0 : tempest.flow.stacks(use.player().uuid(), System.currentTimeMillis());
    if (e == null || stacks <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + (stacks * byLevel(getConfig().stackShareByLevel, use.level()) * getConfig().bonusPerStack)));
    GuardFx.layer(e.damager(), LayerSpec.of(TamingDeclarations.LAYER_RIBBON).value(stacks).forTicks(RIBBON_TICKS));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your Blade Flow stacks make your nearby pets' bites hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around you in which pets share your flow at levels 1, 2 and 3, in blocks.", impact = "Higher values reach farther pets.")
    double[] radiusByLevel = {12D, 18D, 24D};
    @ConfigDoc(value = "Share of your stacks the pets get at levels 1, 2 and 3.", impact = "Higher values give pets more of your flow.")
    double[] stackShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Extra bite damage per shared stack. 0.06 is 6%.", impact = "Higher values make the flow stronger.")
    double bonusPerStack = 0.06D;
  }
}
