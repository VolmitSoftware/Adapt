package art.arcane.adapt.client.fx;

import art.arcane.adapt.platform.value.Vec3;

import java.util.Objects;

/**
 * What a living entity's held blade depends on this tick, and where that puts the blade. In first person the points
 * follow the item vanilla draws at the lower corner of the screen, in the camera's frame; for everyone else they hang
 * from the body, which turns with the body yaw and not with the head.
 *
 * @param swing the attack swing, 0 at rest and rising to 1 through a swing
 * @param fov   the camera's vertical field of view in degrees; vanilla draws the hand as if it were 70
 */
record BladePose(Vec3 eye, Vec3 feet, float yaw, float pitch, float bodyYaw, float swing, boolean rightHanded,
                 boolean firstPerson, double fov) {
    private static final double HAND_FOV = Math.toRadians(35.0D);
    private static final double VIEW_HILT_RIGHT = 0.50D;
    private static final double VIEW_HILT_UP = -0.42D;
    private static final double VIEW_HILT_FORWARD = 0.70D;
    private static final double VIEW_TIP_RIGHT = 0.42D;
    private static final double VIEW_TIP_UP = -0.08D;
    private static final double VIEW_TIP_FORWARD = 0.95D;
    private static final double VIEW_SWING_TURN = Math.toRadians(80.0D);
    private static final double BODY_HILT_UP = 0.66D;
    private static final double BODY_HILT_RIGHT = 0.33D;
    private static final double BODY_HILT_FORWARD = 0.20D;
    private static final double BODY_BLADE_RISE = Math.toRadians(35.0D);
    private static final double BODY_BLADE_LENGTH = 0.70D;
    private static final double BODY_SWING_DROP = Math.toRadians(70.0D);
    private static final double BODY_SWING_IN = 30.0D;
    private static final double BODY_SWING_REACH = 0.25D;

    BladePose {
        Objects.requireNonNull(eye, "eye");
        Objects.requireNonNull(feet, "feet");
    }

    CueKit.Blade blade() {
        return firstPerson ? view() : body();
    }

    private CueKit.Blade view() {
        double yawRadians = Math.toRadians(yaw);
        double pitchRadians = Math.toRadians(pitch);
        Vec3 forward = new Vec3(-Math.sin(yawRadians) * Math.cos(pitchRadians), -Math.sin(pitchRadians),
                Math.cos(yawRadians) * Math.cos(pitchRadians));
        Vec3 right = forward.cross(Vec3.UP).normalize();
        Vec3 up = right.cross(forward).normalize();
        double scale = Math.tan(Math.toRadians(Math.max(1.0D, Math.min(179.0D, fov))) / 2.0D) / Math.tan(HAND_FOV);
        double hand = rightHanded ? 1.0D : -1.0D;
        double s = Math.max(0.0D, Math.min(1.0D, swing));
        double root = Math.sqrt(s);
        double swingRight = -0.4D * Math.sin(root * Math.PI) * hand;
        double swingUp = 0.2D * Math.sin(root * Math.PI * 2.0D);
        double swingForward = 0.2D * Math.sin(s * Math.PI);
        Vec3 hilt = eye.add(right.multiply((VIEW_HILT_RIGHT * hand + swingRight) * scale))
                .add(up.multiply((VIEW_HILT_UP + swingUp) * scale))
                .add(forward.multiply(VIEW_HILT_FORWARD + swingForward));
        Vec3 rest = right.multiply((VIEW_TIP_RIGHT - VIEW_HILT_RIGHT) * hand * scale)
                .add(up.multiply((VIEW_TIP_UP - VIEW_HILT_UP) * scale))
                .add(forward.multiply(VIEW_TIP_FORWARD - VIEW_HILT_FORWARD));
        Vec3 along = rotate(rest, right, -VIEW_SWING_TURN * Math.sin(root * Math.PI));
        return new CueKit.Blade(hilt, hilt.add(along), null, true);
    }

    private CueKit.Blade body() {
        double yawRadians = Math.toRadians(bodyYaw);
        Vec3 forward = new Vec3(-Math.sin(yawRadians), 0.0D, Math.cos(yawRadians));
        Vec3 right = forward.cross(Vec3.UP).normalize();
        double hand = rightHanded ? 1.0D : -1.0D;
        double reach = Math.sin(Math.PI * Math.max(0.0D, Math.min(1.0D, swing)));
        Vec3 grip = feet.add(0.0D, BODY_HILT_UP, 0.0D).add(forward.multiply(BODY_HILT_FORWARD));
        Vec3 hilt = grip.add(right.multiply(BODY_HILT_RIGHT * hand)).add(forward.multiply(BODY_SWING_REACH * reach));
        Vec3 offHand = grip.add(right.multiply(-BODY_HILT_RIGHT * hand));
        Vec3 rest = forward.multiply(Math.cos(BODY_BLADE_RISE)).add(0.0D, Math.sin(BODY_BLADE_RISE), 0.0D);
        Vec3 dropped = rotate(rest, right, -BODY_SWING_DROP * reach);
        Vec3 along = CueKit.turn(dropped, -BODY_SWING_IN * reach * hand).multiply(BODY_BLADE_LENGTH);
        return new CueKit.Blade(hilt, hilt.add(along), offHand, false);
    }

    /** {@code vector} turned by {@code radians} about the unit {@code axis}, right-handed. */
    private static Vec3 rotate(Vec3 vector, Vec3 axis, double radians) {
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        return vector.multiply(cos).add(axis.cross(vector).multiply(sin)).add(axis.multiply(axis.dot(vector) * (1.0D - cos)));
    }
}
