package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Burrow's shaft seen from outside. Inside an Excavation mutation Burrow is fused into Landshaper, whose sneaking
 * shovel dig sinks the shaft, one block every two ticks, so its deepest shaft is done well inside
 * {@link #SETTLE_TICKS}.
 */
public final class Burrows {
  private static final Id WATER = Id.minecraft("water");
  static final int SETTLE_TICKS = 40;
  static final int MAX_DEPTH = 32;
  private static final double LOW_FLOOR = 0.5D;

  private Burrows() {
  }

  /** A dug shaft: its column, the dug top and the lowest dug block. */
  public record Shaft(UUID world, int x, int z, int topY, int bottomY) {
    public int depth() {
      return (topY - bottomY) + 1;
    }

    /**
     * Whether {@code at} stands inside the shaft, its feet anywhere from the floor to the top. Feet on a floor lower
     * than a full block, such as soul sand or mud, sit inside the floor block and still count.
     */
    public boolean holds(Loc at) {
      return at.world().uid().equals(world) && at.blockX() == x && at.blockZ() == z && at.y() > bottomY - LOW_FLOOR
          && at.blockY() <= topY + 1;
    }

    /** Whether {@code at} stands on the floor of the shaft. */
    public boolean atBottom(Loc at) {
      return holds(at) && at.blockY() <= bottomY + 1;
    }

    BlockRef top(WorldRef in) {
      return in.blockAt(x, topY, z);
    }

    BlockRef bottom(WorldRef in) {
      return in.blockAt(x, bottomY, z);
    }
  }

  /**
   * The block a shaft starts from when {@code e} is a sneaking shovel dig that sinks one: Landshaper's shaft, which
   * carries Burrow inside an Excavation mutation; null otherwise.
   */
  static @Nullable BlockRef sunk(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || BonusBreaks.isActive(player) || !player.isSneaking()
        || ShovelInHand.resolve(player) == null || !ExcavationBlocks.isShovelable(e.block().type())
        || Digging.level(Landshaper.ID, Landshaper.class, player) <= 0) {
      return null;
    }
    return e.block();
  }

  /**
   * The shaft dug down from {@code top}: the run of open cells below it, or null when nothing below the top was dug.
   * Water counts as open, since a shaft dug under water floods within a few ticks.
   */
  static @Nullable Shaft measure(BlockRef top) {
    if (!open(top) || !open(top.relative(BlockFace.DOWN))) {
      return null;
    }
    int bottom = top.y();
    int floor = top.world().minHeight();
    for (int depth = 1; depth < MAX_DEPTH && bottom - 1 > floor; depth++) {
      if (!open(top.world().blockAt(top.x(), bottom - 1, top.z()))) {
        break;
      }
      bottom--;
    }
    return new Shaft(top.world().uid(), top.x(), top.z(), top.y(), bottom);
  }

  /**
   * Runs {@code then} with the finished shaft once Burrow is done digging from {@code top}; nothing when the click
   * dug nothing.
   */
  public static void afterDig(PlayerRef player, BlockRef top, Consumer<Shaft> then) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!open(top)) {
        return;
      }
      AdaptApi.scheduler().runEntity(player, () -> {
        Shaft shaft = measure(top);
        if (shaft != null && player.isOnline()) {
          then.accept(shaft);
        }
      }, SETTLE_TICKS);
    }, 1L);
  }

  private static boolean open(BlockRef block) {
    return block.isAir() || WATER.equals(block.type());
  }
}
