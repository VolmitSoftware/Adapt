package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The item use countdown, for client stand-ins that never tick their own use. */
@Mixin(LivingEntity.class)
public interface UseItemAccess {
    @Accessor("useItemRemaining")
    int adapt$useItemRemaining();

    @Accessor("useItemRemaining")
    void adapt$setUseItemRemaining(int ticks);
}
