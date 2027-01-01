package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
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
 * Chronos leading Hunter, second ability: your melee hits on a wounded mob, one bleeding a Blood
 * Trail, build Aberrant Touch stacks and root it with fewer of them than usual.
 */
public final class RootedPrey extends PairAbility<RootedPrey.Config> {
  private final TouchStacks stacks = new TouchStacks();

  public RootedPrey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
    requires(ChronosAberrantTouch.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, rootAt(level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.finalDamage() <= 0
        || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef
        || !HunterWounds.isWounded(target.health() - e.finalDamage(), target.maxHealth(), getConfig().woundedShare)
        || getActiveLevel(player) <= 0 || !AuraKit.touches(player)) {
      return;
    }
    int count = stacks.add(player.uuid(), target.uuid(), 1, getConfig().stackResetMillis);
    int needed = rootAt(getActiveLevel(player));
    ChronosFidelity.layer(target, ChronosFidelity.STACK_LAYER, Math.min(count, needed) * 100 / Math.max(1, needed),
        ChronosFidelity.CHRONO, (int) Math.max(1L, getConfig().stackResetMillis / 50L));
    if (count >= needed) {
      ChronosFidelity.hideLayer(target, ChronosFidelity.STACK_LAYER);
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
    ChronosRoot.root(target, getConfig().rootTicks, getConfig().rootAmplifier);
    ChronosAberrantTouch.rootFx(this, target, ChronosBind.ROOTED_PREY, use.player());
    return Outcome.lasting(target, getConfig().rootTicks);
  }

  int rootAt(int level) {
    return Math.max(1, (int) Math.ceil(getConfig().usualStacks * byLevel(getConfig().stackShareByLevel, level)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stacks.forget(e.player().uuid());
  }

  @ConfigDescription("Hits on a wounded mob root it with fewer Aberrant Touch stacks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the usual stacks needed to root a wounded mob at levels 1, 2 and 3.", impact = "Lower values root sooner.")
    double[] stackShareByLevel = {0.75D, 0.6D, 0.5D};
    @ConfigDoc(value = "Stacks Aberrant Touch usually needs to root.", impact = "Match Aberrant Touch's root threshold.")
    int usualStacks = 5;
    @ConfigDoc(value = "Health share at or below which a mob counts as wounded and on your trail.", impact = "Higher values count more mobs as wounded.")
    double woundedShare = 0.5D;
    @ConfigDoc(value = "Milliseconds without a hit before the stacks fade.", impact = "Higher values give more time between hits.")
    long stackResetMillis = 2500L;
    @ConfigDoc(value = "Ticks the root holds.", impact = "Higher values hold the mob longer.")
    int rootTicks = 30;
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values hold the mob firmer.")
    int rootAmplifier = 10;
  }
}
