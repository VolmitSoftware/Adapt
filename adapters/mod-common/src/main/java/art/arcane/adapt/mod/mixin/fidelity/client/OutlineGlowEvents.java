package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.fx.VeilSelf;
import art.arcane.adapt.client.marks.MarkClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The vanilla glow outline on this client only: the veiled player's own faded body, and every entity a mark outlines
 * through walls.
 */
@Mixin(Minecraft.class)
public abstract class OutlineGlowEvents {
    @Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$outline(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        if (VeilSelf.shows(entity) || MarkClient.outline(entity.getId()) != MarkClient.NO_OUTLINE) {
            callback.setReturnValue(true);
        }
    }
}
