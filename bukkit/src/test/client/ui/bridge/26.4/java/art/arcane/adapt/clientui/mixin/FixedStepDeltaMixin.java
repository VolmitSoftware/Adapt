package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Footage;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While Footage renders a captured frame, the frame timer reports that frame's fixed partial tick and step. While a take records,
 * the timer hands the loop at most one tick at a time: a tick the render loop could not keep up with is dropped from the client's
 * clock instead of being rendered as repeated frames.
 */
@Mixin(DeltaTracker.Timer.class)
public abstract class FixedStepDeltaMixin {
    @Shadow
    private boolean frozen;

    @Inject(method = "getGameTimeDeltaPartialTick(Z)F", at = @At("HEAD"), cancellable = true)
    private void adaptUiFixedPartial(boolean ignoreFrozenGame, CallbackInfoReturnable<Float> callback) {
        float partial = Footage.partialTick();
        // A frozen tick rate keeps vanilla's 1.0 so a frozen world holds still.
        if (!Float.isNaN(partial) && (ignoreFrozenGame || !frozen)) {
            callback.setReturnValue(partial);
        }
    }

    @Inject(method = "advanceGameTime(J)I", at = @At("RETURN"), cancellable = true)
    private void adaptUiOneTickPerFrame(long now, CallbackInfoReturnable<Integer> callback) {
        if (Footage.capturing() && callback.getReturnValueI() > 1) {
            callback.setReturnValue(1);
        }
    }

    @Inject(method = {"getGameTimeDeltaTicks()F", "getRealtimeDeltaTicks()F"}, at = @At("HEAD"), cancellable = true)
    private void adaptUiFixedStep(CallbackInfoReturnable<Float> callback) {
        float step = Footage.frameStep();
        if (!Float.isNaN(step)) {
            callback.setReturnValue(step);
        }
    }
}
