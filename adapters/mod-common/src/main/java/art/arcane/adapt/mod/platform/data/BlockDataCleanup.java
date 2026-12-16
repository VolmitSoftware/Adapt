package art.arcane.adapt.mod.platform.data;

import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.Cancellable;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;

/**
 * Drops the data of blocks that a break or an explosion removed, once every handler has seen the event, so a handler
 * that reads the data of the block being broken (a scarecrow returning its tool) still finds it. Protection probes and
 * cancelled events remove nothing, so they keep their data.
 */
public final class BlockDataCleanup {
    private BlockDataCleanup() {
    }

    /** Called after {@code event} went through the whole bus. */
    public static void settled(AdaptEvent event) {
        if (event.protectionProbe() || (event instanceof Cancellable cancellable && cancellable.isCancelled())) {
            return;
        }
        if (event instanceof BlockBreakEvent broken) {
            clear(List.of(broken.block()));
        } else if (event instanceof BlockExplodeEvent exploded) {
            clear(exploded.blocks());
        } else if (event instanceof EntityExplodeEvent exploded) {
            clear(exploded.blocks());
        } else if (event instanceof BlockPistonEvent piston) {
            move(piston);
        }
    }

    /** Move marks such as spent ore chips with their blocks, even when source and destination rows overlap. */
    private static void move(BlockPistonEvent piston) {
        record Move(BlockRef from, NbtDataHolder to, CompoundTag data) {}
        List<Move> moves = new ArrayList<>();
        for (BlockRef block : piston.blocks()) {
            if (block.data() instanceof NbtDataHolder source) {
                CompoundTag snapshot = source.snapshot();
                if (snapshot != null && block.relative(piston.movement()).data() instanceof NbtDataHolder target) {
                    moves.add(new Move(block, target, snapshot));
                }
            }
        }
        for (Move move : moves) {
            clear(move.from());
        }
        for (Move move : moves) {
            move.to().merge(move.data());
        }
    }

    private static void clear(List<BlockRef> blocks) {
        for (BlockRef block : blocks) {
            clear(block);
        }
    }

    private static void clear(BlockRef block) {
        if (block.hasData()) {
            for (Id key : block.data().keys()) {
                block.data().remove(key);
            }
        }
    }
}
