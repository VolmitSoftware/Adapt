package art.arcane.adapt.client.fx;

import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

/** The game calls {@link ClientFx} makes whose names differ between Minecraft versions. */
final class ClientFxCalls {
    private ClientFxCalls() {
    }

    /** How far through an attack swing the entity is, 0 at rest. */
    static float swing(LivingEntity entity) {
        return entity.getSwingAnimation(1.0F);
    }

    /** The registered item with this id; air when there is none. */
    static Item item(Id type) {
        return BuiltInRegistries.ITEM.getValue(ModRefs.identifier(type));
    }
}
