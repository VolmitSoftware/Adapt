package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;
import java.util.function.Function;

public final class GolemTaskBoards {
  private static final CopyOnWriteArrayList<BiPredicate<GolemHandle, GolemRoster.NodeEntry>> REACH_OVERRIDES = new CopyOnWriteArrayList<>();
  private final Function<NodeKey, Optional<NodeRecord>> nodes;
  private final Map<UUID, GolemTaskBoard> boards = new ConcurrentHashMap<>();

  public GolemTaskBoards(Function<NodeKey, Optional<NodeRecord>> nodes) {
    this.nodes = Objects.requireNonNull(nodes);
  }

  /** Lets {@code override} admit a node to a golem past the node reach check. */
  public static void reachOverride(BiPredicate<GolemHandle, GolemRoster.NodeEntry> override) {
    REACH_OVERRIDES.addIfAbsent(Objects.requireNonNull(override));
  }

  public static void clearReachOverride(BiPredicate<GolemHandle, GolemRoster.NodeEntry> override) {
    REACH_OVERRIDES.remove(override);
  }

  static boolean reachOverridden(GolemHandle golem, GolemRoster.NodeEntry node) {
    for (BiPredicate<GolemHandle, GolemRoster.NodeEntry> override : REACH_OVERRIDES) {
      try {
        if (override.test(golem, node)) {
          return true;
        }
      } catch (RuntimeException failure) {
        AdaptApi.log().error("Golem node reach override failed for bound golem " + golem.id() + "; the usual reach applies.", failure);
      }
    }
    return false;
  }

  public GolemTaskBoard board(UUID world) {
    return boards.computeIfAbsent(Objects.requireNonNull(world), id -> new GolemTaskBoard(id, nodes));
  }

  public void forget(UUID world) {
    boards.remove(world);
  }
}
