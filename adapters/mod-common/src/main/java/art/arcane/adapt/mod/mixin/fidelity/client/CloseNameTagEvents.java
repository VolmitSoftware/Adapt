package art.arcane.adapt.mod.mixin.fidelity.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A named mob whose tag only shows under the crosshair, such as a bound golem, draws that tag across the whole view
 * when its owner works on it up close. Within {@link #CLOSE} blocks of the local player the tag stays hidden; anyone
 * farther away still sees it.
 */
@Mixin(MobRenderer.class)
public abstract class CloseNameTagEvents {
    private static final double CLOSE = 4.0D;

    @Inject(method = "shouldShowName(Lnet/minecraft/world/entity/Mob;D)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$hideCloseTag(Mob mob, double distanceSq, CallbackInfoReturnable<Boolean> callback) {
        if (adapt$close(mob)) {
            callback.setReturnValue(false);
        }
    }

    private static boolean adapt$close(Mob mob) {
        Player viewer = Minecraft.getInstance().player;
        return viewer != null && !mob.isCustomNameVisible() && mob.distanceToSqr(viewer) < CLOSE * CLOSE;
    }
}
