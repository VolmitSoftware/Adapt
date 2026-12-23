package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;

/**
 * How fast a ridden mount goes. The rider's own game moves it and the server keeps its velocity at zero, so the pace is
 * read from the ground it covered over the last few ticks.
 */
public final class MountPace {
  /** Ticks one reading spans. A mount that sent no move for longer stands still. */
  private static final long SPAN_TICKS = 5L;
  /** Blocks per tick beyond which the mount was teleported, not ridden. */
  private static final double LEAP = 8D;

  private final Map<UUID, Track> tracks;

  /** {@code tracks} holds one track per rider; pass the owner's {@code playerState()}. */
  public MountPace(Map<UUID, Track> tracks) {
    this.tracks = tracks;
  }

  /** Notes where the rider's mount stands. Call it every tick or on every move of the rider. */
  public void sample(PlayerRef rider) {
    EntityRef mount = rider.vehicle();
    if (mount == null) {
      tracks.remove(rider.uuid());
      return;
    }
    Track track = tracks.get(rider.uuid());
    if (track == null || !track.mount.equals(mount.uuid())) {
      track = new Track(mount.uuid());
      tracks.put(rider.uuid(), track);
    }
    track.add(new Spot(AdaptApi.clock().tick(), mount.location().position()));
  }

  /** Blocks per tick {@code mount} moves, or its server velocity when that is faster over the ground. */
  public Vec3 velocity(PlayerRef rider, EntityRef mount) {
    Vec3 server = mount.velocity();
    Track track = tracks.get(rider.uuid());
    if (track == null || !track.mount.equals(mount.uuid())) {
      return server;
    }
    Vec3 ridden = track.velocity(AdaptApi.clock().tick());
    return flat(ridden) > flat(server) ? ridden : server;
  }

  /** Blocks per tick {@code mount} moves over the ground. */
  public double speed(PlayerRef rider, EntityRef mount) {
    return flat(velocity(rider, mount));
  }

  private static double flat(Vec3 velocity) {
    return Math.hypot(velocity.x(), velocity.z());
  }

  private record Spot(long tick, Vec3 position) {
  }

  /** Where one mount stood over the last few ticks, oldest first. */
  public static final class Track {
    private final UUID mount;
    private final Deque<Spot> spots = new ArrayDeque<>();

    private Track(UUID mount) {
      this.mount = mount;
    }

    private void add(Spot spot) {
      Spot last = spots.peekLast();
      if (last != null) {
        long gap = spot.tick() - last.tick();
        if (gap > SPAN_TICKS || spot.position().distance(last.position()) > LEAP * Math.max(1L, gap)) {
          spots.clear();
        } else if (gap <= 0L && spots.size() > 1) {
          spots.removeLast();
        }
      }
      spots.addLast(spot);
      while (spots.peekFirst().tick() < spot.tick() - SPAN_TICKS) {
        spots.removeFirst();
      }
    }

    private Vec3 velocity(long now) {
      Spot first = spots.peekFirst();
      Spot last = spots.peekLast();
      if (first == null || now - last.tick() > SPAN_TICKS) {
        return Vec3.ZERO;
      }
      return last.position().subtract(first.position()).multiply(1D / Math.max(1L, now - first.tick()));
    }
  }
}
