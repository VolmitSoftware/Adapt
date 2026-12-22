package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The sword in a living entity's main hand as a line from hilt to tip, for parts laid on the blade. In the wielder's own
 * first-person view the line follows the item vanilla draws at the lower corner of the screen, so those parts need no
 * near-camera fade; they are cut where the blade enters the centre third of the screen instead.
 *
 * @param offHand the other hand's grip, null in first person where no off hand is drawn
 */
record BladeLine(Vec3 hilt, Vec3 tip, Vec3 offHand, boolean firstPerson) {
    private static final int CLIP_STEPS = 16;

    /** The blade of the entity the cue follows, or null when there is none to read. */
    static BladeLine of(CueKit k) {
        return of(k.blade());
    }

    /** The blade of the entity named by argument {@code name}, or null when this client does not see it. */
    static BladeLine of(CueKit k, String name) {
        return of(k.blade(name));
    }

    private static BladeLine of(CueKit.Blade blade) {
        return blade == null ? null : new BladeLine(blade.hilt(), blade.tip(), blade.offHand(), blade.firstPerson());
    }

    /** The main-hand fist, where the hilt is held. */
    Vec3 hand() {
        return hilt;
    }

    /** The point {@code share} of the way from hilt to tip. */
    Vec3 along(double share) {
        return hilt.add(tip.subtract(hilt).multiply(share));
    }

    /** The middle of the blade. */
    Vec3 middle() {
        return along(0.5D);
    }

    /**
     * How far from the hilt the blade may be drawn on, 0 to 1: all of it for other viewers, and in first person the share
     * before the blade first enters the centre third of the screen.
     */
    double reach(CueKit k) {
        if (!firstPerson) {
            return 1.0D;
        }
        for (int step = 0; step <= CLIP_STEPS; step++) {
            double share = (double) step / CLIP_STEPS;
            if (k.inCentreThird(along(share))) {
                return Math.max(0.0D, (step - 1.0D) / CLIP_STEPS);
            }
        }
        return 1.0D;
    }

    /**
     * A band of {@code texture} laid along the blade from share {@code from} to share {@code to}, {@code width} across,
     * cut at {@link #reach}; draws nothing when the cut leaves no length.
     */
    void band(CueKit k, int slot, Id texture, int tint, double width, double from, double to, double alpha, double scroll) {
        double end = Math.min(to, reach(k));
        if (end - from < 0.02D || alpha <= 0.0D) {
            return;
        }
        Vec3 start = along(from);
        Vec3 finish = along(end);
        k.mesh(slot, WorldMeshes.ribbon(texture, start, new Vec3[]{Vec3.ZERO, finish.subtract(start)}, new double[]{width, width})
                .scroll(0.0D, scroll).tint(tint).alpha(alpha));
    }
}
