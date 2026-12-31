package art.arcane.adapt.platform.event;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The move and jump handlers one player can receive. The engine replaces this object when that player's
 * learned or granted abilities change. Each route keeps only indices and ability names, so retiring a
 * listener never leaves a reference to its owner in a player's cache.
 */
@ApiStatus.Internal
public final class LearnerRoutes {
  /** Opt-in for signatures whose first guard requires one specific participant to hold their slot. */
  public interface OptIn {
    enum Actor {
      /** The direct attacker. Never a projectile's shooter, a pet owner or a damage source's causing entity. */
      DAMAGER,
      /** The entity taking damage. */
      VICTIM,
      /** The player clicking or breaking a block. */
      PLAYER
    }

    /**
     * The handler does nothing unless the named participant holds this signature. Keep this off handlers
     * which also maintain state, handle borrowed items, or observe another player's action.
     */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    @interface LearnerOnly {
      Actor value();
    }
  }

  /** Only handlers which cannot run without the learned or granted ability carry this marker. */
  public interface Listener {
    String ability();

    @Nullable LearnerRoutes routes(UUID player);
  }

  private final Predicate<String> learned;
  private volatile boolean current = true;
  private volatile Route moves;
  private volatile Route jumps;

  public LearnerRoutes(Predicate<String> learned) {
    this.learned = learned;
  }

  /** A handler may change the player's abilities during a post. Resume the ordinary checks in that case. */
  public void invalidate() {
    current = false;
  }

  /** During a change defer to the handler's own live level check. */
  public boolean mayHave(String ability) {
    return !current || learned.test(ability);
  }

  boolean current() {
    return current;
  }

  /**
   * Each slot points to the next eligible registration at or after it, in the original priority order.
   * A newly baked event table has its own names array, so any registration change rebuilds the route.
   */
  int[] next(String[] abilities, boolean jump) {
    Route route = jump ? jumps : moves;
    if (route != null && route.abilities == abilities) {
      return route.next;
    }
    int[] next = new int[abilities.length];
    int included = abilities.length;
    for (int i = abilities.length - 1; i >= 0; i--) {
      if (abilities[i] == null || learned.test(abilities[i])) {
        included = i;
      }
      next[i] = included;
    }
    Route built = new Route(abilities, next);
    if (jump) {
      jumps = built;
    } else {
      moves = built;
    }
    return next;
  }

  private record Route(String[] abilities, int[] next) {
  }
}
