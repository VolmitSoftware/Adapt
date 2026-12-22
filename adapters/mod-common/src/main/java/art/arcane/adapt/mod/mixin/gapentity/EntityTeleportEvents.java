package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.entity.EntityLifeHooks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.Predicate;

/**
 * Endermen, chorus fruit and other self-teleports. 26.4 replaced randomTeleport(DDDZ) with overloads that
 * take a landing filter; the tag overload delegates to the predicate one, so each version posts once.
 */
@Mixin(LivingEntity.class)
public abstract class EntityTeleportEvents {
    @WrapMethod(method = "randomTeleport(DDDZ)Z", require = 0)
    private boolean adapt$teleporting(double x, double y, double z, boolean particles, Operation<Boolean> original) {
        Vec3 to = EntityLifeHooks.teleporting((LivingEntity) (Object) this, new Vec3(x, y, z));
        return to != null && original.call(to.x, to.y, to.z, particles);
    }

    @WrapMethod(method = "randomTeleport(DDDZLjava/util/function/Predicate;)Z", require = 0)
    private boolean adapt$teleportingOnto(double x, double y, double z, boolean particles, Predicate<BlockState> landing,
                                          Operation<Boolean> original) {
        Vec3 to = EntityLifeHooks.teleporting((LivingEntity) (Object) this, new Vec3(x, y, z));
        return to != null && original.call(to.x, to.y, to.z, particles, landing);
    }
}
