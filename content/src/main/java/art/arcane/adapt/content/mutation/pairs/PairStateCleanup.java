package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Empties a pair helper's shared state: a player's entries when the player leaves, and everything when Adapt stops,
 * so a reload starts clean. Register one per helper with {@code registrar.listener}.
 */
public final class PairStateCleanup {
  private final Consumer<UUID> forget;
  private final Runnable clear;

  public PairStateCleanup(Consumer<UUID> forget, Runnable clear) {
    this.forget = forget;
    this.clear = clear;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget.accept(e.player().uuid());
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    clear.run();
  }
}
