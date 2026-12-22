package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility pair cues with Rift: Rift Line draws the grappling line as a violet-edged streak with a tear at each end, and
 * Return Rift flickers a small tear where a sidestepped shot vanishes and another behind its shooter.
 */
final class AgilityPairCuesRift {
    static final int LINE_TICKS = 10;
    static final int RETURN_TICKS = 8;
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    private static final int VIOLET = SkillMaterial.RIFT_VIOLET.packed();
    private static final int PINPRICK = SkillMaterial.RIFT_PINPRICK.packed();
    private static final double BODY = 1.0D;
    private static final double LINE_TEAR_HEIGHT = 1.8D;
    private static final double LINE_TEAR_WIDTH = 0.7D;
    private static final double SHOT_TEAR_HEIGHT = 0.7D;
    private static final double SHOT_TEAR_WIDTH = 0.3D;

    private AgilityPairCuesRift() {
    }

    static void register(CueSet cues) {
        cues.cue("rift_line", LINE_TICKS, AgilityPairCuesRift::riftLine);
        cues.cue("return_rift", RETURN_TICKS, AgilityPairCuesRift::returnRift);
    }

    /**
     * The line runs from the start of the blink or pull to its end in air white, a tear opens at both ends and a ring of
     * violet spreads from the arrival; the enderman teleport sound opens it.
     */
    static void riftLine(CueKit k) {
        Vec3 span = path(k);
        Vec3 from = k.at(0.0D, BODY, 0.0D);
        Vec3 to = from.add(span);
        double open = k.envelope(1, 5);
        RiftArt.streak(k, from, to, AIR);
        RiftArt.tear(k, from.add(0.0D, -BODY * 0.1D, 0.0D), span, LINE_TEAR_HEIGHT, LINE_TEAR_WIDTH, open, VIOLET);
        RiftArt.tear(k, to.add(0.0D, -BODY * 0.1D, 0.0D), span, LINE_TEAR_HEIGHT, LINE_TEAR_WIDTH, open, VIOLET);
        MeshArt.ring(k, MeshArt.RIPPLE, to, 0.4D, 0.06D, 0.12D, LINE_TICKS - 2, VIOLET);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:reverse_portal"), to, 8, 0.3D, 0.05D);
            k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.9F), from, 5, 0.3D, 0.02D);
            k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.2D);
        }
    }

    /** A shot goes through a small tear and comes out of another behind the shooter, a violet streak joining the two. */
    static void returnRift(CueKit k) {
        Vec3 span = path(k);
        Vec3 from = k.anchor();
        Vec3 to = from.add(span);
        double open = k.envelope(1, 4);
        RiftArt.tear(k, from, span, SHOT_TEAR_HEIGHT, SHOT_TEAR_WIDTH, open, VIOLET);
        RiftArt.tear(k, to, span, SHOT_TEAR_HEIGHT, SHOT_TEAR_WIDTH, open, VIOLET);
        RiftArt.streak(k, from, to, PINPRICK);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.7D);
        }
    }

    private static Vec3 path(CueKit k) {
        Vec3 span = RiftArt.path(k);
        return span == null ? k.heading() : span;
    }
}
