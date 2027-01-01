package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Kinetics, second ability: spear hits, at any reach, build Aberrant Touch stacks faster than other
 * hits, so a spear can root a target before it reaches you.
 */
public final class LongTouch extends PairAbility<LongTouch.Config> {
  private final TouchStacks stacks = new TouchStacks();

  public LongTouch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
    requires(ChronosAberrantTouch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraStacksByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.finalDamage() <= 0
        || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target)
        || target instanceof PlayerRef || !ItemKinds.isSpear(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || !AuraKit.touches(player)) {
      return;
    }
    int added = 1 + byLevel(getConfig().extraStacksByLevel, getActiveLevel(player));
    int count = stacks.add(player.uuid(), target.uuid(), added, getConfig().stackResetMillis);
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(ChronosFidelity.STACK_LAYER).value(Math.min(count,
          getConfig().rootAtStacks)).tint(ChronosFidelity.CHRONO)
          .forTicks((int) Math.max(1L, getConfig().stackResetMillis / 50L)).onlyFor(player));
    }
    if (count >= getConfig().rootAtStacks) {
      fire(player, target, target.location(), Mutations.farmed(player, target));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || target.isDead()) {
      return Outcome.MISSED;
    }
    stacks.clear(use.player().uuid(), target.uuid());
    ChronosFidelity.hideLayer(target, ChronosFidelity.STACK_LAYER);
    ChronosRoot.root(target, getConfig().rootTicks, getConfig().rootAmplifier);
    ChronosAberrantTouch.rootFx(this, target, ChronosBind.LONG_TOUCH, use.player());
    return Outcome.lasting(target, getConfig().rootTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stacks.forget(e.player().uuid());
  }

  @ConfigDescription("Spear hits build Aberrant Touch stacks faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra stacks each spear hit adds at levels 1, 2 and 3.", impact = "Higher values root sooner.")
    int[] extraStacksByLevel = {1, 1, 2};
    @ConfigDoc(value = "Stacks that root the target, as Aberrant Touch needs.", impact = "Lower values root sooner.")
    int rootAtStacks = 5;
    @ConfigDoc(value = "Milliseconds without a hit before the stacks fade.", impact = "Higher values give more time between hits.")
    long stackResetMillis = 2500L;
    @ConfigDoc(value = "Ticks the root holds.", impact = "Higher values hold the target longer.")
    int rootTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values hold the target firmer.")
    int rootAmplifier = 10;
  }
}
