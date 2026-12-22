package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.architect.BlockRestore;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Which blocks of a build Home Guard treats as one piece, and which it never lets a blast break. */
final class HomeGuardPieces {
  private static final String SEPARATOR = ",";

  private HomeGuardPieces() {
  }

  /** Containers and blocks with block-entity data (signs, banners, heads, beds) keep their contents only unbroken. */
  static boolean keepsWhole(BlockRef block) {
    return block.blockEntityData() != null || block.blockInventory() != null;
  }

  /** The other half of a door, tall plant or bed, when it is still there; null for a one-block piece. */
  static @Nullable BlockRef partner(BlockRef block) {
    String half = block.state().property("half");
    if ("lower".equals(half) || "upper".equals(half)) {
      BlockRef other = block.relative(0, "lower".equals(half) ? 1 : -1, 0);
      return other.type().equals(block.type()) ? other : null;
    }
    String part = block.state().property("part");
    String facing = block.state().property("facing");
    if (part == null || facing == null || (!"head".equals(part) && !"foot".equals(part))) {
      return null;
    }
    int sign = "foot".equals(part) ? 1 : -1;
    BlockRef other = switch (facing) {
      case "north" -> block.relative(0, 0, -sign);
      case "south" -> block.relative(0, 0, sign);
      case "west" -> block.relative(-sign, 0, 0);
      case "east" -> block.relative(sign, 0, 0);
      default -> null;
    };
    return other != null && other.type().equals(block.type()) ? other : null;
  }

  /** Removes every block at one of {@code taken}'s positions from the blast list. */
  static void removeAll(List<BlockRef> blocks, Collection<BlockRef> taken) {
    Set<BlockPos> positions = new HashSet<>();
    for (BlockRef block : taken) {
      positions.add(block.pos());
    }
    blocks.removeIf((BlockRef block) -> positions.contains(block.pos()));
  }

  /** The middle of a rebuilt layer, at its height. */
  static Loc middle(List<BlockRestore.Saved> layer) {
    double x = 0D;
    double z = 0D;
    for (BlockRestore.Saved entry : layer) {
      x += entry.block().x() + 0.5D;
      z += entry.block().z() + 0.5D;
    }
    BlockRef first = layer.getFirst().block();
    return new Loc(first.world(), x / layer.size(), first.y(), z / layer.size());
  }

  /** A guard spot as text: world, then block x, y and z. */
  static String spotKey(@Nullable Loc spot) {
    return spot == null ? "" : spot.world().uid() + SEPARATOR + spot.blockX() + SEPARATOR + spot.blockY() + SEPARATOR + spot.blockZ();
  }

  static @Nullable Loc parseSpot(String key) {
    String[] parts = key.split(SEPARATOR);
    if (parts.length != 4) {
      return null;
    }
    try {
      WorldRef world = AdaptApi.platform().host().world(UUID.fromString(parts[0]));
      return world == null ? null
          : new Loc(world, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
    } catch (IllegalArgumentException malformed) {
      return null;
    }
  }
}
