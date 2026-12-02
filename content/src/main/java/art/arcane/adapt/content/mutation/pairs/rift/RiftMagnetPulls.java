package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.rift.RiftMagnet;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * The small pulses the Rift abilities that extend Void Magnet run on their own while the player's magnet (Pocket
 * Realm's or Void Magnet's) is armed, since the magnet's sessions are private to it: who pulses, which entities a
 * pulse may touch, and how drops are pulled.
 */
public final class RiftMagnetPulls {
  /** Milliseconds between two pulses; abilities pass it to setInterval. */
  public static final long PULSE_MILLIS = 1000L;
  /** Entities one pulse looks at, whatever it keeps. */
  public static final int MAX_CANDIDATES = 64;

  private RiftMagnetPulls() {
  }

  /** Runs {@code pulse} on the thread of each online learner of {@code owner} whose magnet is armed, with it. */
  public static void armed(SimpleAdaptation<?> owner, BiConsumer<PlayerRef, RiftEnderStash.Magnet> pulse) {
    for (PlayerProfile learner : owner.learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null && player.isOnline()) {
        owner.withPlayerThread(player, () -> {
          RiftEnderStash.Magnet magnet = RiftEnderStash.armedMagnet(player);
          if (magnet != null) {
            pulse.accept(player, magnet);
          }
        });
      }
    }
  }

  /**
   * Up to {@code limit} entities of {@code type} within {@code radius} of {@code center} that {@code accepts} lets
   * through, out of at most {@link #MAX_CANDIDATES} looked at; empty when this thread does not own the area.
   */
  public static <E extends EntityRef> List<E> near(Loc center, double radius, Class<E> type, Predicate<E> accepts,
                                                   int limit) {
    List<E> found = new ArrayList<>();
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, radius, radius)) {
      return found;
    }
    double reach = radius * radius;
    int inspected = 0;
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        type::isInstance)) {
      if (++inspected > MAX_CANDIDATES || found.size() >= limit) {
        break;
      }
      E candidate = type.cast(entity);
      if (candidate.isValid() && !candidate.isDead() && candidate.location().distanceSquared(center) <= reach
          && (!AdaptApi.scheduler().isRegionized() || AdaptApi.scheduler().owns(candidate))
          && accepts.test(candidate)) {
        found.add(candidate);
      }
    }
    return found;
  }

  /**
   * Pulls up to {@code limit} drops within {@code radius} of the player that {@code accepts} lets through into
   * {@code destination}, the way Void Magnet collects one; returns the items moved.
   */
  public static int pullDrops(SimpleAdaptation<?> owner, PlayerRef player, double radius, int limit,
                              RiftVoidMagnet.Destination destination, Predicate<ItemEntityRef> accepts) {
    return pullDrops(owner, player, radius, limit, destination, accepts, null);
  }

  /** As {@link #pullDrops}, each pulled sprite flying as {@code flight}, or the magnet's own when null. */
  public static int pullDrops(SimpleAdaptation<?> owner, PlayerRef player, double radius, int limit,
                              RiftVoidMagnet.Destination destination, Predicate<ItemEntityRef> accepts,
                              @Nullable FlyInSpec flight) {
    int moved = 0;
    for (ItemEntityRef drop : near(player.location(), RiftVoidMagnet.boundedRadius(radius), ItemEntityRef.class,
        (ItemEntityRef item) -> owner.canSnatchItem(player, item) && accepts.test(item), limit)) {
      ItemRef original = drop.item().copy();
      if (original != null && !original.isEmpty() && original.amount() > 0) {
        moved += flight == null ? RiftMagnet.collect(player, drop, original, destination)
            : RiftMagnet.collect(player, drop, original, destination, flight);
      }
    }
    return moved;
  }
}
