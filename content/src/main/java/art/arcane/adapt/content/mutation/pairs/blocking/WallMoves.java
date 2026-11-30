package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** Forwards the block events that could break, push or blow up a {@link TempWall}. */
abstract class WallMoves<C extends PairAbility.Config> extends PairAbility<C> {
  protected final TempWall wall = new TempWall();

  protected WallMoves(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void wallBreak(BlockBreakEvent e) {
    wall.guard(e);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void wallPiston(BlockPistonEvent e) {
    wall.guard(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void wallBlast(BlockExplodeEvent e) {
    wall.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void wallBlast(EntityExplodeEvent e) {
    wall.spare(e.blocks());
  }

  /** The blocks of a wall {@code width} wide and {@code height} tall, {@code ahead} blocks in front of the player. */
  protected static List<BlockRef> front(PlayerRef p, int width, int height, int ahead) {
    Vec3 look = p.location().direction().withY(0);
    BlockFace facing = Math.abs(look.x()) >= Math.abs(look.z()) ? (look.x() >= 0 ? BlockFace.EAST : BlockFace.WEST)
        : (look.z() >= 0 ? BlockFace.SOUTH : BlockFace.NORTH);
    BlockRef base = p.world().blockAt(p.location()).relative(facing, ahead);
    int sideX = facing == BlockFace.NORTH || facing == BlockFace.SOUTH ? 1 : 0;
    int sideZ = 1 - sideX;
    List<BlockRef> blocks = new ArrayList<>(width * height);
    int left = -(width - 1) / 2;
    for (int across = left; across < left + width; across++) {
      for (int up = 0; up < height; up++) {
        blocks.add(base.relative(across * sideX, up, across * sideZ));
      }
    }
    return blocks;
  }
}
