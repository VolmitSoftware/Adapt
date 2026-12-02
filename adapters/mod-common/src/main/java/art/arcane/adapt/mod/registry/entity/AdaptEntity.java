package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Base of the eight Adapt entity types. The style id is synced to clients, so one type serves every look and
 * behaviour of its kind. Subclasses keep their saved state in {@link #readData} and {@link #writeData}.
 */
public abstract class AdaptEntity extends Entity {
    private static final EntityDataAccessor<String> STYLE = SynchedEntityData.defineId(AdaptEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<ItemStack> SHOWN_ITEM = SynchedEntityData.defineId(AdaptEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<BlockState> SHOWN_BLOCK = SynchedEntityData.defineId(AdaptEntity.class, EntityDataSerializers.BLOCK_STATE);
    private static final EntityDataAccessor<Float> SPIN = SynchedEntityData.defineId(AdaptEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LINK = SynchedEntityData.defineId(AdaptEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> LINK_RATE = SynchedEntityData.defineId(AdaptEntity.class, EntityDataSerializers.FLOAT);
    private static final String STYLE_KEY = "adapt_style";
    private static final String DATA_KEY = "adapt_data";

    protected AdaptEntity(EntityType<? extends AdaptEntity> type, Level level) {
        super(type, level);
    }

    public abstract EntityKind kind();

    /** The style this entity is drawn and run as; the kind's plain style until one is set. */
    public final Id style() {
        Id parsed = Id.tryParse(getEntityData().get(STYLE));
        return parsed == null ? kind().id() : parsed;
    }

    public final void style(Id style) {
        getEntityData().set(STYLE, style.toString());
    }

    /** The item clients draw this entity as; empty when it draws none. */
    public final ItemStack shownItem() {
        return getEntityData().get(SHOWN_ITEM);
    }

    public final void shownItem(ItemStack item) {
        getEntityData().set(SHOWN_ITEM, item.copy());
    }

    /** The block clients draw this entity as; air when it draws none. */
    public final BlockState shownBlock() {
        return getEntityData().get(SHOWN_BLOCK);
    }

    public final void shownBlock(BlockState block) {
        getEntityData().set(SHOWN_BLOCK, block);
    }

    /** The spin angle in degrees clients turn a thrown item or block by. */
    public final float spin() {
        return getEntityData().get(SPIN);
    }

    public final void spin(float degrees) {
        getEntityData().set(SPIN, degrees % 360.0F);
    }

    /** The entity id this one follows, such as a bolt's homing target; -1 when none. */
    public final int link() {
        return getEntityData().get(LINK);
    }

    /** How hard this entity turns toward its link, in degrees per tick. */
    public final float linkRate() {
        return getEntityData().get(LINK_RATE);
    }

    public final void link(int entityId, float rate) {
        getEntityData().set(LINK, entityId);
        getEntityData().set(LINK_RATE, rate);
    }

    protected void readData(CompoundTag tag) {
    }

    protected void writeData(CompoundTag tag) {
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(STYLE, "");
        builder.define(SHOWN_ITEM, ItemStack.EMPTY);
        builder.define(SHOWN_BLOCK, Blocks.AIR.defaultBlockState());
        builder.define(SPIN, 0.0F);
        builder.define(LINK, -1);
        builder.define(LINK_RATE, 0.0F);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return struck(source, amount);
    }

    /** A hit on the server from {@code source}; true when the hit landed. */
    protected boolean struck(DamageSource source, float amount) {
        return struck(source.getEntity(), amount);
    }

    /** A hit on the server by {@code attacker}, which may be null; true when the hit landed. */
    protected boolean struck(Entity attacker, float amount) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        getEntityData().set(STYLE, input.getStringOr(STYLE_KEY, ""));
        input.read(DATA_KEY, CompoundTag.CODEC).ifPresent(this::readData);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        output.putString(STYLE_KEY, getEntityData().get(STYLE));
        CompoundTag data = new CompoundTag();
        writeData(data);
        if (!data.isEmpty()) {
            output.store(DATA_KEY, CompoundTag.CODEC, data);
        }
    }
}
