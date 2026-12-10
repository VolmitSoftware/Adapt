package art.arcane.adapt.api.world;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Keeps the click that binds an item from also using it. Paper and the mod loaders deliver one right click on an entity
 * as the entity click and then an item use on the air or the block behind it, and a block click that changed the held
 * item's data as a second click on that block; both reach the server on the click's tick, or the next when the packets
 * straddle one. A held button sends the whole click again every {@link #REPEAT_TICKS}, aimed wherever the player looks.
 *
 * <p>After {@link #bound}, {@link #mayUse} refuses that hand's uses within {@link #LATE_TICKS} of the click, and right
 * clicks on the click's target while a held button could still be repeating it. Only a refused repeat moves the click
 * on, so a click on another target or after a pause is never refused.
 */
@ApiStatus.Experimental
public final class UseDebounce {
  /** Vanilla repeats a held right click every 4 ticks. */
  public static final long REPEAT_TICKS = 4L;
  /** How late a packet of a click may reach the server after the one before it. */
  public static final long LATE_TICKS = 1L;
  private static final Map<UUID, Gesture> GESTURES = new ConcurrentHashMap<>();

  private UseDebounce() {
  }

  /** Marks {@code click} as a bind: its own follow-up use and its held repeats are refused. */
  public static void bound(PlayerInteractEvent click) {
    start(click.player(), click.hand(), Target.of(click.clickedBlock()), click.action().isRightClick());
  }

  /** Marks {@code click} as a bind: the item use the same click sends next and its held repeats are refused. */
  public static void bound(PlayerInteractEntityEvent click) {
    start(click.player(), click.hand(), Target.of(click.clicked()), true);
  }

  /** Marks {@code player}'s main-hand right click as a bind whose held repeats land on {@code target}. */
  public static void bound(PlayerRef player, Target target) {
    start(player, Hand.MAIN_HAND, target, true);
  }

  /** Marks {@code player}'s main-hand attack: the swing it sends with it is not a click on the air. */
  public static void struck(PlayerRef player) {
    start(player, Hand.MAIN_HAND, Target.AIR, false);
  }

  /** Whether {@code click} is a click of its own rather than part of a bind gesture. */
  public static boolean mayUse(PlayerInteractEvent click) {
    return allows(click.player(), click.hand(), click.action().isRightClick() ? () -> Target.of(click.clickedBlock()) : null);
  }

  /** Whether {@code click} is a click of its own rather than a held repeat of a bind on the same entity. */
  public static boolean mayUse(PlayerInteractEntityEvent click) {
    return allows(click.player(), click.hand(), () -> Target.of(click.clicked()));
  }

  /** Whether {@code player}'s main-hand right click on {@code target} is a click of its own. */
  public static boolean mayUse(PlayerRef player, Target target) {
    return allows(player, Hand.MAIN_HAND, () -> target);
  }

  private static void start(PlayerRef player, @Nullable Hand hand, Target target, boolean held) {
    if (hand == null) {
      return;
    }
    long now = now();
    GESTURES.values().removeIf((Gesture gesture) -> gesture.over(now));
    GESTURES.put(player.uuid(), new Gesture(hand, target, held, now));
  }

  /** {@code rightClick} gives where a right click landed, read only when a held repeat is possible; null for other clicks. */
  private static boolean allows(PlayerRef player, @Nullable Hand hand, @Nullable Supplier<Target> rightClick) {
    UUID id = player.uuid();
    Gesture gesture = GESTURES.get(id);
    long now = now();
    if (gesture == null || hand != gesture.hand() || gesture.over(now)) {
      return true;
    }
    if (now - gesture.last() <= LATE_TICKS) {
      return false;
    }
    if (rightClick == null || !gesture.held() || !gesture.target().equals(rightClick.get())) {
      return true;
    }
    GESTURES.replace(id, gesture, new Gesture(gesture.hand(), gesture.target(), true, now));
    return false;
  }

  private static long now() {
    return AdaptApi.platform().host().currentTick();
  }

  /** What a click landed on, as far as a held button can land on it again. */
  public sealed interface Target permits Target.Air, Target.Entity, Target.Block {
    Target AIR = new Air();

    static Target of(EntityRef entity) {
      return new Entity(entity.uuid());
    }

    /** The block, or the air when there is none. */
    static Target of(@Nullable BlockRef block) {
      return block == null ? AIR : new Block(block.world().uid(), block.x(), block.y(), block.z());
    }

    record Air() implements Target {
    }

    record Entity(UUID id) implements Target {
    }

    record Block(UUID world, int x, int y, int z) implements Target {
    }
  }

  /** The last click of a bind gesture; {@code held} when a held button repeats it. A clock that went back ends it. */
  private record Gesture(Hand hand, Target target, boolean held, long last) {
    boolean over(long now) {
      return now < last || now - last > REPEAT_TICKS + LATE_TICKS;
    }
  }
}
