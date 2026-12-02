package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Tick scaling of block entities, random ticks, entities and the scheduled ticks of fluids. */
public final class ModTimePort implements TimePort {
    public static final Id EXEMPT = Id.adapt("time_exempt");
    public static final double MAX_FACTOR = 32.0D;
    private static final Id TRIAL_SPAWNER = Id.minecraft("trial_spawner");
    private static final int RANDOM_TICK_SPAN = 4096;
    private static final int FRAME_RANGE = 96;
    private static final int RESEND_TICKS = 20;
    private static final int FROZEN_RECHECK_TICKS = 10;
    private static final TagKey<Block> EXEMPT_BLOCKS = TagKey.create(Registries.BLOCK,
        ModConversions.identifier(EXEMPT));
    private static final TagKey<BlockEntityType<?>> EXEMPT_BLOCK_ENTITIES = TagKey.create(
        Registries.BLOCK_ENTITY_TYPE, ModConversions.identifier(EXEMPT));
    private static ModTimePort active;

    private final TickScaleLedger<BlockKey> blocks = new TickScaleLedger<>(MAX_FACTOR);
    private final TickScaleLedger<Entity> entities = new TickScaleLedger<>(MAX_FACTOR);
    private final List<FluidZone> fluids = new CopyOnWriteArrayList<>();
    private double fluidFactor = 1.0D;
    private boolean nested;
    private double cap;
    private long ticks;

    private record BlockKey(ServerLevel level, BlockPos pos) {
    }

    private record FluidZone(ServerLevel level, double x, double y, double z, double radius, double factor,
                             long until) {
        boolean covers(ServerLevel at, double px, double py, double pz) {
            double dx = px - x;
            double dy = py - y;
            double dz = pz - z;
            return at == level && dx * dx + dy * dy + dz * dz <= radius * radius;
        }
    }

    public ModTimePort() {
        active = this;
        ModHosts.onServerTick(this::tick);
        ModHosts.onServerStopping((MinecraftServer server) -> {
            blocks.clear();
            entities.clear();
            fluids.clear();
            cap = 0.0D;
        });
    }

    @Override
    public boolean blocksAvailable() {
        return true;
    }

    @Override
    public boolean entitiesAvailable() {
        return true;
    }

    @Override
    public boolean accelerate(BlockRef block, double factor, int ticks) {
        BlockKey key = key(block);
        if (key == null || factor < 1.0D || !key.level.isLoaded(key.pos)) {
            return false;
        }
        BlockState state = key.level.getBlockState(key.pos);
        BlockEntity entity = key.level.getBlockEntity(key.pos);
        if (exempt(state, entity) || !ticks(key.level, state, entity)) {
            return false;
        }
        blocks.set(key, Math.min(factor, cap()), Math.max(1, ticks));
        return true;
    }

    /** The configured ceiling, read once per server run. */
    private double cap() {
        if (cap <= 0.0D) {
            cap = TimeSettings.maxFactor();
        }
        return cap;
    }

    @Override
    public double factor(BlockRef block) {
        BlockKey key = key(block);
        return key == null ? 1.0D : blocks.factor(key);
    }

    @Override
    public boolean exempt(BlockRef block) {
        BlockKey key = key(block);
        if (key == null || !key.level.isLoaded(key.pos)) {
            return false;
        }
        return exempt(key.level.getBlockState(key.pos), key.level.getBlockEntity(key.pos));
    }

    @Override
    public boolean scale(EntityRef entity, double factor, int ticks) {
        Entity handle = ModRefs.entity(entity);
        if (handle == null || handle.isRemoved() || handle instanceof Player || factor < 0.0D) {
            return false;
        }
        double kept = entities.set(handle, Math.min(factor, cap()), ticks);
        announce(handle, kept, kept == 1.0D ? 0 : entities.remaining(handle));
        return true;
    }

    @Override
    public double factor(EntityRef entity) {
        Entity handle = ModRefs.entity(entity);
        return handle == null ? 1.0D : entities.factor(handle);
    }

    @Override
    public void clear(EntityRef entity) {
        Entity handle = ModRefs.entity(entity);
        if (handle != null && entities.scaled(handle)) {
            entities.clear(handle);
            announce(handle, 1.0D, 0);
        }
    }

    @Override
    public boolean scaleFluids(Loc center, double radius, double factor, int ticks) {
        ServerLevel level = center == null ? null : ModRefs.world(center.world());
        if (level == null || radius <= 0.0D || factor < 0.0D || !Double.isFinite(factor) || ticks <= 0) {
            return false;
        }
        fluids.removeIf((FluidZone zone) -> zone.level() == level && zone.x() == center.x() && zone.y() == center.y()
            && zone.z() == center.z());
        fluids.add(new FluidZone(level, center.x(), center.y(), center.z(), radius, Math.min(factor, cap()),
            ticks + this.ticks));
        return true;
    }

    @Override
    public double fluidFactor(Loc at) {
        ServerLevel level = at == null ? null : ModRefs.world(at.world());
        return level == null ? 1.0D : fluidFactor(level, at.x(), at.y(), at.z());
    }

    private double fluidFactor(ServerLevel level, double x, double y, double z) {
        for (int index = fluids.size() - 1; index >= 0; index--) {
            FluidZone zone = fluids.get(index);
            if (zone.until() > ticks && zone.covers(level, x, y, z)) {
                return zone.factor();
            }
        }
        return 1.0D;
    }

    /**
     * Called before a scheduled fluid tick; true skips it. A stopped fluid checks again a little later, a sped up one
     * schedules its next ticks sooner, a slowed one later, until {@link #fluidTicked()}.
     */
    public static boolean tickFluid(ServerLevel level, BlockPos pos, Fluid fluid) {
        ModTimePort port = active;
        if (port == null || port.fluids.isEmpty()) {
            return false;
        }
        double factor = port.fluidFactor(level, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        if (factor <= 0.0D) {
            level.scheduleTick(pos, fluid, FROZEN_RECHECK_TICKS);
            return true;
        }
        port.fluidFactor = factor;
        return false;
    }

    public static void fluidTicked() {
        ModTimePort port = active;
        if (port != null) {
            port.fluidFactor = 1.0D;
        }
    }

    /** The delay of the fluid tick being scheduled, scaled while a scaled fluid ticks. */
    public static int fluidDelay(int delay) {
        ModTimePort port = active;
        if (port == null || port.fluidFactor == 1.0D || port.fluidFactor <= 0.0D) {
            return delay;
        }
        return Math.max(1, (int) Math.round(delay / port.fluidFactor));
    }

    /** Called at the head of each natural entity tick; true skips the tick. */
    public static boolean tickEntity(ServerLevel level, Entity entity) {
        ModTimePort port = active;
        if (port == null || port.nested || port.entities.isEmpty() || !port.entities.scaled(entity)) {
            return false;
        }
        int runs = port.entities.advance(entity);
        if (runs <= 0) {
            return true;
        }
        if (runs > 1) {
            port.nested = true;
            try {
                for (int index = 1; index < runs && !entity.isRemoved(); index++) {
                    level.tickNonPassenger(entity);
                }
            } finally {
                port.nested = false;
            }
        }
        return entity.isRemoved();
    }

    private void tick(MinecraftServer server) {
        ticks++;
        if (!fluids.isEmpty()) {
            fluids.removeIf((FluidZone zone) -> zone.until() <= ticks);
        }
        if (!blocks.isEmpty()) {
            tickBlocks();
        }
        if (!entities.isEmpty()) {
            entities.sweep((Entity entity) -> entity.isRemoved());
            if (ticks % RESEND_TICKS == 0) {
                for (Entity entity : entities.keys()) {
                    announce(entity, entities.factor(entity), entities.remaining(entity));
                }
            }
        }
    }

    private void tickBlocks() {
        for (BlockKey key : blocks.keys()) {
            int runs = blocks.advance(key);
            if (!key.level.isLoaded(key.pos)) {
                continue;
            }
            BlockState state = key.level.getBlockState(key.pos);
            BlockEntity entity = key.level.getBlockEntity(key.pos);
            if (!ticks(key.level, state, entity)) {
                blocks.clear(key);
                continue;
            }
            for (int index = 1; index < runs; index++) {
                if (!runOnce(key, state, entity)) {
                    blocks.clear(key);
                    break;
                }
                state = key.level.getBlockState(key.pos);
                entity = key.level.getBlockEntity(key.pos);
            }
        }
    }

    private static boolean runOnce(BlockKey key, BlockState state, BlockEntity entity) {
        if (entity != null && !entity.isRemoved()) {
            BlockEntityTicker<BlockEntity> ticker = ticker(key.level, state, entity);
            if (ticker != null) {
                ticker.tick(key.level, key.pos, state, entity);
            }
        }
        BlockState now = key.level.getBlockState(key.pos);
        if (now.isRandomlyTicking() && key.level.getRandom().nextInt(RANDOM_TICK_SPAN) < RandomTicks.speed(key.level)) {
            now.randomTick(key.level, key.pos, key.level.getRandom());
        }
        return now.getBlock() == state.getBlock();
    }

    @SuppressWarnings("unchecked")
    private static BlockEntityTicker<BlockEntity> ticker(Level level, BlockState state, BlockEntity entity) {
        return state.getTicker(level, (BlockEntityType<BlockEntity>) entity.getType());
    }

    private static boolean ticks(Level level, BlockState state, BlockEntity entity) {
        return state.isRandomlyTicking() || (entity != null && ticker(level, state, entity) != null);
    }

    private static boolean exempt(BlockState state, BlockEntity entity) {
        if (BuiltInRegistries.BLOCK.wrapAsHolder(state.getBlock()).is(EXEMPT_BLOCKS)) {
            return true;
        }
        if (entity == null) {
            return false;
        }
        if (entity instanceof SpawnerBlockEntity) {
            return true;
        }
        BlockEntityType<?> type = entity.getType();
        Id id = ModConversions.id(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type));
        return id.equals(TRIAL_SPAWNER) || BuiltInRegistries.BLOCK_ENTITY_TYPE.wrapAsHolder(type).is(EXEMPT_BLOCK_ENTITIES);
    }

    private static BlockKey key(BlockRef block) {
        if (block == null) {
            return null;
        }
        ServerLevel level = ModRefs.world(block.world());
        return level == null ? null : new BlockKey(level, ModRefs.pos(block.pos()));
    }

    private static void announce(Entity entity, double factor, int remaining) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        FxFrame.TickScale frame = new FxFrame.TickScale(entity.getId(), factor, remaining);
        double range = (double) FRAME_RANGE * FRAME_RANGE;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(entity) <= range && FidelityChannels.has(player.getUUID(), FidelityProtocol.FX_CUES)) {
                FidelityChannels.send(player.getUUID(), frame, FxPriority.GAMEPLAY);
            }
        }
    }
}
