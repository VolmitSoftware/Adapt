package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Golemancy: brass on the read, the golem's iron plate where the work lands. */
final class DiscoveryGolemancyCues {
    private static final Id LINE = Shells.texture("line");
    private static final int IRON = SkillMaterial.GOLEMANCY_IRON.packed();
    private static final int CRACKS = 3;
    private static final double CRACK_MIN = 0.25D;
    private static final double CRACK_PER_BONUS = 0.03D;
    private static final double CRACK_MAX = 0.7D;
    private static final double EYE_SPREAD = 0.14D;

    private DiscoveryGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("shared_field_notes", 9, DiscoveryGolemancyCues::sharedFieldNotes);
        cues.timed("breach_team", 60, DiscoveryGolemancyCues::breachTeam);
        cues.cue("pointed_gaze", 10, DiscoveryGolemancyCues::pointedGaze);
    }

    /**
     * Shared Field Notes on a struck creature: a brass glint lands at the contact and three pale cracks spread across the
     * blow, longer for a bigger bonus, then fade, with one soft anvil knock.
     */
    static void sharedFieldNotes(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 from = k.vector("from", at.add(0.0D, 0.0D, 1.0D));
        Vec3 axis = at.subtract(from);
        Vec3 normal = axis.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : axis.normalize();
        double length = Math.min(CRACK_MAX, CRACK_MIN + CRACK_PER_BONUS * Math.max(0.0D, k.number("bonus", 6.0D)));
        double grow = Shells.ease((k.age() + 1.0D) / 3.0D);
        double alpha = k.nearCamera(at) * DiscoveryArt.envelope(k.age(), 0, 1, 9, 5);
        DiscoveryArt.star(k, 0, at, 0.08D, alpha);
        Vec3 across = CueKit.side(normal);
        Vec3 up = normal.cross(across).normalize();
        for (int crack = 0; crack < CRACKS; crack++) {
            double angle = Math.PI * (0.2D + crack * 0.8D);
            Vec3 way = across.multiply(Math.cos(angle)).add(up.multiply(Math.sin(angle)));
            seam(k, 1 + crack, at, at.add(way.multiply(length * grow)), IRON, 0.8D * alpha);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.15D, 1.7D);
        }
    }

    /**
     * Breach Team on one golem: an iron ring stamps out from its feet, a brass glint lands on its chest, and a short iron
     * trail follows its heels while it charges. One golem stamps with the anvil.
     */
    static void breachTeam(CueKit k) {
        double height = Math.max(0.8D, k.number("height", 2.7D));
        if (k.at(0)) {
            MeshArt.ring(k, MeshArt.RIPPLE, k.ground().add(0.0D, 0.05D, 0.0D), height * 0.2D, height * 0.08D, 0.3D, 8, IRON);
            if (k.flag("sound")) {
                k.sound("minecraft:block.anvil.land", 0.25D, 1.3D);
            }
        }
        DiscoveryArt.star(k, 0, k.anchor().add(0.0D, height * 0.65D, 0.0D), 0.1D, DiscoveryArt.envelope(k.age(), 0, 1, 6, 3));
        Vec3 motion = CueKit.flat(k.motion());
        if (motion.length() <= 0.08D) {
            return;
        }
        Vec3 back = motion.normalize().multiply(-1.0D);
        Vec3 side = CueKit.side(back);
        double alpha = 0.4D * Math.max(0.0D, Math.min(1.0D, (k.lifetime() - k.age()) / 10.0D));
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D).subtract(k.anchor());
        for (int foot = 0; foot < 2; foot++) {
            Vec3 heel = floor.add(side.multiply(foot == 0 ? 0.35D : -0.35D));
            Vec3[] points = {heel, heel.add(back.multiply(0.25D)), heel.add(back.multiply(0.5D))};
            k.mesh(1 + foot, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, new double[]{0.05D, 0.04D, 0.001D})
                    .tint(IRON).alpha(alpha));
        }
    }

    /**
     * Pointed Gaze. On the target: a thin brass line runs in from the gazer's hand and fades, and an iron glint marks the
     * creature. On a golem ("eyes"): two brass glints flash where its eyes are.
     */
    static void pointedGaze(CueKit k) {
        Vec3 at = k.anchor();
        if (k.flag("eyes")) {
            Vec3 side = CueKit.side(DiscoveryArt.facing(k));
            double flash = DiscoveryArt.envelope(k.age(), 0, 1, 5, 3);
            DiscoveryArt.star(k, 0, at.add(side.multiply(EYE_SPREAD)), 0.05D, flash);
            DiscoveryArt.star(k, 1, at.add(side.multiply(-EYE_SPREAD)), 0.05D, flash);
            return;
        }
        Vec3 from = k.vector("from", at.add(0.0D, 0.0D, 1.0D));
        double grow = Shells.ease((k.age() + 1.0D) / 3.0D);
        double line = 0.7D * (1.0D - DiscoveryArt.span(k.age(), 4.0D, 10.0D)) * k.firstPersonFade(from);
        seam(k, 0, from, from.add(at.subtract(from).multiply(grow)), DiscoveryArt.BRASS, line);
        DiscoveryArt.star(k, 1, at, 0.09D, k.nearCamera(at) * DiscoveryArt.envelope(k.age(), 0, 1, 8, 4));
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.attack", 0.7D, 0.6D);
        }
    }

    /** A thin card from {@code from} to {@code to} in {@code tint}. */
    private static void seam(CueKit k, int slot, Vec3 from, Vec3 to, int tint, double alpha) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 1.0E-3D || alpha <= 0.01D) {
            return;
        }
        Vec3 axis = span.multiply(1.0D / length);
        Vec3 across = Math.abs(axis.y()) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(axis);
        Vec3 middle = from.add(span.multiply(0.5D));
        k.mesh(slot, WorldMeshes.card(LINE, middle, new double[]{0.02D, 0.02D}, new double[]{length * 0.5D, -length * 0.5D})
                .axis(axis).across(across).tint(tint).alpha(alpha));
    }
}
