package art.arcane.adapt.mod.platform.mixin;

import net.minecraft.world.entity.AreaEffectCloud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AreaEffectCloud.class)
public interface AreaEffectCloudAccess {
    @Accessor("radiusPerTick")
    float adapt$radiusPerTick();

    @Accessor("waitTime")
    int adapt$waitTime();
}
