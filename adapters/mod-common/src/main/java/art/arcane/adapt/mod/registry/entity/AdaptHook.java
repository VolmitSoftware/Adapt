package art.arcane.adapt.mod.registry.entity;

import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.mod.fidelity.projectile.EntityFlightBody;
import art.arcane.adapt.mod.fidelity.projectile.FlightBodies;
import art.arcane.adapt.mod.fidelity.projectile.FlightBody;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

import java.util.Optional;

/** A hook on a rope. */
public class AdaptHook extends AdaptEntity {
    private boolean live;

    public AdaptHook(EntityType<? extends AdaptHook> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    /** Lets rope abilities spawn hooks. */
    public static void install() {
        FlightBodies.install(AdaptHook::spawn);
    }

    private static Optional<FlightBody> spawn(Loc at, Id style) {
        ServerLevel level = ModRefs.world(at.world());
        if (level == null) {
            return Optional.empty();
        }
        AdaptHook hook = new AdaptHook(AdaptEntityTypes.HOOK, level);
        hook.setPos(at.x(), at.y(), at.z());
        hook.style(style);
        hook.live = true;
        if (!level.addFreshEntity(hook)) {
            return Optional.empty();
        }
        return Optional.of(new EntityFlightBody(hook, (Vec3 point, Boolean place) -> {
        }));
    }

    @Override
    public EntityKind kind() {
        return EntityKind.HOOK;
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel && !live) {
            discard();
        }
    }
}
