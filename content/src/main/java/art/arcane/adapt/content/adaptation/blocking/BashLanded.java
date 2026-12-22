package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * A shield bash that just landed on a creature: Bulwark Bash at the MONITOR stage of the hit that carried it, or Tempered
 * Aegis's sprint-jump slam after its damage. Each bash is posted once, for its primary target only.
 */
public record BashLanded(PlayerRef striker, LivingRef target, Source source) {
  private static final List<Consumer<BashLanded>> LISTENERS = new CopyOnWriteArrayList<>();

  /** Which bash landed. */
  public enum Source {
    BULWARK_BASH, TEMPERED_AEGIS
  }

  /** Tells every listener, on the caller's thread, that {@code striker}'s bash landed on {@code target}. */
  public static void post(PlayerRef striker, LivingRef target, BashLanded.Source source) {
    BashLanded bash = new BashLanded(striker, target, source);
    for (Consumer<BashLanded> listener : LISTENERS) {
      try {
        listener.accept(bash);
      } catch (RuntimeException error) {
        AdaptApi.log().error("A bash listener failed", error);
      }
    }
  }

  /** Hears every landed bash until the subscription is cancelled. */
  public static Subscription listen(Consumer<BashLanded> listener) {
    LISTENERS.add(listener);
    return () -> LISTENERS.remove(listener);
  }
}
