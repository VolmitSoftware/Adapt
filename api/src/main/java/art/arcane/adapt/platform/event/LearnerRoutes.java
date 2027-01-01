package art.arcane.adapt.platform.event;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.LearnerRoutes.OptIn.Actor;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The learner-only handlers one player can receive. The engine replaces this object when that player's
 * learned or granted abilities change. Each route keeps only indices and names, so retiring a listener
 * never leaves a reference to its owner or event class in a player's cache.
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
      /** The player clicking, breaking a block or moving. */
      PLAYER;

      /** This participant of {@code event}, or null when it is not a player. */
      public @Nullable PlayerRef player(AdaptEvent event) {
        if (this == PLAYER) {
          if (event instanceof PlayerEvent own) {
            return own.player();
          }
          return event instanceof PlayerInteractEvent click ? click.player() : null;
        }
        EntityRef entity = null;
        if (this == VICTIM) {
          entity = event instanceof EntityDamageEvent hit ? hit.entity() : null;
        } else if (event instanceof EntityDamageByEntityEvent hit) {
          entity = hit.damager();
        }
        return entity instanceof PlayerRef player ? player : null;
      }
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

    /** A second name that admits the player, or null. */
    default @Nullable String slot() {
      return null;
    }

    /** The participant who must hold the ability. */
    default Actor actor() {
      return Actor.PLAYER;
    }

    /**
     * True when the handler records something about the event even for a player it then skips. The bus still calls
     * the first such handler of each priority.
     */
    default boolean recordsSkipped() {
      return false;
    }

    @Nullable LearnerRoutes routes(UUID player);
  }

  /** The learner-only handlers of one event table, by handler index. A rebuilt table has its own gates. */
  static final class Gates {
    private static final int OPEN = -1;

    private final Object key = new Object();
    private final String event;
    private final String[] abilities;
    private final String[] slots;
    private final int[] actors;
    private final int[] open;
    private final Actor first;
    private final @Nullable Actor second;
    private final Listener source;

    private Gates(String event, String[] abilities, String[] slots, int[] actors, int[] open, Actor first,
                  @Nullable Actor second, Listener source) {
      this.event = event;
      this.abilities = abilities;
      this.slots = slots;
      this.actors = actors;
      this.open = open;
      this.first = first;
      this.second = second;
      this.source = source;
    }

    /**
     * Gates for {@code listeners} in dispatch order, or null when none is learner-only or they name more participants
     * than one event can route.
     *
     * @param starts index of each priority's first handler
     * @param cancelled for each handler, the next one at or after it that receives cancelled events
     */
    static @Nullable Gates of(Class<?> event, EventListener<?>[] listeners, int[] starts, int[] cancelled) {
      int count = listeners.length;
      String[] abilities = new String[count];
      String[] slots = new String[count];
      int[] actors = new int[count];
      Arrays.fill(actors, OPEN);
      Actor first = null;
      Actor second = null;
      Listener source = null;
      int priority = 0;
      boolean recorded = false;
      for (int i = 0; i < count; i++) {
        while (i >= starts[priority + 1]) {
          priority++;
          recorded = false;
        }
        if (!(listeners[i] instanceof Listener gated)) {
          continue;
        }
        if (gated.recordsSkipped() && !recorded) {
          // One that misses cancelled events may not get to record, so the next one stays too.
          recorded = cancelled[i] == i;
          continue;
        }
        Actor actor = gated.actor();
        if (first == null) {
          first = actor;
          source = gated;
        } else if (actor != first && second == null) {
          second = actor;
        } else if (actor != first && actor != second) {
          return null;
        }
        abilities[i] = gated.ability();
        slots[i] = gated.slot();
        actors[i] = actor.ordinal();
      }
      if (first == null) {
        return null;
      }
      int[] open = new int[count];
      int next = Integer.MAX_VALUE;
      for (int i = count - 1; i >= 0; i--) {
        if (actors[i] == OPEN) {
          next = i;
        }
        open[i] = next;
      }
      return new Gates(event.getName(), abilities, slots, actors, open, first, second, source);
    }

    /** The next handler at or after {@code index} that is not learner-only. */
    int open(int index) {
      return open[index];
    }

    /** Route of the first named participant, or null when the handlers have to check for themselves. */
    @Nullable Route first(AdaptEvent event) {
      return route(first, event);
    }

    /** As {@link #first}, for the other participant. {@link Route#NONE} when every handler names the same one. */
    @Nullable Route second(AdaptEvent event) {
      return second == null ? Route.NONE : route(second, event);
    }

    private @Nullable Route route(Actor actor, AdaptEvent event) {
      PlayerRef player = actor.player(event);
      if (player == null) {
        return Route.NONE;
      }
      LearnerRoutes routes = source.routes(player.uuid());
      return routes == null ? null : routes.route(this, actor);
    }
  }

  /** Ascending indices of the handlers a player holds the ability for, ending in {@link Integer#MAX_VALUE}. */
  static final class Route {
    /** For a participant who is not a player: none of its learner-only handlers can run. */
    static final Route NONE = new Route(null, null, "", Actor.PLAYER, new int[]{Integer.MAX_VALUE});

    private final @Nullable LearnerRoutes routes;
    private final @Nullable Object key;
    private final String event;
    private final Actor actor;
    private final int[] handlers;

    private Route(@Nullable LearnerRoutes routes, @Nullable Object key, String event, Actor actor, int[] handlers) {
      this.routes = routes;
      this.key = key;
      this.event = event;
      this.actor = actor;
      this.handlers = handlers;
    }

    boolean current() {
      return routes == null || routes.current;
    }

    /** Position of the first held handler at or after {@code index}, searching on from {@code position}. */
    int seek(int position, int index) {
      int at = position;
      while (handlers[at] < index) {
        at++;
      }
      return at;
    }

    int handler(int position) {
      return handlers[position];
    }
  }

  private static final Route[] NO_ROUTES = new Route[0];

  private final Predicate<String> learned;
  private volatile boolean current = true;
  private volatile Route[] built = NO_ROUTES;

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

  /** The player's route through one table, built on first use. Racing threads build equal routes, so either may stay. */
  private Route route(Gates gates, Actor actor) {
    Route[] known = built;
    for (Route route : known) {
      if (route.key == gates.key && route.actor == actor) {
        return route;
      }
    }
    Route added = build(gates, actor);
    List<Route> kept = new ArrayList<>(known.length + 1);
    for (Route route : known) {
      if (route.actor != actor || !route.event.equals(gates.event)) {
        kept.add(route);
      }
    }
    kept.add(added);
    built = kept.toArray(NO_ROUTES);
    return added;
  }

  private Route build(Gates gates, Actor actor) {
    int[] held = new int[gates.actors.length + 1];
    int count = 0;
    for (int i = 0; i < gates.actors.length; i++) {
      if (gates.actors[i] == actor.ordinal()
          && (learned.test(gates.abilities[i]) || gates.slots[i] != null && learned.test(gates.slots[i]))) {
        held[count++] = i;
      }
    }
    held[count++] = Integer.MAX_VALUE;
    return new Route(this, gates.key, gates.event, actor, Arrays.copyOf(held, count));
  }
}
