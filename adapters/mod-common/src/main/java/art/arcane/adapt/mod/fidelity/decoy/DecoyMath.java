package art.arcane.adapt.mod.fidelity.decoy;

import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Pure rules of decoys: melee reach, hit cooldowns, when a decoy breaks and where it stands beside its owner. */
final class DecoyMath {
    static final int MOB_HIT_COOLDOWN = 20;
    /** Horizontal distance under which a decoy would stand inside its owner. */
    static final double CROWDED = 1.0D;
    /** How far from its owner's feet a decoy raised on them stands. */
    static final double REACH = 1.6D;

    private DecoyMath() {
    }

    /** How close a mob must stand to strike the decoy, from both widths, as vanilla melee reach does. */
    static double meleeReach(double mobWidth, double decoyWidth) {
        return Math.sqrt((mobWidth * 2.0D * mobWidth * 2.0D) + decoyWidth) + 0.3D;
    }

    static boolean mayStrike(int nowTick, Integer lastTick) {
        return lastTick == null || nowTick - lastTick >= MOB_HIT_COOLDOWN;
    }

    /** Whether the hit numbered {@code hits} breaks a decoy; 0 never breaks. */
    static boolean breaks(int hits, int hitsToBreak) {
        return hitsToBreak > 0 && hits >= hitsToBreak;
    }

    /** Whether a decoy of this age has outlived its lifetime; 0 lives until removed. */
    static boolean expired(int age, int lifetimeTicks, int extraTicks) {
        return lifetimeTicks > 0 && age >= lifetimeTicks + extraTicks;
    }

    /** The yaw that faces into a wall whose face points along {@code normal}. */
    static float facingWall(Vec3 normal) {
        return (float) Math.toDegrees(Math.atan2(normal.x(), -normal.z()));
    }

    /** Whether a decoy at {@code at} would stand inside an owner at {@code owner}. */
    static boolean crowds(Vec3 owner, Vec3 at) {
        double dx = at.x() - owner.x();
        double dz = at.z() - owner.z();
        return (dx * dx) + (dz * dz) < CROWDED * CROWDED && Math.abs(at.y() - owner.y()) < 2.0D;
    }

    /** Spots beside an owner facing {@code yaw}, in order of preference: behind, behind to a side, then the sides. */
    static List<Vec3> besideOffsets(float yaw) {
        double radians = Math.toRadians(yaw);
        Vec3 forward = new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
        Vec3 right = new Vec3(-forward.z(), 0.0D, forward.x());
        Vec3 back = forward.multiply(-1.0D);
        double diagonal = REACH / Math.sqrt(2.0D);
        return List.of(
                back.multiply(REACH),
                back.multiply(diagonal).add(right.multiply(diagonal)),
                back.multiply(diagonal).add(right.multiply(-diagonal)),
                right.multiply(REACH),
                right.multiply(-REACH));
    }
}
