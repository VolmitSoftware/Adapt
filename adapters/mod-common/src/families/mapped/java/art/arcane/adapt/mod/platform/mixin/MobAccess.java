package art.arcane.adapt.mod.platform.mixin;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Mob.class)
public interface MobAccess {
    @Invoker("getEquipmentDropChance")
    float adapt$getEquipmentDropChance(EquipmentSlot slot);
}
