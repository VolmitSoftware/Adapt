package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Brewing, first ability: the clock gesture takes your beneficial potion effects off you with
 * their time left, and the next gesture, or the end of the longest pause, gives them back exactly as they were.
 */
public final class PausedPotions extends Signature<PausedPotions.Config> {
  private static final Rgb PAUSED_GREY = new Rgb(140, 140, 140);
  private Subscription triggerHook = Subscription.NONE;
  private final Map<UUID, Paused> paused = new ConcurrentHashMap<>();

  public PausedPotions(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(pauseMillis(level), 0), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Override
  protected void onRuntimeActivated() {
    triggerHook = ChronosRewind.PRESSES.takeover(this, this::triggered);
  }

  @Override
  public void unregister() {
    triggerHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    if (!SignatureKit.clockSwap(e)) {
      return;
    }
    PlayerRef player = e.player();
    Paused held = paused.get(player.uuid());
    if (held != null) {
      resume(player, held);
      e.setCancelled(true);
      return;
    }
    if (getActiveLevel(player) > 0 && fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  private boolean triggered(PlayerRef player) {
    Paused held = paused.get(player.uuid());
    if (held != null) {
      resume(player, held);
      return true;
    }
    return getActiveLevel(player) > 0 && fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Paused held = paused.get(e.player().uuid());
    if (held != null) {
      resume(e.player(), held);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Paused held = paused.remove(e.player().uuid());
    if (held != null) {
      for (EffectInstance effect : held.effects()) {
        ChronosFidelity.endHud(e.player(), HudWidgets.ICON, iconKey(effect));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<EffectInstance> held = new ArrayList<>();
    for (EffectInstance effect : List.copyOf(player.effects())) {
      if (pausable(effect)) {
        held.add(effect);
      }
    }
    if (held.isEmpty()) {
      return Outcome.MISSED;
    }
    for (EffectInstance effect : held) {
      player.removeEffect(effect.type());
    }
    Paused pause = new Paused(List.copyOf(held));
    paused.put(player.uuid(), pause);
    int ticks = (int) Math.max(1L, pauseMillis(use.level()) / 50L);
    AdaptApi.scheduler().runEntity(player, () -> resume(player, pause), ticks);
    for (EffectInstance effect : held) {
      int seconds = effect.durationTicks() / 20;
      ChronosFidelity.hud(player, HudWidgets.ICON, iconKey(effect), ticks, FxArgs.builder()
          .id(HudWidgets.ICON_ID, effect.type())
          .flag(HudWidgets.FROZEN, true)
          .color(HudWidgets.COLOR, PAUSED_GREY)
          .text(HudWidgets.LABEL, (seconds / 60) + ":" + String.format("%02d", seconds % 60)));
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(ChronosCues.PAUSED_POTIONS), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.particle(Particles.ENCHANT, 18, 0.4D, 0.6D, 0.4D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  private void resume(PlayerRef player, Paused pause) {
    if (!paused.remove(player.uuid(), pause)) {
      return;
    }
    for (EffectInstance effect : pause.effects()) {
      ChronosEffectStretch.restore(player, effect);
      ChronosFidelity.endHud(player, HudWidgets.ICON, iconKey(effect));
    }
    if (player.isOnline()) {
      ChronosSoundFX.playRewindFinish(this, player);
    }
  }

  private static String iconKey(EffectInstance effect) {
    return "paused:" + effect.type();
  }

  private boolean pausable(EffectInstance effect) {
    return !effect.isInfinite() && !effect.ambient() && effect.durationTicks() >= getConfig().minimumDurationTicks
        && ChronosOvertime.BENEFICIAL.contains(effect.type());
  }

  long pauseMillis(int level) {
    return (long) (PairAbility.scaled(level, getMaxLevel(), getConfig().pauseSecondsAtFirstLevel,
        getConfig().pauseSecondsAtTopLevel) * 1000D);
  }

  /** One pause; compared by identity, so a finished pause's timer never ends a newer one. */
  private static final class Paused {
    private final List<EffectInstance> effects;

    private Paused(List<EffectInstance> effects) {
      this.effects = effects;
    }

    private List<EffectInstance> effects() {
      return effects;
    }
  }

  @ConfigDescription("Hold your beneficial potion effects aside and give them back later with the time they had left.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Cooldown after the ability fires, in milliseconds.", impact = "Higher values make it fire less often.")
    long cooldownMillis = 45_000L;
    @ConfigDoc(value = "Longest pause at level 1, in seconds.", impact = "Higher values hold effects aside longer.")
    double pauseSecondsAtFirstLevel = 20;
    @ConfigDoc(value = "Longest pause at the top level, in seconds.", impact = "Higher values hold effects aside longer.")
    double pauseSecondsAtTopLevel = 60;
    @ConfigDoc(value = "Shortest effect that can be paused, in ticks.", impact = "Higher values leave short effects running.")
    int minimumDurationTicks = 100;
  }
}
