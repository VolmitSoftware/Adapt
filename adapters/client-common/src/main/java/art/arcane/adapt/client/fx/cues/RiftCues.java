package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;

/** Rift's coded cues. */
public final class RiftCues {
    private RiftCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("banked_globe_take", 1, RiftCues::bankedGlobeTake);
        RiftArrivalCues.register(cues);
        RiftGroundCues.register(cues);
        RiftLinkCues.register(cues);
    }

    /** A banked globe cracks in the hand: a tight shell of shards splits outward in the globe's colour. */
    private static void bankedGlobeTake(CueKit k) {
        Rgb colour = k.color("color", RiftArt.VOID);
        k.sphere(k.brush("adapt:blood_mote", "minecraft:dust").tint(colour), k.anchor(), 0.12D, 10, 0.09D, false);
        k.sound("minecraft:entity.turtle.egg_crack", 0.7D, 1.3D);
    }
}
