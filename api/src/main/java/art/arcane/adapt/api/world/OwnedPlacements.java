package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * The player who placed a block, kept in the world's block data beside the placement stamp. A mark is written when a
 * player places the block and cleared when the block breaks, burns, explodes, is washed away or changes into another
 * block; a piston carries it along. A broken owned block drops plain: the tag never travels to the item. Read on the
 * block's region thread.
 */
@ApiStatus.Experimental
public final class OwnedPlacements {
  private OwnedPlacements() {
  }

  /**
   * One placement: who placed it, when, the block type placed and a free {@code tag} an ability may set on the block
   * (0 until set).
   */
  public record Mark(UUID owner, long placedAtMillis, Id type, short tag) {
    public Mark {
      Objects.requireNonNull(owner, "owner");
      Objects.requireNonNull(type, "type");
    }
  }

  /** The block's placement mark, or null for a natural block or one placed by no player. */
  public static @Nullable Mark at(BlockRef block) {
    return Engine.bridge().world().ownedPlacement(Objects.requireNonNull(block, "block"));
  }

  /** Stores {@code tag} on the block's mark; does nothing when the block has no mark. */
  public static void setTag(BlockRef block, short tag) {
    Engine.bridge().world().setOwnedPlacementTag(Objects.requireNonNull(block, "block"), tag);
  }
}
