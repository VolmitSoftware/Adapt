package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GolemRouteHooksTest {
  @Test
  void theFirstStrategyThatTakesTheCargoDeliversIt() {
    GolemHandle golem = mock(GolemHandle.class);
    List<String> asked = new ArrayList<>();
    GolemDeliveryRoute.DeliveryStrategy refusing = (GolemHandle handle, List<ItemRef> cargo) -> asked.add("refusing") && false;
    GolemDeliveryRoute.DeliveryStrategy taking = (GolemHandle handle, List<ItemRef> cargo) -> asked.add("taking");

    assertThat(GolemDeliveryRoute.deliverInstantly(golem, List.of())).isFalse();
    GolemDeliveryRoute.registerStrategy(refusing);
    GolemDeliveryRoute.registerStrategy(taking);
    try {
      assertThat(GolemDeliveryRoute.deliverInstantly(golem, List.of())).isTrue();
      assertThat(asked).containsExactly("refusing", "taking");
    } finally {
      GolemDeliveryRoute.unregisterStrategy(refusing);
      GolemDeliveryRoute.unregisterStrategy(taking);
    }
    assertThat(GolemDeliveryRoute.deliverInstantly(golem, List.of())).isFalse();
  }

  @Test
  void reachOverridesAdmitNodesUntilCleared() {
    GolemHandle golem = mock(GolemHandle.class);
    GolemRoster.NodeEntry node = mock(GolemRoster.NodeEntry.class);
    BiPredicate<GolemHandle, GolemRoster.NodeEntry> override = (GolemHandle handle, GolemRoster.NodeEntry entry) -> entry == node;

    assertThat(GolemTaskBoards.reachOverridden(golem, node)).isFalse();
    GolemTaskBoards.reachOverride(override);
    try {
      assertThat(GolemTaskBoards.reachOverridden(golem, node)).isTrue();
    } finally {
      GolemTaskBoards.clearReachOverride(override);
    }
    assertThat(GolemTaskBoards.reachOverridden(golem, node)).isFalse();
  }
}
