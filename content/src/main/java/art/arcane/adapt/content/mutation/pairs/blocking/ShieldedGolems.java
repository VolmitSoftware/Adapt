package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Optional;

/** Blocking leading Golemancy, second ability: part of the damage your bound golems take near you lands on your raised shield. */
public final class ShieldedGolems extends PairAbility<ShieldedGolems.Config> {
  public ShieldedGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef || e.damage() <= 0D) {
      return;
    }
    Optional<GolemHandle> golem = GolemancyRuntime.handle(victim);
    PlayerRef owner = golem.isEmpty() ? null : AdaptApi.platform().host().player(golem.get().owner());
    if (owner != null && guards(owner, victim)) {
      fire(owner, victim, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    LivingRef victim = use.target();
    PlayerRef guard = use.player();
    if (e == null || victim == null || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double taken = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    e.setDamage(e.damage() - taken);
    ShieldAbility.Guard.takeOnShield(this, guard, taken);
    Loc to = victim.location().add(0, 1D, 0);
    GuardFx.cue(this, guard.eyeLocation(), BlockingDeclarations.CUE_INTERPOSE, FxArgs.builder().vector("to", to.position()).build(),
        FxPriority.COMBAT, guard, (FxEmitter emitter) -> {
          GearRigs.streak(this, guard.eyeLocation(), to.position(), GearRigs.ROD, 0.12D, 8, FxKind.AESTHETIC, guard, GearRigs.FALLBACK);
          emitter.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 1.2F);
        });
    return Outcome.INSTANT;
  }

  private boolean guards(PlayerRef guard, LivingRef victim) {
    int level = getActiveLevel(guard);
    double range = byLevel(getConfig().rangeByLevel, level);
    return level > 0 && guard.isOnline() && guard.isBlocking() && BlockingShields.held(this, guard) && guard.location().sameWorld(victim.location())
        && guard.location().distanceSquared(victim.location()) <= range * range;
  }

  @ConfigDescription("Part of the damage your bound golems take near you lands on your raised shield instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a golem hit your shield takes at levels 1, 2 and 3.", impact = "Higher values take more of the hit on your shield.")
    double[] shareByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Blocks from you a golem is covered at levels 1, 2 and 3.", impact = "Higher values cover from farther away.")
    double[] rangeByLevel = {6D, 8D, 10D};
  }
}
