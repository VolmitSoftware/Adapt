package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Shield raises timed on the client: where bindings reach the server, a press of the guard binding records the raise
 * the moment the client sends it, and parry windows gain {@link #LATENCY_SLACK_MILLIS} for the trip. Listeners are
 * held weakly, so a reloaded ability drops out with its old instance.
 */
public final class GuardRaise {
  public static final long LATENCY_SLACK_MILLIS = 150L;
  private static final Map<Consumer<PlayerRef>, WeakReference<Adaptation<?>>> LISTENERS = new WeakHashMap<>();
  private static Subscription keys = Subscription.NONE;
  private static BindingPort heard = BindingPort.NONE;

  private GuardRaise() {
  }

  /**
   * Calls {@code raise} for each guard press by a player {@code owner} may act for, while the caller keeps a reference
   * to it.
   */
  public static synchronized void listen(Adaptation<?> owner, Consumer<PlayerRef> raise) {
    LISTENERS.putIfAbsent(raise, new WeakReference<>(owner));
    BindingPort port = BindingPort.current();
    if (keys == Subscription.NONE || heard != port) {
      keys.cancel();
      heard = port;
      keys = BindingRoute.edges(BlockingDeclarations.GUARD, (PlayerRef player) -> !permitted(player).isEmpty(),
          (PlayerRef player, KeyEdge edge) -> {
            if (edge == KeyEdge.PRESS) {
              for (Consumer<PlayerRef> listener : permitted(player)) {
                listener.accept(player);
              }
            }
          });
    }
  }

  private static List<Consumer<PlayerRef>> permitted(PlayerRef player) {
    List<Map.Entry<Consumer<PlayerRef>, WeakReference<Adaptation<?>>>> listeners;
    synchronized (GuardRaise.class) {
      listeners = new ArrayList<>(LISTENERS.entrySet());
    }
    List<Consumer<PlayerRef>> permitted = new ArrayList<>(listeners.size());
    for (Map.Entry<Consumer<PlayerRef>, WeakReference<Adaptation<?>>> listener : listeners) {
      Adaptation<?> owner = listener.getValue().get();
      if (owner != null && BindingRoute.permits(player, owner)) {
        permitted.add(listener.getKey());
      }
    }
    return permitted;
  }

  /** The extra parry window for the press to reach the server; 0 where raises are timed by the server. */
  public static long slack() {
    return BindingPort.current().available() ? LATENCY_SLACK_MILLIS : 0L;
  }
}
