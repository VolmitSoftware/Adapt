package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.content.adaptation.excavation.upgraded.GradingStakes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * The stakes clicks the Architect pair abilities share. Grading Stakes offers each click to one route per key, so the
 * three abilities register here and the click goes to them in a fixed order: the first that takes it wins.
 */
final class StakeClicks {
  static final int ROOM = 0;
  static final int SHAFT = 1;
  static final int POUR = 2;
  private static final String KEY = "excavation/architect_clicks";
  private static final Map<Integer, GradingStakes.Route> ROUTES = new ConcurrentSkipListMap<>();
  private static Subscription installed;

  private StakeClicks() {
  }

  static synchronized Subscription add(int order, GradingStakes.Route route) {
    ROUTES.put(order, route);
    if (installed == null) {
      installed = GradingStakes.useRoute(KEY, StakeClicks::offer);
    }
    return () -> remove(order, route);
  }

  private static synchronized void remove(int order, GradingStakes.Route route) {
    ROUTES.remove(order, route);
    if (ROUTES.isEmpty() && installed != null) {
      installed.cancel();
      installed = null;
    }
  }

  private static boolean offer(PlayerRef player, ToolUse use, @Nullable BlockRef first) {
    for (GradingStakes.Route route : ROUTES.values()) {
      if (route.use(player, use, first)) {
        return true;
      }
    }
    return false;
  }
}
