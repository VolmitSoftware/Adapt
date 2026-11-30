package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** The blocks each player placed lately that an ability cares about, newest kept, at most {@code cap} per player. */
final class HerbalismPlacements {
  private final Map<UUID, LinkedHashSet<Spot>> placed = new ConcurrentHashMap<>();
  private final int cap;

  HerbalismPlacements(int cap) {
    this.cap = Math.max(1, cap);
  }

  private record Spot(UUID world, BlockPos pos) {
  }

  void record(PlayerRef player, BlockRef block) {
    LinkedHashSet<Spot> spots = placed.computeIfAbsent(player.uuid(), (UUID id) -> new LinkedHashSet<>());
    synchronized (spots) {
      Spot spot = new Spot(block.world().uid(), block.pos());
      spots.remove(spot);
      spots.add(spot);
      Iterator<Spot> oldest = spots.iterator();
      while (spots.size() > cap && oldest.hasNext()) {
        oldest.next();
        oldest.remove();
      }
    }
  }

  boolean owns(PlayerRef player, BlockRef block) {
    LinkedHashSet<Spot> spots = placed.get(player.uuid());
    if (spots == null) {
      return false;
    }
    synchronized (spots) {
      return spots.contains(new Spot(block.world().uid(), block.pos()));
    }
  }

  /** The player's recorded blocks in {@code world} within {@code radius} of {@code center} that pass {@code keep}. */
  List<BlockRef> near(PlayerRef player, WorldRef world, BlockPos center, double radius, Predicate<BlockRef> keep) {
    LinkedHashSet<Spot> spots = placed.get(player.uuid());
    List<BlockRef> found = new ArrayList<>();
    if (spots == null) {
      return found;
    }
    double reach = radius * radius;
    List<Spot> copy;
    synchronized (spots) {
      copy = new ArrayList<>(spots);
    }
    for (Spot spot : copy) {
      BlockPos pos = spot.pos();
      double dx = pos.x() - center.x();
      double dy = pos.y() - center.y();
      double dz = pos.z() - center.z();
      if (spot.world().equals(world.uid()) && (dx * dx) + (dy * dy) + (dz * dz) <= reach) {
        BlockRef block = world.blockAt(pos);
        if (keep.test(block)) {
          found.add(block);
        }
      }
    }
    return found;
  }

  void forget(UUID player) {
    placed.remove(player);
  }
}
