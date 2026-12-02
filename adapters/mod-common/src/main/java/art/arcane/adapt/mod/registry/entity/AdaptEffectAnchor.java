package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.mod.fidelity.field.AnchorState;
import art.arcane.adapt.mod.fidelity.field.ModAnchorPort;
import art.arcane.adapt.mod.platform.data.NbtValues;
import art.arcane.adapt.platform.data.DataValue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** A positioned cue host that survives chunk reloads. Clients see its cue; the server keeps its channel and key. */
public class AdaptEffectAnchor extends AdaptEntity {
    private static final EntityDataAccessor<String> CUE = SynchedEntityData.defineId(AdaptEffectAnchor.class,
        EntityDataSerializers.STRING);
    private static final String STATE_KEY = "anchor";

    private AnchorState state;
    private boolean adopted;
    private String decodedFrom = "";
    private FxCue decoded;

    public AdaptEffectAnchor(EntityType<? extends AdaptEffectAnchor> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    public EntityKind kind() {
        return EntityKind.EFFECT_ANCHOR;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CUE, "");
    }

    public final AnchorState state() {
        return state;
    }

    /** Sets what the anchor holds; the port has already filed it. */
    public final void state(AnchorState value) {
        state = value;
        adopted = true;
        getEntityData().set(CUE, value.encodeCue());
    }

    /** The cue clients play here, or null before the server set one. */
    public final FxCue cue() {
        String encoded = getEntityData().get(CUE);
        if (!encoded.equals(decodedFrom)) {
            decoded = AnchorState.decodeCue(encoded);
            decodedFrom = encoded;
        }
        return decoded;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        if (state == null) {
            discard();
            return;
        }
        if (!adopted) {
            adopted = true;
            if (!ModAnchorPort.adopt(this)) {
                discard();
                return;
            }
        }
        if (ModAnchorPort.expired(this)) {
            discard();
        }
    }

    @Override
    public boolean shouldBeSaved() {
        return state != null && state.persistent() && super.shouldBeSaved();
    }

    @Override
    protected void readData(CompoundTag tag) {
        Tag stored = tag.get(STATE_KEY);
        DataValue value = stored == null ? null : NbtValues.fromTag(stored);
        if (value instanceof DataValue.StringValue text) {
            state = AnchorState.decode(text.value());
            if (state != null) {
                getEntityData().set(CUE, state.encodeCue());
            }
        }
    }

    @Override
    protected void writeData(CompoundTag tag) {
        if (state != null) {
            tag.put(STATE_KEY, NbtValues.toTag(new DataValue.StringValue(state.encode())));
        }
    }
}
