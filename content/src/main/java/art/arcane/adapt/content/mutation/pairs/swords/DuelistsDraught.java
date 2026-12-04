package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Brewing, second ability: while Duelist's Focus holds, the beneficial potion effects on you stop
 * running down, for a limited time each duel.
 */
public final class DuelistsDraught extends PairAbility<DuelistsDraught.Config> {
  private static final int FREEZE_SLACK_TICKS = 5;
  private final Map<UUID, Hold> holds = new ConcurrentHashMap<>();

  public DuelistsDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    requires(SwordsDuelistsFocus.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    if (e.damager() instanceof PlayerRef attacker && e.entity() instanceof LivingRef) {
      tryHold(attacker);
    }
    if (e.entity() instanceof PlayerRef victim) {
      tryHold(victim);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    holds.remove(e.player().uuid());
  }

  private void tryHold(PlayerRef player) {
    if (holds.containsKey(player.uuid()) || getActiveLevel(player) <= 0
        || !SwordsKit.isSword(player.inventory().mainHand()) || !SwordsKit.inDuel(player)) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : List.copyOf(player.effects())) {
      if (holdable(effect)) {
        effects.add(effect);
      }
    }
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    long budget = byLevel(getConfig().holdMillisByLevel, use.level());
    Hold hold = new Hold(List.copyOf(effects), System.currentTimeMillis() + budget);
    if (holds.putIfAbsent(player.uuid(), hold) != null) {
      return Outcome.MISSED;
    }
    freeze(player, hold);
    AdaptApi.scheduler().runEntity(player, () -> keep(player, hold), getConfig().checkTicks);
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.DUELISTS_DRAUGHT), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter emitter) -> emitter.particle(Particles.WITCH, 8, 0.3D, 0.6D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  /**
   * Gives each held effect back at the time it had when the duel began while the duel and the hold's time last; once
   * the duel ends the hold is dropped so the next duel starts a new one, and once only the time runs out it waits.
   */
  private void keep(PlayerRef player, Hold hold) {
    if (holds.get(player.uuid()) != hold) {
      return;
    }
    if (!player.isOnline() || player.isDead() || getActiveLevel(player) <= 0 || !SwordsKit.inDuel(player)) {
      holds.remove(player.uuid(), hold);
      ClientStatePort.current().freezeEffectTimers(player, 0);
      return;
    }
    freeze(player, hold);
    if (System.currentTimeMillis() < hold.until()) {
      for (EffectInstance effect : hold.effects()) {
        EffectInstance now = player.effect(effect.type());
        if (now != null && now.amplifier() == effect.amplifier() && !now.isInfinite()
            && now.durationTicks() < effect.durationTicks()) {
          ChronosEffectStretch.restore(player, effect);
        }
      }
    }
    AdaptApi.scheduler().runEntity(player, () -> keep(player, hold), getConfig().checkTicks);
  }

  /**
   * Freezes the effect list on the client, and the timers with it, while the hold has time left and every effect on the
   * player is one the hold keeps; a harmful effect or the end of the hold lets them run again.
   */
  private void freeze(PlayerRef player, Hold hold) {
    ClientStatePort client = ClientStatePort.current();
    if (!client.renders(player)) {
      return;
    }
    long left = hold.until() - System.currentTimeMillis();
    boolean clean = left > 0L;
    for (EffectInstance effect : player.effects()) {
      if (!effect.isInfinite() && !ChronosOvertime.BENEFICIAL.contains(effect.type())) {
        clean = false;
        break;
      }
    }
    client.freezeEffectTimers(player, clean ? (int) Math.min(left / 50L, getConfig().checkTicks + FREEZE_SLACK_TICKS) : 0);
  }

  private boolean holdable(EffectInstance effect) {
    return !effect.isInfinite() && !effect.ambient() && effect.durationTicks() > getConfig().checkTicks
        && ChronosOvertime.BENEFICIAL.contains(effect.type());
  }

  private record Hold(List<EffectInstance> effects, long until) {
  }

  @ConfigDescription("While Duelist's Focus holds, your beneficial potion effects stop running down.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most time potion effects are held in one duel, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep potions frozen through longer duels.")
    long[] holdMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Ticks between the checks that give held effects their time back.", impact = "Lower values hold the time more exactly and cost a little more.")
    int checkTicks = 20;
  }
}
