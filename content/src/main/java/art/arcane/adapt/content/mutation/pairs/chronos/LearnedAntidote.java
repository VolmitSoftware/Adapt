package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.chronos.ChronosEffectStretch;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Brewing, third ability: a harmful effect that already hit you in the last minute is shorter the
 * next time, as Deja Vu dulls a repeated hurt.
 */
public final class LearnedAntidote extends PairAbility<LearnedAntidote.Config> {
  private final Map<UUID, Map<Id, Long>> seen = new ConcurrentHashMap<>();
  private final Set<UUID> shortening = ConcurrentHashMap.newKeySet();

  public LearnedAntidote(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("milk_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shorterByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || e.action() != EntityPotionEffectEvent.Action.ADDED || !(e.entity() instanceof PlayerRef player)
        || e.newEffect() == null || !WatchKit.HARMFUL.contains(e.newEffect().type())
        || shortening.contains(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Map<Id, Long> effects = seen.computeIfAbsent(player.uuid(), (UUID unused) -> new ConcurrentHashMap<>());
    Long last = effects.put(e.newEffect().type(), now);
    if (last != null && now - last <= getConfig().memoryMillis && e.newEffect().durationTicks() > 1) {
      fire(player, null, player.location(), false, e.newEffect());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EffectInstance effect = context(EffectInstance.class);
    if (effect == null || effect.isInfinite()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int shorter = Math.max(1, (int) Math.round(effect.durationTicks() * (1D - byLevel(getConfig().shorterByLevel, use.level()))));
    AdaptApi.scheduler().runEntity(player, () -> {
      EffectInstance current = player.effect(effect.type());
      if (current == null || current.amplifier() != effect.amplifier() || current.durationTicks() <= shorter) {
        return;
      }
      shortening.add(player.uuid());
      try {
        player.removeEffect(effect.type());
        ChronosEffectStretch.restore(player, EffectInstance.of(effect.type(), shorter, effect.amplifier())
            .withAmbient(current.ambient()).withParticles(current.particles()).withIcon(current.icon()));
        ChronosFidelity.layer(player, ChronosFidelity.DOUBLE_LAYER, 1, ChronosFidelity.CHRONO, 6);
        ChronosFidelity.hud(player, HudWidgets.ICON, "antidote:" + effect.type(), 20, FxArgs.builder()
            .id(HudWidgets.ICON_ID, effect.type())
            .flag(HudWidgets.PULSE, true)
            .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
      } finally {
        shortening.remove(player.uuid());
      }
    }, 1L);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    seen.remove(e.player().uuid());
  }

  @ConfigDescription("A harmful effect that already hit you in the last minute is shorter the next time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much shorter a repeated harmful effect is at levels 1, 2 and 3.", impact = "Higher values cut repeated effects shorter.")
    double[] shorterByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "How long an effect is remembered, in milliseconds.", impact = "Higher values remember effects longer.")
    long memoryMillis = 60_000L;
  }
}
