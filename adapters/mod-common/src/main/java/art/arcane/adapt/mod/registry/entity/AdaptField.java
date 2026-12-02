package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.fidelity.field.FieldState;
import art.arcane.adapt.mod.fidelity.field.ModFieldPort;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** An area with a dome or volume and enter and leave hooks. The server's field drives it; it is never saved. */
public class AdaptField extends AdaptEntity {
    private static final EntityDataAccessor<String> STATE = SynchedEntityData.defineId(AdaptField.class,
        EntityDataSerializers.STRING);

    private String decodedFrom = "";
    private FieldState decoded = FieldState.NONE;

    public AdaptField(EntityType<? extends AdaptField> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    public EntityKind kind() {
        return EntityKind.FIELD;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, "");
    }

    public final FieldState state() {
        String encoded = getEntityData().get(STATE);
        if (!encoded.equals(decodedFrom)) {
            decoded = FieldState.decode(encoded);
            decodedFrom = encoded;
        }
        return decoded;
    }

    public final void state(FieldState state) {
        getEntityData().set(STATE, state.encode());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && !ModFieldPort.drives(this)) {
            discard();
        }
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        double reach = state().radius() + 96.0D;
        return distance < reach * reach;
    }
}
