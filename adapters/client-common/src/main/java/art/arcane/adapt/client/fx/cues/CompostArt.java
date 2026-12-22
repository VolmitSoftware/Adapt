package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** What the compost mutations share at the bin: the crumbs that settle into its mouth as a load goes in. */
final class CompostArt {
    /** Height of an empty composter's mouth over the block centre. */
    static final double MOUTH = 0.45D;
    static final int CRUMBS = 3;
    private static final double SIZE = 0.06D;
    private static final double DROP = 0.3D;
    private static final int SETTLE_TICKS = 4;
    private static final double[][] SPOTS = {{0.12D, -0.05D}, {-0.1D, 0.09D}, {0.02D, -0.13D}};

    private CompostArt() {
    }

    /**
     * Three compost crumbs drop {@link #DROP} onto {@code surfaceY} inside the bin round the anchor from tick
     * {@code start}, and fade on it by {@code start + 4}. Draws into surfaces {@code slot} to {@code slot + 2}; silent.
     */
    static void settle(CueKit k, int slot, int start, double surfaceY) {
        Vec3 centre = k.anchor();
        for (int crumb = 0; crumb < CRUMBS; crumb++) {
            Vec3 from = new Vec3(centre.x() + SPOTS[crumb][0], surfaceY + DROP, centre.z() + SPOTS[crumb][1]);
            HerbalismArt.crumb(k, slot + crumb, from, new Vec3(0.0D, -0.05D, 0.0D), surfaceY, SIZE,
                    SkillMaterial.HERBALISM_ROOT.packed(), start, start + 2, start + SETTLE_TICKS, 1.0D);
        }
    }
}
