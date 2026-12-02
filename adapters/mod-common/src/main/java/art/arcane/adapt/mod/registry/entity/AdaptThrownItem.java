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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/** A thrown item with spin, arc, pierce and return flight. */
public class AdaptThrownItem extends AdaptEntity {
    private boolean live;
    private ItemStack item = ItemStack.EMPTY;
    private final KeptItem keeps = new KeptItem();

    public AdaptThrownItem(EntityType<? extends AdaptThrownItem> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    /** Lets the thrown port spawn thrown items and thrown blocks. */
    public static void install() {
        FlightBodies.install(new FlightBodies.ThrownFactory() {
            @Override
            public Optional<FlightBody> item(ItemRef item, Loc at, Id style, @Nullable ItemRef keeps) {
                return spawn(item, at, style, keeps);
            }

            @Override
            public Optional<FlightBody> blocks(List<BlockStateRef> blocks, List<Vec3> offsets, Loc at, Id style,
                                               @Nullable ItemRef keeps) {
                return AdaptThrownBlock.spawn(blocks, offsets, at, style, keeps);
            }
        });
    }

    private static Optional<FlightBody> spawn(ItemRef item, Loc at, Id style, @Nullable ItemRef keeps) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptThrownItem thrown = new AdaptThrownItem(AdaptEntityTypes.THROWN_ITEM, level);
        thrown.setPos(at.x(), at.y(), at.z());
        thrown.style(style);
        thrown.item = ModRefs.item(item).copy();
        thrown.shownItem(thrown.item);
        thrown.keeps.set(keeps);
        thrown.live = true;
        if (!level.addFreshEntity(thrown)) {
            return Optional.empty();
        }
        return Optional.of(new EntityFlightBody(thrown, (Vec3 point, Boolean place) -> thrown.land()));
    }

    /** A thrown item that keeps a real item drops it where it comes to rest; others stay as they are. */
    private void land() {
        if (keeps.drop(this)) {
            live = false;
            discard();
        }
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
            keeps.drop(this);
            discard();
        }
    }

    @Override
    protected void readData(CompoundTag tag) {
        keeps.read(tag);
    }

    @Override
    protected void writeData(CompoundTag tag) {
        keeps.write(tag);
    }
}
