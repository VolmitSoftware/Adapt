package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;

/**
 * Chronos leading Hunter, third ability: Overtime stretches the buffs your hunter's instincts give you when you are
 * hit, so the Regeneration and Strength from a hit last through the fight.
 */
public final class OvertimeInstinct extends PairAbility<OvertimeInstinct.Config> {
  private static final Set<Id> INSTINCTS = Set.of(Id.minecraft("regeneration"), Id.minecraft("strength"),
      Id.minecraft("speed"), Id.minecraft("resistance"), Id.minecraft("absorption"), Id.minecraft("jump_boost"),
      Id.minecraft("invisibility"), Id.minecraft("luck"));
  private static final ThreadLocal<UUID> STRUCK = new ThreadLocal<>();

  public OvertimeInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
    requires(ChronosOvertime.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void struck(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      STRUCK.set(player.uuid());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void settled(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && player.uuid().equals(STRUCK.get())) {
      STRUCK.remove();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    EntityPotionEffectEvent.Action action = e.action();
    if ((action != EntityPotionEffectEvent.Action.ADDED && action != EntityPotionEffectEvent.Action.CHANGED)
        || !(e.entity() instanceof PlayerRef player) || !player.uuid().equals(STRUCK.get()) || e.newEffect() == null
        || !INSTINCTS.contains(e.newEffect().type()) || e.newEffect().isInfinite() || WatchKit.potionExtension(player) <= 0D) {
      return;
    }
    fire(player, null, player.location(), false, e.newEffect());
  }

  @Override
  public Outcome run(BlockUse use) {
    EffectInstance effect = context(EffectInstance.class);
    PlayerRef player = use.player();
    double extension = WatchKit.potionExtension(player);
    if (effect == null || extension <= 0D) {
      return Outcome.MISSED;
    }
    int bonus = (int) Math.min(getConfig().maxBonusTicks,
        Math.round(effect.durationTicks() * extension * byLevel(getConfig().shareByLevel, use.level())));
    if (bonus <= 0) {
      return Outcome.MISSED;
    }
    int target = effect.durationTicks() + (int) Math.round(effect.durationTicks() * extension) + bonus;
    AdaptApi.scheduler().runEntity(player, () -> {
      EffectInstance current = player.effect(effect.type());
      if (current == null || current.amplifier() != effect.amplifier() || current.durationTicks() >= target) {
        return;
      }
      ChronosEffectStretch.restore(player, EffectInstance.of(effect.type(), target, effect.amplifier())
          .withAmbient(current.ambient()).withParticles(current.particles()).withIcon(current.icon()));
      ChronosOvertime.stretchFx(this, player, false);
      ChronosFidelity.effectRing(player, effect.type(), (target - effect.durationTicks()) / (double) target,
          ChronosFidelity.CHRONO, target);
    }, 2L);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Overtime stretches the buffs Hunter gives you when you are hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Overtime's extension given to Hunter's on hit effects at levels 1, 2 and 3.", impact = "Higher values keep the buffs longer.")
    double[] shareByLevel = {0.75D, 1D, 1.25D};
    @ConfigDoc(value = "Most ticks one effect is lengthened by.", impact = "Higher values allow longer stretches.")
    int maxBonusTicks = 600;
  }
}
