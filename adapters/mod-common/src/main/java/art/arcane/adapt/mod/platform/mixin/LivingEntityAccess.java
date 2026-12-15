package art.arcane.adapt.mod.platform.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityAccess {
    @Accessor("DATA_HEALTH_ID")
    static EntityDataAccessor<Float> adapt$health() {
        throw new AssertionError("Mixin accessor was not applied");
    }

    @Accessor("lastHurt")
    void adapt$setLastHurt(float lastHurt);
}
