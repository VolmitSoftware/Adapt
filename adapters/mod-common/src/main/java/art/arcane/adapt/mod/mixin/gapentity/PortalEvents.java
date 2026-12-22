package art.arcane.adapt.mod.mixin.gapentity;

import art.arcane.adapt.mod.event.PlayerHooks;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.event.player.PlayerPortalEvent;
import art.arcane.adapt.platform.value.Loc;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PortalProcessor;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A player about to go through a nether or end portal. Cancelled: the player stays. The destination portal
 * is already placed when the event posts, so cancelling does not undo it.
 */
@Mixin(Entity.class)
public abstract class PortalEvents {
    @WrapOperation(method = "handlePortal", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/PortalProcessor;getPortalDestination(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/level/portal/TeleportTransition;"))
    private TeleportTransition adapt$portaling(PortalProcessor portal, ServerLevel level, Entity entity, Operation<TeleportTransition> original) {
        TeleportTransition transition = original.call(portal, level, entity);
        if (transition == null || !(entity instanceof ServerPlayer player)) {
            return transition;
        }
        Loc to = ModRefs.loc(transition.newLevel(), transition.position(), transition.yRot(), transition.xRot());
        PlayerPortalEvent event = PlayerHooks.portaling(player, to);
        if (event == null) {
            return transition;
        }
        if (event.isCancelled()) {
            return null;
        }
        Loc chosen = event.to();
        if (chosen == null || chosen.equals(to)) {
            return transition;
        }
        return new TeleportTransition(ModRefs.world(chosen.world()), new Vec3(chosen.x(), chosen.y(), chosen.z()),
            transition.deltaMovement(), chosen.yaw(), chosen.pitch(), transition.relatives(), transition.postTeleportTransition());
    }
}
