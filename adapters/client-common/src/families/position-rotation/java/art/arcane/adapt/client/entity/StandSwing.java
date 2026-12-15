package art.arcane.adapt.client.entity;

import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.InteractionHand;

/** Limb animations of client stand-ins, which never tick on their own. */
final class StandSwing {
    private static final int SWING_TICKS = 6;

    private StandSwing() {
    }

    static void start(RemotePlayer stand, InteractionHand hand) {
        stand.swing(hand);
    }

    static void step(RemotePlayer stand, float speed) {
        stand.walkAnimation.update(speed, 0.4F, 1.0F);
        stand.oAttackAnim = stand.attackAnim;
        if (stand.swinging) {
            stand.swingTime++;
            if (stand.swingTime >= SWING_TICKS) {
                stand.swingTime = 0;
                stand.swinging = false;
            }
        } else {
            stand.swingTime = 0;
        }
        stand.attackAnim = stand.swingTime / (float) SWING_TICKS;
    }
}
