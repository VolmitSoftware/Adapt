package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.fidelity.projectile.EntityFlightBody;
import art.arcane.adapt.mod.fidelity.projectile.FlightBody;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A thrown block, or several moving as one rigid piece; it places itself on landing or drops as items. */
public class AdaptThrownBlock extends AdaptEntity {
    private boolean live;
    private final List<BlockStateRef> blocks = new ArrayList<>();
    private final List<Vec3> offsets = new ArrayList<>();

    public AdaptThrownBlock(EntityType<? extends AdaptThrownBlock> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    static Optional<FlightBody> spawn(List<BlockStateRef> blocks, List<Vec3> offsets, Loc at, Id style) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptThrownBlock thrown = new AdaptThrownBlock(AdaptEntityTypes.THROWN_BLOCK, level);
        thrown.setPos(at.x(), at.y(), at.z());
        thrown.style(style);
        thrown.blocks.addAll(blocks);
        thrown.offsets.addAll(offsets);
        if (!blocks.isEmpty()) {
            thrown.shownBlock(ModRefs.state(blocks.get(0)));
        }
        thrown.live = true;
        if (!level.addFreshEntity(thrown)) {
            return Optional.empty();
        }
        return Optional.of(new EntityFlightBody(thrown, thrown::land));
    }

    @Override
    public EntityKind kind() {
        return EntityKind.THROWN_BLOCK;
    }

    /** The block states in flight, each at the matching offset of {@link #offsets()}. */
    public List<BlockStateRef> blocks() {
        return List.copyOf(blocks);
    }

    public List<Vec3> offsets() {
        return List.copyOf(offsets);
    }

    private void land(Vec3 at, boolean place) {
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        for (int i = 0; i < blocks.size(); i++) {
            Vec3 point = at.add(offsets.get(i)).add(0.0D, 0.5D, 0.0D);
            BlockPos pos = BlockPos.containing(point.x(), point.y(), point.z());
            BlockRef target = ModRefs.block(level, pos);
            BlockStateRef state = blocks.get(i);
            if (place && target.isReplaceable() && !target.isLiquid()) {
                target.setState(state, true);
            } else {
                BlockState dropped = ModRefs.state(state);
                if (!dropped.isAir()) {
                    Block.popResource(level, pos, new ItemStack(dropped.getBlock()));
                }
            }
        }
        blocks.clear();
        offsets.clear();
        live = false;
        discard();
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel && !live) {
            discard();
        }
    }
}
