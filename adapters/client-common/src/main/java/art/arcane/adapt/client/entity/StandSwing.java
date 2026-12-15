package art.arcane.adapt.client.entity;

import art.arcane.adapt.mod.mixin.fidelity.client.LivingSwingAccess;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;

/** Limb animations of client stand-ins, which never tick on their own. */
final class StandSwing {
    private StandSwing() {
    }

    static void start(RemotePlayer stand, InteractionHand hand) {
        stand.swing(hand, SwingAnimation.DEFAULT, false);
    }

    static void step(RemotePlayer stand, float speed) {
        stand.walkAnimation.update(speed, 0.4F, 1.0F);
        ((LivingSwingAccess) stand).adapt$swingState().tick();
    }
}
