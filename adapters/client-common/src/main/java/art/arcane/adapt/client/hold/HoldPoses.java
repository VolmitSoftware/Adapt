package art.arcane.adapt.client.hold;

import art.arcane.adapt.mod.fidelity.hold.HoldMath;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Reads a holder's interpolated pose for the hand point. */
final class HoldPoses {
    static final Vec3 FIRST_PERSON = new Vec3(-HoldMath.HAND_SIDE, 0.1D, 0.3D);

    private HoldPoses() {
    }

    static Vec3 hand(Entity holder, Vec3 offset, float partialTick, boolean firstPerson) {
        net.minecraft.world.phys.Vec3 eye = holder.getEyePosition(partialTick);
        float yaw = holder.getViewYRot(partialTick);
        float pitch = holder.getViewXRot(partialTick);
        float bodyYaw = holder instanceof LivingEntity living
                ? Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot) : yaw;
        Vec3 handOffset = firstPerson ? offset.add(FIRST_PERSON) : offset;
        return HoldMath.handPoint(new Vec3(eye.x, eye.y, eye.z), yaw, pitch, firstPerson ? yaw : bodyYaw, handOffset);
    }
}
