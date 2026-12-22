package art.arcane.adapt.mod.event;

import art.arcane.adapt.mod.event.block.IgniteHooks;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** With no server or listeners the new hooks leave vanilla behaviour untouched. */
class NewEventHooksTest {
    @Test
    void igniteOutsideAServerLevelIsNeverCancelled() {
        assertFalse(IgniteHooks.igniting(null, BlockPos.ZERO, BlockIgniteEvent.Cause.FLINT, null));
    }

    @Test
    void aFireUpdatingItsOwnAgeIsNotASpread() {
        BlockPos pos = new BlockPos(4, 64, -2);
        assertFalse(IgniteHooks.fireSpreading(null, pos, new BlockPos(4, 64, -2), null));
    }

    @Test
    void spreadWithoutListenersIsNotCancelled() {
        assertFalse(IgniteHooks.spreading(null, BlockPos.ZERO, BlockPos.ZERO.above(), null));
    }

    @Test
    void playerHooksPassThroughWithoutAServerPlayer() {
        assertEquals(100, PlayerHooks.shieldDisabling(null, null, 100));
        assertEquals(7, PlayerHooks.mending(null, null, 7));
        assertFalse(PlayerHooks.bucketFilling(null, BlockPos.ZERO, null));
        PlayerHooks.riptide(null, null);
    }

    @Test
    void aRollWithoutAFillLeavesTheItems() {
        List<net.minecraft.world.item.ItemStack> items = new ArrayList<>();
        LootHooks.filling(null);
        LootHooks.rolled(items);
        assertTrue(items.isEmpty());
    }
}
