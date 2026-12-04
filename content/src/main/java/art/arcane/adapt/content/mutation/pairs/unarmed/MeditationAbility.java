package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An ability that works while the player Meditates, once a second. The first working second fires the ability, which
 * opens a window of {@link Config#windowTicks}; the seconds inside it work quietly, so the pair's cue plays once per
 * window and not every second.
 *
 * @param <C> the ability's config
 */
public abstract class MeditationAbility<C extends MeditationAbility.Config> extends PairAbility<C> {
  private final Map<UUID, Long> windows = new ConcurrentHashMap<>();

  protected MeditationAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation.ID);
    setInterval(1000);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> second(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    windows.remove(e.player().uuid());
  }

  /** One second of the player's time: works when meditating, quietly inside an open window. */
  void second(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !meditates(player)) {
      idle(player);
      return;
    }
    Long until = windows.get(player.uuid());
    if (until != null && System.currentTimeMillis() < until) {
      pulse(player, level);
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!pulse(player, use.level())) {
      return Outcome.MISSED;
    }
    int ticks = Math.max(20, getConfig().windowTicks);
    windows.put(player.uuid(), System.currentTimeMillis() + (ticks * 50L));
    return Outcome.lasting(player, ticks);
  }

  /** Whether the player meditates the way this ability needs; Meditation's own session by default. */
  protected boolean meditates(PlayerRef player) {
    return UnarmedKit.meditating(player);
  }

  /** One second of the effect at {@code level}; true when it did something. */
  protected abstract boolean pulse(PlayerRef player, int level);

  /** A second in which the player does not meditate. */
  protected void idle(PlayerRef player) {
  }

  /** Every meditation ability's config. */
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks one firing keeps the effect working before it fires again.", impact = "Higher values play the cue less often; it never goes below 20.")
    int windowTicks = 100;
  }
}
