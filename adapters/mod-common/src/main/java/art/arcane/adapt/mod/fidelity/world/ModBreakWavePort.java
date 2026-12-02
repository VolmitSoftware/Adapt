package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Staged breaking: paces the server breaks and sends the wave to tracking clients. */
public final class ModBreakWavePort implements BreakWavePort {
    private static final int MAX_BLOCKS = 512;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean start(PlayerRef breaker, List<BlockRef> ordered, BreakWaveSpec spec) {
        if (ordered == null || ordered.isEmpty() || spec == null || ordered.size() > MAX_BLOCKS) {
            return false;
        }
        List<BlockRef> blocks = new ArrayList<>(ordered.size());
        List<BlockPos> positions = new ArrayList<>(ordered.size());
        for (BlockRef block : ordered) {
            if (block != null) {
                blocks.add(block);
                positions.add(block.pos());
            }
        }
        if (blocks.isEmpty()) {
            return false;
        }
        int breakerId = breaker == null ? FxFrame.NO_ENTITY : breaker.entityId();
        WorldUiViewers.send(blocks.get(0).location(), WorldUiViewers.RANGE,
                new FxFrame.BreakWave(breakerId, List.copyOf(positions), spec.blocksPerTick(), spec.stageTicks()),
                FxPriority.GAMEPLAY);
        AtomicInteger remaining = new AtomicInteger(blocks.size());
        for (int index = 0; index < blocks.size(); index++) {
            BlockRef block = blocks.get(index);
            int delay = (index / spec.blocksPerTick()) + spec.stageTicks();
            Runnable step = () -> {
                try {
                    breakOne(breaker, block, spec);
                } finally {
                    if (remaining.decrementAndGet() == 0 && spec.onDone() != null) {
                        spec.onDone().run();
                    }
                }
            };
            if (delay == 0 && Tasks.isOwnedByCurrentRegion(block.location())) {
                step.run();
            } else if (!Tasks.runAt(block.location(), step, Math.max(1, delay))) {
                if (remaining.decrementAndGet() == 0 && spec.onDone() != null) {
                    spec.onDone().run();
                }
            }
        }
        return true;
    }

    private static void breakOne(PlayerRef breaker, BlockRef block, BreakWaveSpec spec) {
        if (block.isAir()) {
            return;
        }
        if (spec.onBreak() != null) {
            spec.onBreak().accept(block);
            return;
        }
        if (breaker == null || !breaker.isOnline() || !block.world().equals(breaker.world())) {
            return;
        }
        ServerPlayer player = ModRefs.player(breaker);
        if (player != null) {
            player.gameMode.destroyBlock(ModRefs.pos(block.pos()));
        }
    }
}
