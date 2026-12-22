package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Per-block records kept in the world's block data: crops an ability or bone meal ripened, which never pay as a natural
 * harvest, and what an Architect tool placement cost, so undo and erasers refund the paid share and never the block.
 * Both records end when the block breaks.
 */
@ApiStatus.Experimental
public final class GrownLedger {
  private GrownLedger() {
  }

  /** What one tool placement cost: who paid, the tool it was placed with and the items taken. */
  public record Build(UUID owner, Id tool, List<ItemRef> paid) {
    public Build {
      Objects.requireNonNull(owner, "owner");
      Objects.requireNonNull(tool, "tool");
      List<ItemRef> copies = new ArrayList<>(paid == null ? 0 : paid.size());
      if (paid != null) {
        for (ItemRef item : paid) {
          if (item != null && !item.isEmpty()) {
            copies.add(item.copy());
          }
        }
      }
      paid = List.copyOf(copies);
    }
  }

  /** Records what placing the block cost; replaces an earlier record at the block. */
  public static void recordBuild(BlockRef block, UUID owner, Id tool, List<ItemRef> paid) {
    Engine.bridge().world().recordBuild(Objects.requireNonNull(block, "block"), new Build(owner, tool, paid));
  }

  /** The block's build record, or null. Read it before breaking the block: the break ends it. */
  public static @Nullable Build build(BlockRef block) {
    return Engine.bridge().world().build(Objects.requireNonNull(block, "block"));
  }

  /** Drops the block's build record. */
  public static void forget(BlockRef block) {
    Engine.bridge().world().forgetBuild(Objects.requireNonNull(block, "block"));
  }

  /** Marks the crop as ripened by bone meal or an ability; kept until it is harvested or becomes another block. */
  public static void markGrown(BlockRef crop) {
    Engine.bridge().world().markGrown(Objects.requireNonNull(crop, "crop"));
  }

  /** Whether the crop was ripened by bone meal or an ability since it was planted. */
  public static boolean isGrown(BlockRef crop) {
    return Engine.bridge().world().isGrown(Objects.requireNonNull(crop, "crop"));
  }
}
