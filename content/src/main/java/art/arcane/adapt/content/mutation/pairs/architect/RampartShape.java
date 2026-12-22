package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Where Planted Rampart's cells go: straight across the facing, or along a finished chalk guide. */
final class RampartShape {
  private RampartShape() {
  }

  /** The straight wall: columns left to right across the facing, a block and a half ahead, each bottom row first. */
  static List<BlockRef> straight(Loc origin, Vec3 facing, int width, int height) {
    BlockRef middle = origin.world().blockAt(Loc.of(origin.world(), origin.position().add(facing.multiply(1.5D))).blockPos());
    int sideX = (int) -facing.z();
    int sideZ = (int) facing.x();
    List<BlockRef> columns = new ArrayList<>(width);
    for (int across = -(width / 2); across <= width / 2; across++) {
      columns.add(middle.relative(sideX * across, 0, sideZ * across));
    }
    return stack(columns, height);
  }

  /**
   * The rampart along the finished chalk guide on a wand in the hotbar or off hand: the run of {@code width} guide
   * columns centred on the one nearest the player, when that one is within {@code guideRange}; empty otherwise.
   */
  static List<BlockRef> guided(PlayerRef player, @Nullable ArchitectChalkLine chalk, int width, int height, double guideRange) {
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(player);
    if (wand == null || chalk == null || !player.world().uid().equals(wand.plan().worldId())) {
      return List.of();
    }
    List<ChalkWandItem.Point> path = new ArrayList<>();
    Set<Long> seen = new HashSet<>();
    for (ChalkWandItem.Point point : ArchitectChalkFill.path(wand.mode(), wand.plan(), chalk.arcRadiusLimit())) {
      if (seen.add((((long) point.x()) << 32) ^ (point.z() & 0xFFFFFFFFL))) {
        path.add(point);
      }
    }
    Loc at = player.location();
    double best = guideRange * guideRange;
    int nearest = -1;
    for (int index = 0; index < path.size(); index++) {
      ChalkWandItem.Point point = path.get(index);
      double dx = point.x() + 0.5D - at.x();
      double dy = point.y() - at.y();
      double dz = point.z() + 0.5D - at.z();
      double distance = (dx * dx) + (dy * dy) + (dz * dz);
      if (distance <= best) {
        best = distance;
        nearest = index;
      }
    }
    if (nearest < 0) {
      return List.of();
    }
    int to = Math.min(path.size(), Math.max(0, nearest - (width / 2)) + width);
    int from = Math.max(0, to - width);
    WorldRef world = player.world();
    List<BlockRef> columns = new ArrayList<>(width);
    for (ChalkWandItem.Point point : path.subList(from, to)) {
      columns.add(world.blockAt(point.x(), point.y(), point.z()));
    }
    return stack(columns, height);
  }

  /** Each column set on the ground near its cell and stacked {@code height} high, columns in order, bottom first. */
  private static List<BlockRef> stack(List<BlockRef> columns, int height) {
    List<BlockRef> cells = new ArrayList<>(columns.size() * height);
    for (BlockRef column : columns) {
      BlockRef base = ground(column);
      for (int up = 0; up < height; up++) {
        cells.add(base.relative(0, up, 0));
      }
    }
    return cells;
  }

  private static BlockRef ground(BlockRef cell) {
    if (!open(cell)) {
      return cell.relative(0, 1, 0);
    }
    BlockRef below = cell.relative(0, -1, 0);
    return open(below) && !open(below.relative(0, -1, 0)) ? below : cell;
  }

  private static boolean open(BlockRef cell) {
    return cell.isAir() || cell.isReplaceable();
  }
}
