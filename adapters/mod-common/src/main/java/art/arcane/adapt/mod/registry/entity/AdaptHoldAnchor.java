package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.fidelity.hold.HoldBodies;
import art.arcane.adapt.mod.fidelity.hold.HoldBody;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** What a held creature or block rides while it is held; it sits at the holder's hand with the rider centred on it. */
public class AdaptHoldAnchor extends AdaptEntity {
    private boolean live;
    private @Nullable BlockState carried;

    public AdaptHoldAnchor(EntityType<? extends AdaptHoldAnchor> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    /** Lets the hold port spawn anchors. */
    public static void install() {
        HoldBodies.install(AdaptHoldAnchor::spawn);
    }

    private static Optional<HoldBody> spawn(Loc at) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptHoldAnchor anchor = new AdaptHoldAnchor(AdaptEntityTypes.HOLD_ANCHOR, level);
        anchor.setPos(at.x(), at.y(), at.z());
        anchor.live = true;
        if (!level.addFreshEntity(anchor)) {
            return Optional.empty();
        }
        return Optional.of(anchor.new Body());
    }

    @Override
    public EntityKind kind() {
        return EntityKind.HOLD_ANCHOR;
    }

    /** The block shown on the anchor while one is held; null for a creature. */
    public @Nullable BlockState carried() {
        return carried;
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel && !live) {
            discard();
        }
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        move.accept(passenger, getX(), getY() - passenger.getBbHeight() * 0.5D, getZ());
    }

    private final class Body implements HoldBody {
        @Override
        public EntityRef entity() {
            return ModRefs.entity(AdaptHoldAnchor.this);
        }

        @Override
        public boolean seat(EntityRef target) {
            Entity rider = ModRefs.entity(target);
            if (rider == null || rider instanceof ServerPlayer) {
                return false;
            }
            rider.stopRiding();
            return rider.startRiding(AdaptHoldAnchor.this);
        }

        @Override
        public void seatBlock(BlockStateRef state) {
            carried = ModRefs.state(state);
        }

        @Override
        public void moveTo(Vec3 hand) {
            setPos(hand.x(), hand.y(), hand.z());
        }

        @Override
        public void struggle(float value) {
        }

        @Override
        public void unseat() {
            ejectPassengers();
        }

        @Override
        public void discard() {
            live = false;
            if (!isRemoved()) {
                AdaptHoldAnchor.this.discard();
            }
        }
    }
}
