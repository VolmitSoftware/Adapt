package art.arcane.adapt.clientui;

import net.minecraft.world.entity.LivingEntity;

final class SwingState {
    private SwingState() {
    }

    static boolean active(LivingEntity living) {
        return living.isSwinging();
    }
}
