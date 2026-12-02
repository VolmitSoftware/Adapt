package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.fidelity.projectile.EntityFlightBody;
import art.arcane.adapt.mod.fidelity.projectile.FlightBodies;
import art.arcane.adapt.mod.fidelity.projectile.FlightBody;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Optional;

/** A thrown item with spin, arc, pierce and return flight. */
public class AdaptThrownItem extends AdaptEntity {
    private boolean live;
    private ItemStack item = ItemStack.EMPTY;

    public AdaptThrownItem(EntityType<? extends AdaptThrownItem> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    /** Lets the thrown port spawn thrown items and thrown blocks. */
    public static void install() {
        FlightBodies.install(new FlightBodies.ThrownFactory() {
            @Override
            public Optional<FlightBody> item(ItemRef item, Loc at, Id style) {
                return spawn(item, at, style);
            }

            @Override
            public Optional<FlightBody> blocks(List<BlockStateRef> blocks, List<Vec3> offsets, Loc at, Id style) {
                return AdaptThrownBlock.spawn(blocks, offsets, at, style);
            }
        });
    }

    private static Optional<FlightBody> spawn(ItemRef item, Loc at, Id style) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptThrownItem thrown = new AdaptThrownItem(AdaptEntityTypes.THROWN_ITEM, level);
        thrown.setPos(at.x(), at.y(), at.z());
        thrown.style(style);
        thrown.item = ModRefs.item(item).copy();
        thrown.shownItem(thrown.item);
        thrown.live = true;
        if (!level.addFreshEntity(thrown)) {
            return Optional.empty();
        }
        return Optional.of(new EntityFlightBody(thrown, (Vec3 point, Boolean place) -> {
        }));
    }

    @Override
    public EntityKind kind() {
        return EntityKind.THROWN_ITEM;
    }

    /** The item in flight. */
    public ItemStack item() {
        return item;
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel && !live) {
            discard();
        }
    }
}
