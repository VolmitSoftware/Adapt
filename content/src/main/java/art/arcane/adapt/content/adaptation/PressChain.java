package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Abilities that ride another ability's binding press, in the order their event handlers ran around the owner's on the
 * vanilla gesture: before hooks hear every press, then the first takeover that answers stands in for the owner, else
 * the owner and, when it passes, the first fallback that answers; after hooks hear every press last. Hooks of one kind
 * run in the order they were added. A hook runs only for a player its owner may act for, by the same check as a binding
 * press ({@link BindingRoute#permits}), on the vanilla gesture and the binding alike.
 */
public final class PressChain {
  /** The context a pair's {@code fire} carries when a binding press, not a vanilla event, set it off. */
  public static final Pressed PRESSED = new Pressed();

  private final List<Hook> takeovers = new CopyOnWriteArrayList<>();
  private final List<Hook> before = new CopyOnWriteArrayList<>();
  private final List<Hook> after = new CopyOnWriteArrayList<>();
  private final List<Hook> fallbacks = new CopyOnWriteArrayList<>();

  /** A hook of {@code owner} that answers the press in place of the chain's owner when it returns true. */
  public Subscription takeover(Adaptation<?> owner, Predicate<PlayerRef> hook) {
    return add(takeovers, new Hook(owner, hook));
  }

  public Subscription before(Adaptation<?> owner, Consumer<PlayerRef> hook) {
    return add(before, Hook.hearing(owner, hook));
  }

  public Subscription after(Adaptation<?> owner, Consumer<PlayerRef> hook) {
    return add(after, Hook.hearing(owner, hook));
  }

  /** A hook of {@code owner} offered the press when the takeovers and a chain owner that can pass all passed. */
  public Subscription fallback(Adaptation<?> owner, Predicate<PlayerRef> hook) {
    return add(fallbacks, new Hook(owner, hook));
  }

  private static Subscription add(List<Hook> hooks, Hook hook) {
    hooks.add(hook);
    return () -> hooks.remove(hook);
  }

  /** Runs the press for a chain owner that always answers it; {@code own} runs only when {@code owner} may act. */
  public void run(Adaptation<?> owner, PlayerRef player, Consumer<PlayerRef> own) {
    offer(owner, player, (PlayerRef pressed) -> {
      own.accept(pressed);
      return true;
    });
  }

  /**
   * Runs the press for a chain owner that may pass it on to the fallbacks by returning false; {@code own} runs only when
   * {@code owner} may act, and passes otherwise.
   */
  public void offer(Adaptation<?> owner, PlayerRef player, Predicate<PlayerRef> own) {
    answered(before, player);
    if (!answered(takeovers, player) && !(BindingRoute.permits(player, owner) && own.test(player))) {
      answered(fallbacks, player);
    }
    answered(after, player);
  }

  /** Whether a press reaches the chain for the player: its owner or the owner of one of its hooks may act. */
  public boolean reaches(PlayerRef player, Adaptation<?> owner) {
    if (BindingRoute.permits(player, owner)) {
      return true;
    }
    for (List<Hook> hooks : List.of(before, takeovers, fallbacks, after)) {
      for (Hook hook : hooks) {
        if (BindingRoute.permits(player, hook.owner())) {
          return true;
        }
      }
    }
    return false;
  }

  /** Offers the press to each hook whose owner may act until one answers; hooks that only hear it never answer. */
  private static boolean answered(List<Hook> hooks, PlayerRef player) {
    for (Hook hook : hooks) {
      if (BindingRoute.permits(player, hook.owner()) && hook.action().test(player)) {
        return true;
      }
    }
    return false;
  }

  private record Hook(Adaptation<?> owner, Predicate<PlayerRef> action) {
    static Hook hearing(Adaptation<?> owner, Consumer<PlayerRef> hook) {
      return new Hook(owner, (PlayerRef player) -> {
        hook.accept(player);
        return false;
      });
    }
  }

  public static final class Pressed {
    private Pressed() {
    }
  }
}
