package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** More axes pair cues, drawn in the axe's bark, steel and amber with the partner's accent. */
final class AxesPairCuesB {
    private static final Id LEAF = TradeArt.blockTexture(Id.minecraft("oak_leaves"));
    private static final int WAKE_LEAVES = 5;
    private static final double LEAF_FALL = 0.03D;

    private AxesPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("momentum_smash", 12, AxesPairCuesB::momentumSmash);
        cues.cue("headlong", 14, AxesPairCuesB::headlong);
    }

    /**
     * Momentum Smash: a fan of pale dust runs out along the ground through the cone while bark splinters fly forward from
     * the landing and settle; a short air streak trails behind the body, longer the faster the landing was.
     */
    static void momentumSmash(CueKit k) {
        Vec3 forward = AgilityArt.flatUnit(k.vector("direction", k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        double depth = Math.max(1.0D, k.number("depth", 4.0D));
        double half = Math.toRadians(Math.max(10.0D, Math.min(360.0D, k.number("degrees", 120.0D))) / 2.0D);
        double momentum = Math.max(0.0D, Math.min(1.0D, k.number("momentum", 1.0D)));
        Vec3 floor = k.ground();
        double share = GearMeshes.window(k, 0, 8);
        if (share >= 0.0D) {
            double radius = 0.4D + (depth - 0.4D) * share;
            double middle = GearMeshes.angle(Vec3.UP, forward);
            k.mesh(0, WorldMeshes.arc(MeshArt.BAND, floor.add(0.0D, 0.03D, 0.0D), Math.max(0.0D, radius - 0.5D), radius,
                    middle - half, middle + half).segments(24).tint(AgilityArt.AIR).alpha(GearMeshes.flare(share) * 0.8D));
        }
        Vec3 side = CueKit.side(forward);
        Vec3 bite = k.anchor().add(forward.multiply(0.4D)).add(0.0D, 0.15D, 0.0D);
        for (int lane = 0; lane < 3; lane++) {
            double turn = (lane - 1) * half * 0.6D;
            Vec3 out = forward.multiply(Math.cos(turn)).add(side.multiply(Math.sin(turn)));
            AxesArt.splinters(k, 1 + lane * 2, bite, out.add(0.0D, 0.3D, 0.0D), 2, AxesArt.BARK, 0.25D + 0.15D * momentum, 0, 6, 12);
        }
        if (k.age() < 7) {
            Vec3 tail = k.anchor().add(0.0D, 1.0D, 0.0D).subtract(forward.multiply(0.9D));
            double length = 1.0D + 1.2D * momentum;
            double alpha = AgilityArt.fade(k.age(), 2, 7) * k.nearCamera(tail);
            k.mesh(8, AgilityArt.card(AgilityArt.STREAK, tail.subtract(forward.multiply(length * 0.5D)), forward, Vec3.UP, length, 0.08D)
                    .tint(AgilityArt.AIR).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.mace.smash_ground", 0.9D, 0.7D);
            k.sound("minecraft:entity.breeze.wind_burst", 0.6D, 1.0D);
        }
    }

    /**
     * Headlong: a thin wake of leaves drifts down along the dash path while a steel chop band with an amber edge crosses
     * the struck body.
     */
    static void headlong(CueKit k) {
        Vec3 body = k.anchor();
        Vec3 from = k.vector("from", body.add(0.0D, 0.0D, -3.0D));
        double height = Math.max(0.5D, k.number("height", 1.8D));
        Vec3 path = body.subtract(from);
        Vec3 along = GearMeshes.unit(CueKit.flat(path), new Vec3(0.0D, 0.0D, 1.0D));
        for (int leaf = 0; leaf < WAKE_LEAVES; leaf++) {
            double t = (leaf + 0.5D) / WAKE_LEAVES;
            int age = k.age() - leaf;
            if (age < 0) {
                continue;
            }
            Vec3 start = from.add(path.multiply(t * 0.85D)).add(0.0D, 1.0D, 0.0D);
            Vec3 floor = k.groundAt(start);
            double lowest = floor == null ? start.y() - 1.0D : floor.y();
            double sway = Math.sin(age * 0.5D + leaf) * 0.12D;
            Vec3 at = new Vec3(start.x(), Math.max(lowest, start.y() - LEAF_FALL * age * age * 0.5D - 0.02D * age), start.z())
                    .add(CueKit.side(along).multiply(sway));
            double alpha = AgilityArt.fade(k.age(), 8, 14) * k.nearCamera(at);
            Vec3 tilt = Vec3.UP.multiply(Math.cos(sway * 3.0D)).add(along.multiply(Math.sin(sway * 3.0D)));
            k.mesh(leaf, WorldMeshes.card(LEAF, at, new double[]{0.1D, 0.1D}, new double[]{0.1D, -0.1D}).axis(tilt)
                    .across(CueKit.side(along)).tint(AxesPairCues.FOLIAGE).alpha(alpha));
        }
        double share = GearMeshes.window(k, 0, 5);
        if (share >= 0.0D) {
            Vec3 axis = CueKit.side(along);
            Vec3 center = body.add(0.0D, height * 0.55D, 0.0D).subtract(along.multiply(0.3D));
            double top = GearMeshes.angle(axis, Vec3.UP.multiply(0.9D).subtract(along.multiply(0.4D)));
            double bottom = top + Math.toRadians(100.0D) * Math.min(1.0D, 0.3D + share);
            double alpha = GearMeshes.flare(share);
            k.mesh(WAKE_LEAVES, WorldMeshes.arc(GearMeshes.SLASH, center, 0.8D, 0.95D, Math.min(top, bottom), Math.max(top, bottom))
                    .axis(axis).segments(12).tint(AxesArt.STEEL).alpha(alpha));
            k.mesh(WAKE_LEAVES + 1, WorldMeshes.arc(MeshArt.BAND, center.add(axis.multiply(0.005D)), 0.8D, 0.84D, Math.min(top, bottom),
                    Math.max(top, bottom)).axis(axis).segments(12).tint(AxesArt.AMBER).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.axe.strip", 0.9D, 0.6D);
            k.sound("minecraft:entity.player.attack.strong", 0.7D, 0.9D);
        }
    }
}
