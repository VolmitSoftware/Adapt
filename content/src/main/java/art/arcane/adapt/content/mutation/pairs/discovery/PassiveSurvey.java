package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * An ability that keeps showing what it finds on a slow pulse, such as outlines or a direction. The pulse shows its
 * finds quietly; the ability fires, with the pair's cue and cooldown, only when the finds change to something new.
 *
 * @param <C> the ability's config
 */
public abstract class PassiveSurvey<C extends PairAbility.Config> extends PairAbility<C> {
  private final Map<UUID, String> lastFinds = playerState();

  protected PassiveSurvey(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  /** Shows what the player finds now at {@code level}; a key naming the finds, or null when there are none. */
  protected abstract @Nullable String show(PlayerRef player, int level);

  /** One pulse for the player, on their thread. */
  protected final void survey(PlayerRef player) {
    int level = getActiveLevel(player);
    String finds = level <= 0 || !usable() ? null : show(player, level);
    if (finds == null) {
      lastFinds.remove(player.uuid());
      return;
    }
    if (!finds.equals(lastFinds.put(player.uuid(), finds))) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void forget(PlayerQuitEvent e) {
    lastFinds.remove(e.player().uuid());
  }

  /** A new find: the pulse already showed it, the run only lands the cue. */
  @Override
  public final Outcome run(BlockUse use) {
    return Outcome.INSTANT;
  }
}
