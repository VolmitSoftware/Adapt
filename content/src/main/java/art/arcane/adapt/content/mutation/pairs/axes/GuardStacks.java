package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Counter Guard stacks the Axes and Blocking abilities build and spend. Counter Guard's own code does not run on a
 * mutated line, so the pair keeps its stacks here: they fade a while after the last one was added.
 */
final class GuardStacks {
  private static final long FADE_MILLIS = 10_000L;
  private static final Map<UUID, Held> STACKS = new ConcurrentHashMap<>();

  private GuardStacks() {
  }

  /** Stacks the player holds now. */
  static int held(PlayerRef player) {
    Held held = STACKS.get(player.uuid());
    if (held == null) {
      return 0;
    }
    if (held.until() < System.currentTimeMillis()) {
      STACKS.remove(player.uuid(), held);
      return 0;
    }
    return held.stacks();
  }

  /** Adds one stack, at most {@code cap}; the stacks held after. */
  static int add(PlayerRef player, int cap) {
    int next = Math.min(cap, held(player) + 1);
    STACKS.put(player.uuid(), new Held(next, System.currentTimeMillis() + FADE_MILLIS));
    AxeFidelity.layer(player, AxesDeclarations.LAYER_GUARD_NOTCH, next, (int) (FADE_MILLIS / 50L));
    return next;
  }

  /** Takes every stack; the stacks taken. */
  static int spend(PlayerRef player) {
    int held = held(player);
    STACKS.remove(player.uuid());
    if (held > 0) {
      AxeFidelity.layer(player, AxesDeclarations.LAYER_GUARD_NOTCH, 0, 0);
    }
    return held;
  }

  static void forget(UUID player) {
    STACKS.remove(player);
  }

  static void clear() {
    STACKS.clear();
  }

  private record Held(int stacks, long until) {
  }
}
