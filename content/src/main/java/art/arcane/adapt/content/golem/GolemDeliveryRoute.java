package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public final class GolemDeliveryRoute {
  private static final Route HOLD = new Route(Kind.HOLD, null, null);
  private static final CopyOnWriteArrayList<DeliveryStrategy> STRATEGIES = new CopyOnWriteArrayList<>();

  private GolemDeliveryRoute() {
  }

  /** Offers each delivery to {@code strategy} before the walk to a deposit or the home chest. */
  public static void registerStrategy(DeliveryStrategy strategy) {
    STRATEGIES.addIfAbsent(Objects.requireNonNull(strategy));
  }

  public static void unregisterStrategy(DeliveryStrategy strategy) {
    STRATEGIES.remove(strategy);
  }

  /** True when a registered strategy delivered {@code cargo} at once; the first to accept wins. */
  static boolean deliverInstantly(GolemHandle golem, List<ItemRef> cargo) {
    for (DeliveryStrategy strategy : STRATEGIES) {
      try {
        if (strategy.deliver(golem, cargo)) {
          return true;
        }
      } catch (RuntimeException failure) {
        AdaptApi.log().error("Golem delivery strategy failed for bound golem " + golem.id() + "; the golem walks its cargo home.", failure);
      }
    }
    return false;
  }

  static Route choose(List<DepositOption> deposits, HomeOption home) {
    DepositOption best = null;
    for (DepositOption option : deposits) {
      if (option.usable() && (best == null || better(option, best))) {
        best = option;
      }
    }
    if (best != null) {
      return new Route(Kind.DEPOSIT, best.key(), null);
    }
    return home.usable() ? new Route(Kind.HOME_CHEST, null, home.chest()) : HOLD;
  }

  private static boolean better(DepositOption candidate, DepositOption current) {
    if (candidate.priority() != current.priority()) {
      return candidate.priority() > current.priority();
    }
    return candidate.distanceSquared() < current.distanceSquared();
  }

  enum Kind {
    DEPOSIT,
    HOME_CHEST,
    OVERFLOW,
    HOLD
  }

  record DepositOption(NodeKey key, int priority, double distanceSquared, boolean active, boolean accepts, boolean room, boolean accessible) {
    boolean usable() {
      return active && accepts && room && accessible;
    }
  }

  record HomeOption(GolemAnchor chest, boolean room, boolean accessible) {
    static final HomeOption NONE = new HomeOption(null, false, false);

    boolean usable() {
      return chest != null && room && accessible;
    }
  }

  record Route(Kind kind, NodeKey deposit, GolemAnchor chest) {
  }

  /** Moves the cargo itself, atomically, returning anything left over to the golem's cargo; true when it took the delivery. */
  public interface DeliveryStrategy {
    boolean deliver(GolemHandle golem, List<ItemRef> cargo);
  }
}
