package art.arcane.adapt.mod.mixin.fidelity.client;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a client stand-in that never ticks advance its swing. */
@Mixin(LivingEntity.class)
public interface LivingSwingAccess {
    @Accessor("swingState")
    LivingEntity.SwingState adapt$swingState();
}
