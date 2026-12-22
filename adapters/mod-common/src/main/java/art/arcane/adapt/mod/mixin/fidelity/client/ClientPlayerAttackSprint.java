package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.motion.MotionClient;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Skips the sprint stop and the 0.6 horizontal velocity cut of a sprinting hit by the local player while a granted
 * attack sprint kernel is armed. 26.x makes both calls in causeExtraKnockback, 1.21.1 inline in attack.
 */
@Mixin(Player.class)
public abstract class ClientPlayerAttackSprint {
    @WrapOperation(method = {"causeExtraKnockback", "attack"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"),
            require = 0)
    private void adapt$keepSpeed(Player player, Vec3 velocity, Operation<Void> original) {
        if (!keeps(player)) {
            original.call(player, velocity);
        }
    }

    @WrapOperation(method = {"causeExtraKnockback", "attack"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setSprinting(Z)V"), require = 0)
    private void adapt$keepSprint(Player player, boolean sprinting, Operation<Void> original) {
        if (sprinting || !keeps(player)) {
            original.call(player, sprinting);
        }
    }

    private static boolean keeps(Player player) {
        return player instanceof LocalPlayer && player.isSprinting() && MotionClient.keepsSprintOnAttack();
    }
}
