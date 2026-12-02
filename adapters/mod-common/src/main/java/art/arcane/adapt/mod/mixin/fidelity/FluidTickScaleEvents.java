package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModTimePort;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops or speeds the scheduled ticks of fluids inside a fluid time scale. */
@Mixin(ServerLevel.class)
public abstract class FluidTickScaleEvents {
    @Inject(method = "tickFluid", at = @At("HEAD"), cancellable = true)
    private void adapt$scaleFluid(BlockPos pos, Fluid fluid, CallbackInfo callback) {
        if (ModTimePort.tickFluid((ServerLevel) (Object) this, pos, fluid)) {
            callback.cancel();
        }
    }

    @Inject(method = "tickFluid", at = @At("RETURN"))
    private void adapt$scaledFluid(BlockPos pos, Fluid fluid, CallbackInfo callback) {
        ModTimePort.fluidTicked();
    }
}
