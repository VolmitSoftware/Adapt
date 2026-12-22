package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import org.bukkit.Location;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.vehicle.VehicleMoveEvent;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static art.arcane.adapt.bukkit.event.BukkitEventMaps.entity;
import static art.arcane.adapt.bukkit.event.BukkitEventMaps.player;

/**
 * Bukkit fires a player move only for the player who steers a vehicle, while the mod loaders fire one for every
 * passenger. Boats and minecarts fire a vehicle move each tick they travel, and this posts a player move from it for each
 * other player aboard: from the last posted position to where the player stands, past Paper's move thresholds and at
 * most once a tick. A boat's first passenger steers it and already gets Bukkit's own move. The first vehicle move on a
 * new vehicle or after a long pause only sets the starting point. A cancel or a changed target dismounts the rider and
 * sends them back or to the new target on the next tick, as Bukkit does for the steering player and the mod loaders do
 * for every passenger; the vehicle keeps going. Every vehicle move is also posted as the core vehicle move.
 */
final class RiderMoves extends Translation<VehicleMoveEvent> {
  private static final double MOVE_DISTANCE_SQUARED = 1.0D / 256.0D;
  private static final float MOVE_ROTATION = 10.0F;
  /** Ticks without a vehicle move after which the next one starts over instead of spanning the gap. */
  private static final long STALE_TICKS = 20L;

  private final Supplier<AdaptScheduler> scheduler;
  private final LongSupplier tick;
  private final Map<Player, Ride> rides = Collections.synchronizedMap(new WeakHashMap<>());

  RiderMoves(Supplier<AdaptScheduler> scheduler, LongSupplier tick) {
    super(VehicleMoveEvent.class,
        List.of(PlayerMoveEvent.class, art.arcane.adapt.platform.event.entity.VehicleMoveEvent.class));
    this.scheduler = scheduler;
    this.tick = tick;
  }

  @Override
  public Class<art.arcane.adapt.platform.event.entity.VehicleMoveEvent> target(VehicleMoveEvent event) {
    return art.arcane.adapt.platform.event.entity.VehicleMoveEvent.class;
  }

  @Override
  public Class<PlayerMoveEvent> alsoTarget(VehicleMoveEvent event) {
    return event.getVehicle().isEmpty() ? null : PlayerMoveEvent.class;
  }

  @Override
  public boolean cancelled(VehicleMoveEvent event) {
    return false;
  }

  @Override
  public void bridge(VehicleMoveEvent event, Poster poster) {
    Vehicle vehicle = event.getVehicle();
    if (poster.wants(art.arcane.adapt.platform.event.entity.VehicleMoveEvent.class, false)) {
      poster.post(new art.arcane.adapt.platform.event.entity.VehicleMoveEvent(entity(vehicle), BukkitRefs.loc(event.getFrom()),
          BukkitRefs.loc(event.getTo())));
    }
    if (!poster.wants(PlayerMoveEvent.class, false)) {
      return;
    }
    List<Entity> passengers = vehicle.getPassengers();
    for (int i = vehicle instanceof Boat ? 1 : 0; i < passengers.size(); i++) {
      if (passengers.get(i) instanceof Player rider) {
        bridge(event, rider, poster);
      }
    }
  }

  private void bridge(VehicleMoveEvent event, Player rider, Poster poster) {
    PlayerRef player = player(rider);
    AdaptScheduler owner = scheduler.get();
    // A passenger shares its vehicle's region; one owned by another thread is never read here.
    if (!owner.owns(player)) {
      return;
    }
    Ride ride = rides.computeIfAbsent(rider, ignored -> new Ride());
    Move move = ride.move(event, rider.getLocation(), tick.getAsLong());
    if (move == null) {
      return;
    }
    PlayerMoveEvent core = new PlayerMoveEvent(player, move.from, move.to);
    core.setCancelled(move.cancelled);
    core.setTo(move.chosen);
    poster.post(core);
    move.cancelled = core.isCancelled();
    move.chosen = core.to();
    if ((move.cancelled || !move.chosen.equals(move.to)) && !move.settling) {
      move.settling = true;
      owner.runEntity(player, () -> settle(rider, player, ride, move), 1L);
    }
  }

  private static void settle(Player rider, PlayerRef player, Ride ride, Move move) {
    move.settling = false;
    Loc destination;
    if (move.cancelled) {
      destination = move.from;
    } else if (!move.chosen.equals(move.to)) {
      destination = move.chosen;
    } else {
      return;
    }
    ride.posted = destination;
    rider.leaveVehicle();
    player.teleport(destination, TeleportCause.PLUGIN);
  }

  private static final class Ride {
    private long dispatch;
    private Move move;
    private UUID vehicle;
    private Loc posted;
    private long seenTick;
    private long postedTick;

    /** The move to post for this native event at every priority, or null when it moves the rider too little. */
    private Move move(VehicleMoveEvent fired, Location at, long now) {
      long id = NativeDispatchIds.of(fired);
      if (posted != null && dispatch == id) {
        return move;
      }
      dispatch = id;
      move = null;
      UUID ridden = fired.getVehicle().getUniqueId();
      boolean fresh = posted == null || !ridden.equals(vehicle) || now - seenTick > STALE_TICKS;
      vehicle = ridden;
      seenTick = now;
      if (fresh) {
        posted = BukkitRefs.loc(at);
        postedTick = now;
        return null;
      }
      if (postedTick == now || !past(posted, at)) {
        return null;
      }
      Loc to = BukkitRefs.loc(at);
      move = new Move(posted, to);
      posted = to;
      postedTick = now;
      return move;
    }

    private static boolean past(Loc from, Location at) {
      double dx = at.getX() - from.x();
      double dy = at.getY() - from.y();
      double dz = at.getZ() - from.z();
      float rotation = Math.abs(at.getYaw() - from.yaw()) + Math.abs(at.getPitch() - from.pitch());
      return dx * dx + dy * dy + dz * dz > MOVE_DISTANCE_SQUARED || rotation > MOVE_ROTATION;
    }
  }

  private static final class Move {
    private final Loc from;
    private final Loc to;
    private Loc chosen;
    private boolean cancelled;
    private boolean settling;

    private Move(Loc from, Loc to) {
      this.from = from;
      this.to = to;
      this.chosen = to;
    }
  }
}
