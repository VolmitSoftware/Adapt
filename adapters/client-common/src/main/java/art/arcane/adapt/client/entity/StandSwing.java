package art.arcane.adapt.client.entity;

import art.arcane.adapt.mod.mixin.fidelity.client.LivingSwingAccess;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;

/** Swings of client stand-ins, which never tick on their own. */
final class StandSwing {
    private StandSwing() {
    }

    static void start(RemotePlayer stand, InteractionHand hand) {
        stand.swing(hand, SwingAnimation.DEFAULT, false);
    }

    static void step(RemotePlayer stand) {
        ((LivingSwingAccess) stand).adapt$swingState().tick();
    }
}
