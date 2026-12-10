package art.arcane.adapt.mod.platform.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mob.class)
public interface MobAccess {
    @Invoker("getEquipmentDropChance")
    float adapt$getEquipmentDropChance(EquipmentSlot slot);

    /** Writes the target field without the target event {@link Mob#setTarget} posts. */
    @Accessor("target")
    void adapt$setTargetField(LivingEntity target);
}
