package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerChatEvent;
import art.arcane.adapt.platform.event.player.PlayerCommandEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When each player last did something only a person at the keyboard does: break or place a block, swing or attack,
 * interact, turn their view more than {@link #LOOK_DEGREES}, or chat. Movement alone, water streams and rides never
 * count, so an AFK pool or a minecart loop cannot keep auras or golem jobs running.
 */
public final class ActivityClock {
  /** A view turn smaller than this, in degrees from the last counted look, is not activity. */
  public static final float LOOK_DEGREES = 5F;

  private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
  private static final Map<UUID, float[]> LOOKS = new ConcurrentHashMap<>();

  private ActivityClock() {
  }

  /** Millis of the player's last action, 0 when none was seen since they joined. */
  public static long lastAction(UUID player) {
    return LAST.getOrDefault(player, 0L);
  }

  /** The player acted within the window. */
  public static boolean active(PlayerRef player, long windowMillis) {
    long last = lastAction(player.uuid());
    return last > 0L && AdaptApi.clock().millis() - last <= windowMillis;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup(ActivityClock::forget, ActivityClock::clear));
  }

  static void forget(UUID player) {
    LAST.remove(player);
    LOOKS.remove(player);
  }

  static void clear() {
    LAST.clear();
    LOOKS.clear();
  }

  private static void acted(PlayerRef player) {
    LAST.put(player.uuid(), AdaptApi.clock().millis());
  }

  private static float turn(float from, float to) {
    float delta = Math.abs(to - from) % 360F;
    return delta > 180F ? 360F - delta : delta;
  }

  /** Records the actions; registered once through {@link #register}. */
  public static final class Watch {
    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(BlockBreakEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(BlockPlaceEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PrePlayerAttackEntityEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerAnimationEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerInteractEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerInteractEntityEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerChatEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR)
    public void on(PlayerCommandEvent e) {
      acted(e.player());
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void on(PlayerMoveEvent e) {
      PlayerRef player = e.player();
      Loc to = e.to();
      float[] anchor = LOOKS.get(player.uuid());
      if (anchor == null) {
        LOOKS.put(player.uuid(), new float[] {to.yaw(), to.pitch()});
        return;
      }
      // A vehicle turns its rider's view, so looks made while riding are not counted.
      if (player.vehicle() != null) {
        anchor[0] = to.yaw();
        anchor[1] = to.pitch();
        return;
      }
      if (Math.max(turn(anchor[0], to.yaw()), Math.abs(to.pitch() - anchor[1])) > LOOK_DEGREES) {
        anchor[0] = to.yaw();
        anchor[1] = to.pitch();
        acted(player);
      }
    }
  }
}
