package art.arcane.adapt.mod.mixin.fidelity.client;

import art.arcane.adapt.client.marks.MarkClient;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The glow outline of an entity a mark outlines takes the mark's colour, which vanilla reads as the team colour. */
@Mixin(Entity.class)
public abstract class OutlineColorEvents {
    @Inject(method = "getTeamColor", at = @At("HEAD"), cancellable = true, require = 0)
    private void adapt$outlineColor(CallbackInfoReturnable<Integer> callback) {
        Entity self = (Entity) (Object) this;
        if (!self.level().isClientSide()) {
            return;
        }
        int color = MarkClient.outline(self.getId());
        if (color != MarkClient.NO_OUTLINE) {
            callback.setReturnValue(color);
        }
    }
}
