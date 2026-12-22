package art.arcane.adapt.content.input;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.client.AdaptClientApi;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.KeyListener;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Routes an ability activation between its vanilla gesture and its declared binding. While a binding shares its
 * vanilla action's key, or the player's client reports no bindings, the vanilla handler activates the ability exactly
 * as on Bukkit, sneaking and trigger items included. Bound to a key of its own, a plain press activates it and the
 * vanilla gesture no longer does. Binding actions run on the player's entity thread.
 *
 * <p>Every key edge a player sends reaches content only through here, and only for an ability that player may use now:
 * its adaptation learned and enabled, or its mutation slot learned, in a world and with the permissions its active
 * level allows. A press from a client is never trusted on its own.
 */
public final class BindingRoute {
  private static final Map<Id, Map<Id, Predicate<PlayerRef>>> CLAIMS = new ConcurrentHashMap<>();

  private BindingRoute() {
  }

  /**
   * Lets {@code owner} take presses of {@code binding} on its own key while {@code when} holds for the player:
   * {@code action} runs on the player's entity thread and the binding's default listeners skip that press.
   * {@code owner} replaces its earlier claim on the binding; cancelling the subscription drops it.
   */
  public static Subscription claim(Binding binding, Id owner, Predicate<PlayerRef> when, Consumer<PlayerRef> action) {
    CLAIMS.computeIfAbsent(binding.id(), (Id id) -> new ConcurrentHashMap<>()).put(owner, when);
    BindingPort port = BindingPort.current();
    Subscription keys = !port.available() ? Subscription.NONE
        : port.onKey(binding, (PlayerRef player, KeyEdge edge) -> {
          if (fires(edge, port.following(player, binding))) {
            AdaptApi.scheduler().runEntity(player, () -> {
              if (when.test(player)) {
                action.accept(player);
              }
            });
          }
        });
    return () -> {
      keys.cancel();
      Map<Id, Predicate<PlayerRef>> claims = CLAIMS.get(binding.id());
      if (claims != null) {
        claims.remove(owner, when);
      }
    };
  }

  /** Whether a claim takes the player's press of {@code binding} away from its default listeners now. */
  public static boolean claimed(PlayerRef player, Binding binding) {
    Map<Id, Predicate<PlayerRef>> claims = CLAIMS.get(binding.id());
    if (claims == null) {
      return false;
    }
    for (Predicate<PlayerRef> when : claims.values()) {
      if (when.test(player)) {
        return true;
      }
    }
    return false;
  }

  /** Whether bindings reach this server, so each ability's binding stands in for its choice of vanilla gestures. */
  public static boolean bound() {
    return BindingPort.current().available();
  }

  /**
   * {@code preferences} without {@code inputs} where bindings reach the server: preferences that only pick which
   * vanilla gesture activates an ability mean nothing once its binding does.
   */
  public static List<PlayerPreference<?>> preferences(List<PlayerPreference<?>> preferences,
                                                      PlayerPreference<?>... inputs) {
    return preferences(bound(), preferences, List.of(inputs));
  }

  static List<PlayerPreference<?>> preferences(boolean bound, List<PlayerPreference<?>> preferences,
                                               List<PlayerPreference<?>> inputs) {
    if (!bound) {
      return preferences;
    }
    List<PlayerPreference<?>> shown = new ArrayList<>(preferences);
    shown.removeAll(inputs);
    return List.copyOf(shown);
  }

  /**
   * A gesture choice {@link #preferences} hides: the player's value without bindings, its default where its binding
   * stands in, so a choice saved before cannot change the one gesture that remains.
   */
  public static <E extends Enum<E>> E input(Adaptation<?> owner, PlayerRef player, PlayerPreference<E> preference) {
    return bound() ? preference.defaultValue() : owner.preference(player, preference);
  }

  /** {@link #input} for an on/off gesture choice. */
  public static boolean inputOn(Adaptation<?> owner, PlayerRef player,
                                PlayerPreference<CommonPreferences.Toggle> preference) {
    return input(owner, player, preference) == CommonPreferences.Toggle.ON;
  }

  /** Whether the player's binding presses reach the server. */
  public static boolean keyed(PlayerRef player) {
    return BindingPort.current().available() && AdaptClientApi.renders(player, ClientFeature.BINDINGS);
  }

  /** Whether the binding still shares its vanilla action's key for this player. */
  public static boolean following(PlayerRef player, Binding binding) {
    return BindingPort.current().following(player, binding);
  }

  /** Whether the vanilla gesture handler activates the ability for this player. */
  public static boolean vanilla(PlayerRef player, Binding binding) {
    return vanilla(keyed(player), keyed(player) && following(player, binding));
  }

  static boolean vanilla(boolean keyed, boolean following) {
    return !keyed || following;
  }

  /** Whether the player holds the binding now; false where bindings do not reach the server. */
  public static boolean down(PlayerRef player, Binding binding) {
    BindingPort port = BindingPort.current();
    return port.available() && port.down(player, binding);
  }

  /** Whether {@code owner} may act for the player now, by the same active level its vanilla handlers read. */
  public static boolean permits(PlayerRef player, Adaptation<?> owner) {
    return owner.getActiveLevel(player) > 0;
  }

  /** Whether any adaptation, mutated adaptation or signature the binding declares may act for the player now. */
  public static boolean owned(PlayerRef player, Binding binding) {
    for (Id owner : binding.owners()) {
      Adaptation<?> adaptation = AdaptApi.content().adaptation(owner).orElse(null);
      if (adaptation != null && permits(player, adaptation)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Runs {@code action} on each press of the binding on its own key by a player {@code owner} may act for;
   * {@link Subscription#NONE} where none is reported.
   */
  public static Subscription on(Adaptation<?> owner, Binding binding, Consumer<PlayerRef> action) {
    return on(binding, (PlayerRef player) -> permits(player, owner), action);
  }

  /**
   * Runs {@code action} on each press of the binding on its own key by a player holding any of its owners. For a
   * press shared by several abilities, each listener checks its own ability with {@link #permits}.
   */
  public static Subscription on(Binding binding, Consumer<PlayerRef> action) {
    return on(binding, (PlayerRef player) -> owned(player, binding), action);
  }

  /**
   * Runs {@code action} on each press of the binding on its own key by a player {@code permitted} accepts; for an
   * action several abilities share, {@code permitted} answers through {@link #permits} whether any of them may act.
   */
  public static Subscription on(Binding binding, Predicate<PlayerRef> permitted, Consumer<PlayerRef> action) {
    BindingPort port = BindingPort.current();
    if (!port.available()) {
      return Subscription.NONE;
    }
    return port.onKey(binding, (PlayerRef player, KeyEdge edge) -> {
      if (fires(edge, port.following(player, binding))) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (permitted.test(player) && !claimed(player, binding)) {
            action.accept(player);
          }
        });
      }
    });
  }

  static boolean fires(KeyEdge edge, boolean following) {
    return edge == KeyEdge.PRESS && !following;
  }

  /**
   * Runs {@code start} when the binding on its own key goes down for a player {@code owner} may act for, and
   * {@code end} when it comes up after such a start.
   */
  public static Subscription hold(Adaptation<?> owner, Binding binding, Consumer<PlayerRef> start,
                                  Consumer<PlayerRef> end) {
    BindingPort port = BindingPort.current();
    if (!port.available()) {
      return Subscription.NONE;
    }
    Gate gate = new Gate((PlayerRef player) -> permits(player, owner));
    return port.onKey(binding, (PlayerRef player, KeyEdge edge) -> {
      if (!port.following(player, binding)) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if ((edge != KeyEdge.PRESS || !claimed(player, binding)) && gate.pass(player, edge)) {
            (edge == KeyEdge.PRESS ? start : end).accept(player);
          }
        });
      }
    });
  }

  /**
   * Hears both edges of the binding, followed or not, as reported, for a player {@code owner} may act for: a press
   * passes when the owner may act, and its release passes after it. Listeners run on the player's entity thread.
   */
  public static Subscription edges(Adaptation<?> owner, Binding binding, KeyListener listener) {
    return edges(binding, (PlayerRef player) -> permits(player, owner), listener);
  }

  /**
   * {@link #edges(Adaptation, Binding, KeyListener)} for a listener shared by several abilities: {@code permitted}
   * answers through {@link #permits} whether any of them may act for the player, and the listener checks each.
   */
  public static Subscription edges(Binding binding, Predicate<PlayerRef> permitted, KeyListener listener) {
    BindingPort port = BindingPort.current();
    if (!port.available()) {
      return Subscription.NONE;
    }
    Gate gate = new Gate(permitted);
    return port.onKey(binding, (PlayerRef player, KeyEdge edge) -> AdaptApi.scheduler().runEntity(player, () -> {
      if (gate.pass(player, edge)) {
        listener.key(player, edge);
      }
    }));
  }

  /** Lets a press through when its owner may act, and the release that ends a press it let through. */
  static final class Gate {
    private final Predicate<PlayerRef> permitted;
    private final Set<UUID> down = ConcurrentHashMap.newKeySet();

    Gate(Predicate<PlayerRef> permitted) {
      this.permitted = permitted;
    }

    boolean pass(PlayerRef player, KeyEdge edge) {
      if (edge == KeyEdge.PRESS) {
        if (!permitted.test(player)) {
          return false;
        }
        down.add(player.uuid());
        return true;
      }
      return down.remove(player.uuid());
    }
  }
}
