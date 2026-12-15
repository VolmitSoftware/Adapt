package art.arcane.adapt.clientui.mixin;

import art.arcane.adapt.clientui.Recorder;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ParticleEngine.class)
public abstract class CreatedParticleMixin {
    @Inject(method = "createParticle", at = @At("RETURN"))
    private void adaptUiCreated(ParticleOptions options, double x, double y, double z, double dx, double dy, double dz,
                                CallbackInfoReturnable<Particle> result) {
        if (result.getReturnValue() != null) {
            Recorder.effect("particle", BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType()).toString());
        }
    }
}
