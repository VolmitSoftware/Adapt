package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.BreakOrder;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;

/** Collects and breaks the plane of blocks around a mined block, oriented by the miner's facing. */
public final class PickaxeBore {
  public static final Set<Id> STONE = Set.of(
      Id.minecraft("stone"), Id.minecraft("cobblestone"), Id.minecraft("mossy_cobblestone"),
      Id.minecraft("deepslate"), Id.minecraft("cobbled_deepslate"), Id.minecraft("tuff"),
      Id.minecraft("calcite"), Id.minecraft("andesite"), Id.minecraft("diorite"), Id.minecraft("granite"));
  private static final int[] SINGLE = {0};
  private static final int WAVE_TICKS = 6;
  private static final int[] PAIR = {0, 1};
  private static final int[] TRIPLE = {-1, 0, 1};
  private static final float STEEP_PITCH = 60F;

  private PickaxeBore() {
  }

  /** A width of 1 or 3, centred, and a height of 2 (upward) or 3 (centred); the origin is left out. */
  public static List<BlockRef> plane(Adaptation<?> owner, PlayerRef player, BlockRef origin, int width, int height,
                                     Predicate<Id> boreable) {
    List<BlockRef> targets = new ArrayList<>(8);
    int[] wOffsets = width == 1 ? SINGLE : TRIPLE;
    int[] hOffsets = height == 2 ? PAIR : TRIPLE;
    Loc location = player.location();
    BlockFace facing = facing(location.yaw());
    float pitch = location.pitch();
    boolean steep = pitch > STEEP_PITCH || pitch < -STEEP_PITCH;
    int fx = facing.dx();
    int fz = facing.dz();
    boolean widthOnX = fz != 0;
    for (int h : hOffsets) {
      for (int w : wOffsets) {
        if (h == 0 && w == 0) {
          continue;
        }

        BlockRef b;
        if (steep) {
          b = origin.relative((h * fx) - (w * fz), 0, (h * fz) + (w * fx));
        } else {
          b = origin.relative(widthOnX ? w : 0, h, widthOnX ? 0 : w);
        }

        Loc blockLocation = b.location();
        if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(blockLocation))
            || !boreable.test(b.type())) {
          continue;
        }

        if (!owner.canBlockBreak(player, blockLocation)) {
          continue;
        }

        targets.add(b);
      }
    }

    return targets;
  }

  /** Whether the bore can go ahead a tick after the origin broke: the origin is gone and the player still mines. */
  public static boolean ready(Adaptation<?> owner, PlayerRef player, BlockRef origin, Id originType) {
    return player.isOnline()
        && player.world().uid().equals(origin.world().uid())
        && (!AdaptApi.scheduler().isRegionized()
        || (AdaptApi.scheduler().owns(player) && AdaptApi.scheduler().owns(origin.location())))
        && !origin.type().equals(originType)
        && ItemKinds.isPickaxe(player.inventory().mainHand())
        && owner.getActiveLevel(player) > 0;
  }

  /**
   * Breaks the accepted targets while a pickaxe stays in hand; {@code crumble} sees each target, with its index, just
   * before it breaks. Returns the blocks broken.
   */
  public static int breakTargets(Adaptation<?> owner, PlayerRef player, List<BlockRef> targets, Predicate<Id> accepts,
                                 int durabilityPerBlock, ObjIntConsumer<BlockRef> crumble) {
    return breakTargets(owner, player, targets, accepts, durabilityPerBlock, crumble, (int broken) -> {
    });
  }

  /**
   * As {@link #breakTargets(Adaptation, PlayerRef, List, Predicate, int, ObjIntConsumer)}; {@code done} gets the blocks
   * broken once the last one broke. Where the face breaks as a staged wave that is a few ticks later and the returned
   * count is the blocks queued.
   */
  public static int breakTargets(Adaptation<?> owner, PlayerRef player, List<BlockRef> targets, Predicate<Id> accepts,
                                 int durabilityPerBlock, ObjIntConsumer<BlockRef> crumble, IntConsumer done) {
    if (BreakWavePort.current().available() && !targets.isEmpty()) {
      List<BlockRef> ordered = BreakOrder.spiral(targets, BlockRef::pos, spiralCentre(targets));
      List<BlockRef> accepted = new ArrayList<>(ordered.size());
      for (BlockRef target : ordered) {
        if (accepts.test(target.type()) && owner.canBlockBreak(player, target.location())) {
          accepted.add(target);
        }
      }
      int[] index = {0, 0};
      if (AxeFidelity.wave(player, accepted, WAVE_TICKS, (BlockRef target) -> {
        if (ItemKinds.isPickaxe(player.inventory().mainHand()) && accepts.test(target.type())
            && owner.canBlockBreak(player, target.location())) {
          crumble.accept(target, index[0]);
          if (BonusBreaks.breakBlock(player, target, durabilityPerBlock)) {
            index[1]++;
          }
        }
        index[0]++;
      }, () -> done.accept(index[1]))) {
        return accepted.size();
      }
    }
    int index = 0;
    int broken = 0;
    for (BlockRef target : targets) {
      if (!ItemKinds.isPickaxe(player.inventory().mainHand())) {
        break;
      }
      Loc location = target.location();
      if ((AdaptApi.scheduler().isRegionized()
          && (!AdaptApi.scheduler().owns(player) || !AdaptApi.scheduler().owns(location)))
          || !accepts.test(target.type())
          || !owner.canBlockBreak(player, location)) {
        index++;
        continue;
      }

      crumble.accept(target, index);
      if (BonusBreaks.breakBlock(player, target, durabilityPerBlock)) {
        broken++;
      }
      index++;
    }
    done.accept(broken);
    return broken;
  }

  /** The middle of a bore face: the rounded mean of its blocks, which is the struck block for a centred plane. */
  public static BlockPos spiralCentre(List<BlockRef> targets) {
    long x = 0L;
    long y = 0L;
    long z = 0L;
    for (BlockRef target : targets) {
      x += target.x();
      y += target.y();
      z += target.z();
    }
    int n = Math.max(1, targets.size());
    return new BlockPos((int) Math.round((double) x / n), (int) Math.round((double) y / n), (int) Math.round((double) z / n));
  }

  /** The direction a bore travels from {@code view}: down or up past a 60 degree pitch, else the horizontal facing. */
  public static BlockFace travel(Loc view) {
    float pitch = view.pitch();
    if (pitch > STEEP_PITCH) {
      return BlockFace.DOWN;
    }
    if (pitch < -STEEP_PITCH) {
      return BlockFace.UP;
    }
    return facing(view.yaw());
  }

  public static BlockFace facing(float yaw) {
    return switch (((int) Math.floor((yaw / 90.0D) + 0.5D)) & 3) {
      case 0 -> BlockFace.SOUTH;
      case 1 -> BlockFace.WEST;
      case 2 -> BlockFace.NORTH;
      default -> BlockFace.EAST;
    };
  }
}
