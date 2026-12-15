package art.arcane.adapt.mod.mixin.fidelity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Vanilla hand flags and use countdown for decoy bodies that do not tick on their own. */
@Mixin(LivingEntity.class)
public interface UseItemAccess {
    @Accessor("DATA_LIVING_ENTITY_FLAGS")
    static EntityDataAccessor<Byte> adapt$livingFlags() {
        throw new AssertionError();
    }

    @Accessor("useItemRemaining")
    int adapt$useItemRemaining();

    @Accessor("useItemRemaining")
    void adapt$setUseItemRemaining(int ticks);
}
