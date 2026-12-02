package art.arcane.adapt.mod.mixin.fidelity;

import art.arcane.adapt.mod.fidelity.world.ModTimePort;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.LavaFluid;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Shortens the flow delay of water and lava while a sped up fluid tick schedules its next ones. */
@Mixin({WaterFluid.class, LavaFluid.class})
public abstract class FluidDelayEvents {
    @Inject(method = "getTickDelay", at = @At("RETURN"), cancellable = true)
    private void adapt$fluidDelay(LevelReader level, CallbackInfoReturnable<Integer> callback) {
        int delay = ModTimePort.fluidDelay(callback.getReturnValueI());
        if (delay != callback.getReturnValueI()) {
            callback.setReturnValue(delay);
        }
    }
}
