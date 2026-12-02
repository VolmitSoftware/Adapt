package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What the Rift arrival abilities share: which teleports count as a blink, the companions found where the player left,
 * and the safe spots beside the arrival they are brought to.
 */
public final class RiftArrivals {
  private static final int MAX_CANDIDATES = 32;
  private static final double ARRIVED_SQUARED = 4D;
  private static final int[][] RING = {
      {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
      {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 1}, {2, -1}, {-2, 1}, {-2, -1}, {1, 2}, {-1, 2}, {1, -2}, {-1, -2}
  };

  private RiftArrivals() {
  }

  /** A blink, a Phase Step blink or an ender pearl landing. */
  public static boolean blinkedOrPearled(PlayerTeleportEvent e) {
    return RiftBlinkShifts.blinked(e) || RiftMoves.isPearl(e);
  }

  /**
   * Runs {@code landed} on the player's thread one tick after the teleport, when the player stands at its destination,
   * so effects at the arrival run where the player is.
   */
  public static void afterArrival(PlayerTeleportEvent e, Consumer<Arrival> landed) {
    PlayerRef player = e.player();
    Arrival arrival = new Arrival(RiftMoves.from(e), e.to());
    AdaptApi.scheduler().runEntity(player, () -> {
      Loc at = player.location();
      if (player.isOnline() && at.sameWorld(arrival.to()) && at.distanceSquared(arrival.to()) <= ARRIVED_SQUARED) {
        landed.accept(arrival);
      }
    }, 1L);
  }

  /**
   * Up to {@code limit} entities of {@code type} within {@code radius} of {@code center} that {@code accepts}, nearest
   * first. Empty where this thread may not read the area.
   */
  public static <T extends EntityRef> List<T> nearest(Loc center, double radius, int limit, Class<T> type,
                                                      Predicate<T> accepts) {
    List<T> found = new ArrayList<>();
    WorldRef world = center.world();
    if (world == null || limit <= 0
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, radius, radius))) {
      return found;
    }
    double reach = radius * radius;
    for (EntityRef entity : world.entitiesIn(Box.around(center.position(), radius, radius, radius), type::isInstance)) {
      T candidate = type.cast(entity);
      if (candidate.isValid() && !candidate.isDead() && candidate.location().distanceSquared(center) <= reach
          && accepts.test(candidate)) {
        found.add(candidate);
        if (found.size() >= MAX_CANDIDATES) {
          break;
        }
      }
    }
    found.sort(Comparator.comparingDouble((T entity) -> entity.location().distanceSquared(center)));
    return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
  }

  /**
   * One tick after the player arrives, moves each companion to its own safe spot beside the player. A companion with no
   * safe spot left stays where it is.
   */
  public static void bring(PlayerRef player, List<? extends EntityRef> companions) {
    if (companions.isEmpty()) {
      return;
    }
    List<EntityRef> group = List.copyOf(companions);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline()) {
        return;
      }
      List<Loc> spots = safeSpots(player.location(), group.size());
      for (int index = 0; index < spots.size(); index++) {
        EntityRef companion = group.get(index);
        Loc spot = spots.get(index);
        AdaptApi.scheduler().runEntity(companion, () -> {
          if (companion.isValid() && !companion.isDead()) {
            companion.setFallDistance(0F);
            companion.teleport(spot, TeleportCause.PLUGIN);
          }
        });
      }
    }, 1L);
  }

  /**
   * As {@link #bring}, but each companion drops into a small tear where it stood, with {@code layer} on it for the
   * {@code delayTicks} before it goes when one is given, and steps out of a matching tear beside the player.
   */
  public static void bringThroughTears(ContentComponent owner, PlayerRef player, List<? extends EntityRef> companions,
                                       int delayTicks, @Nullable Id layer) {
    if (companions.isEmpty()) {
      return;
    }
    List<EntityRef> group = List.copyOf(companions);
    int delay = Math.max(1, delayTicks);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline()) {
        return;
      }
      List<Loc> spots = safeSpots(player.location(), group.size());
      for (int index = 0; index < spots.size(); index++) {
        EntityRef companion = group.get(index);
        Loc spot = spots.get(index);
        AdaptApi.scheduler().runEntity(companion, () -> {
          if (!companion.isValid() || companion.isDead()) {
            return;
          }
          RiftFidelity.tear(owner, companion.location(), player);
          if (layer != null) {
            RiftFidelity.layer(companion, layer, 0, null, delay);
          }
          AdaptApi.scheduler().runEntity(companion, () -> {
            if (companion.isValid() && !companion.isDead()) {
              companion.setFallDistance(0F);
              companion.teleport(spot, TeleportCause.PLUGIN);
              RiftFidelity.tear(owner, spot, player);
            }
          }, delay);
        });
      }
    }, 1L);
  }

  /** Up to {@code count} standing spots around {@code center}, nearest ring first, each with floor below and room above. */
  public static List<Loc> safeSpots(Loc center, int count) {
    List<Loc> spots = new ArrayList<>(count);
    Loc base = new Loc(center.world(), center.blockX() + 0.5D, center.blockY(), center.blockZ() + 0.5D, center.yaw(), 0F);
    for (int[] offset : RING) {
      for (int dy = 0; dy <= 1 && spots.size() < count; dy++) {
        Loc spot = base.add(offset[0], dy, offset[1]);
        if (standable(spot)) {
          spots.add(spot);
          break;
        }
      }
      if (spots.size() >= count) {
        break;
      }
    }
    return spots;
  }

  /** Where a teleport left from and where it arrived. */
  public record Arrival(Loc from, Loc to) {
  }

  private static boolean standable(Loc spot) {
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(spot)) {
      return false;
    }
    WorldRef world = spot.world();
    BlockRef feet = world.blockAt(spot);
    return feet.isPassable() && !feet.isLiquid() && world.blockAt(spot.add(0, 1, 0)).isPassable()
        && world.blockAt(spot.add(0, -1, 0)).isSolid();
  }
}
