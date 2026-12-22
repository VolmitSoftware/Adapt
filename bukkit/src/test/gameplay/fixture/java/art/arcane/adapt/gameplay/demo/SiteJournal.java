package art.arcane.adapt.gameplay.demo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.BlockData;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.block.FluidLevelChangeEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.MoistureChangeEvent;
import org.bukkit.event.block.SpongeAbsorbEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * While a site is current, records the first original block data of every cell of the site's world outside V that a
 * natural or entity-driven change touches, so a restore can put it back. Changes inside V are the snapshot's business.
 */
final class SiteJournal implements Listener {
    static final int OVERFLOW = 100_000;

    private World world;
    private DemoSite.Box volume;
    private DemoSite.Box ringOuter;
    private final Map<Long, BlockData> originals = new LinkedHashMap<>();
    private boolean ringTouched;
    private boolean overflow;

    void begin(SiteSnapshot snapshot) {
        world = snapshot.world();
        volume = snapshot.volume();
        ringOuter = snapshot.ringOuter();
        clear();
    }

    void stop() {
        world = null;
        clear();
    }

    boolean ringTouched() {
        return ringTouched;
    }

    boolean overflowed() {
        return overflow;
    }

    int size() {
        return originals.size();
    }

    /** Puts every journaled cell back and clears the journal; returns the number of cells replayed. */
    int replay() {
        if (world == null) {
            return 0;
        }
        int replayed = 0;
        for (Map.Entry<Long, BlockData> entry : originals.entrySet()) {
            long key = entry.getKey();
            world.getBlockAt(unpackX(key), unpackY(key), unpackZ(key)).setBlockData(entry.getValue(), false);
            replayed++;
        }
        clear();
        return replayed;
    }

    private void clear() {
        originals.clear();
        ringTouched = false;
        overflow = false;
    }

    void record(Block block) {
        if (world == null || block == null || !block.getWorld().equals(world)) {
            return;
        }
        int x = block.getX();
        int y = block.getY();
        int z = block.getZ();
        if (volume.contains(x, y, z)) {
            return;
        }
        if (originals.size() >= OVERFLOW) {
            overflow = true;
            return;
        }
        if (originals.putIfAbsent(pack(x, y, z), block.getBlockData()) == null && ringOuter.contains(x, y, z)) {
            ringTouched = true;
        }
    }

    private void recordStates(List<BlockState> states) {
        if (world == null) {
            return;
        }
        for (BlockState state : states) {
            if (state.getWorld().equals(world)) {
                record(world.getBlockAt(state.getX(), state.getY(), state.getZ()));
            }
        }
    }

    private void recordBlocks(List<Block> blocks) {
        if (world == null) {
            return;
        }
        for (Block block : blocks) {
            record(block);
        }
    }

    /** x and z in 26 bits each, y in 12, two's complement; covers every Minecraft world. */
    static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFFL);
    }

    static int unpackX(long key) {
        return (int) (key >> 38);
    }

    static int unpackZ(long key) {
        return (int) (key << 26 >> 38);
    }

    static int unpackY(long key) {
        return (int) (key << 52 >> 52);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void flow(BlockFromToEvent event) {
        record(event.getToBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void burn(BlockBurnEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spread(BlockSpreadEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void form(BlockFormEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void entityForm(EntityBlockFormEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void fade(BlockFadeEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void decay(LeavesDecayEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void grow(BlockGrowEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void structureGrow(StructureGrowEvent event) {
        recordStates(event.getBlocks());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void sponge(SpongeAbsorbEvent event) {
        recordStates(event.getBlocks());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void fluidLevel(FluidLevelChangeEvent event) {
        record(event.getBlock());
    }

    /** Not in the contract's list; farmland drying or wetting outside V would otherwise show up as a dirty ring. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void moisture(MoistureChangeEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void ignite(BlockIgniteEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void entityChange(EntityChangeBlockEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void entityExplode(EntityExplodeEvent event) {
        recordBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void blockExplode(BlockExplodeEvent event) {
        record(event.getBlock());
        recordBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void physics(BlockPhysicsEvent event) {
        if (world == null) {
            return;
        }
        Block block = event.getBlock();
        if (block.getWorld().equals(world) && !volume.contains(block.getX(), block.getY(), block.getZ()) && block.getType().hasGravity()) {
            record(block);
        }
    }
}
