package art.arcane.adapt.mod.platform.mixin;

import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Creeper.class)
public interface CreeperAccess {
    @Accessor("swell")
    int adapt$swell();

    @Accessor("swell")
    void adapt$setSwell(int swell);

    @Accessor("maxSwell")
    int adapt$maxSwell();

    @Accessor("maxSwell")
    void adapt$setMaxSwell(int maxSwell);
}
