package art.arcane.adapt.client.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * End-over-end spin for a thrown item: the item faces back along its flight, turned a little to one side so it never
 * shows only its edge, and rolls about the middle of its sprite around the horizontal axis across the flight, its top
 * going over and away from the thrower.
 */
final class Tumble {
    private static final float SCALE = 0.5F;
    private static final double MOVING = 1.0E-4D;
    private static final float FACE_TURN = (float) Math.toRadians(25.0D);

    private Tumble() {
    }

    /** The flight heading in radians, from the motion, or the entity's yaw while it barely moves. */
    static float heading(Entity entity) {
        Vec3 motion = entity.getDeltaMovement();
        if (motion.x * motion.x + motion.z * motion.z < MOVING) {
            return (float) Math.toRadians(-entity.getYRot());
        }
        return (float) Math.atan2(motion.x, motion.z);
    }

    static void apply(PoseStack pose, float heading, float spinDegrees, float lift) {
        pose.translate(0.0F, lift, 0.0F);
        Quaternionf turn = new Quaternionf().rotationY(heading)
            .rotateX((float) Math.toRadians(spinDegrees))
            .rotateY(FACE_TURN);
        pose.last().pose().rotate(turn);
        pose.last().normal().rotate(turn);
        pose.scale(SCALE, SCALE, SCALE);
    }
}
