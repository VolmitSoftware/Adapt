package art.arcane.adapt.mod.platform.mixin;

import net.minecraft.world.entity.item.FallingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FallingBlockEntity.class)
public interface FallingBlockAccess {
    @Accessor("cancelDrop")
    boolean adapt$cancelDrop();

    @Accessor("cancelDrop")
    void adapt$setCancelDrop(boolean cancelDrop);

    @Accessor("hurtEntities")
    boolean adapt$hurtEntities();

    @Accessor("hurtEntities")
    void adapt$setHurtEntities(boolean hurtEntities);
}
