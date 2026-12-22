package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;

/** Rift's coded cues. */
public final class RiftCues {
    private RiftCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("banked_globe_take", 1, RiftCues::bankedGlobeTake);
        RiftAgilityCues.register(cues);
        RiftArchitectCues.register(cues);
        RiftAxesCues.register(cues);
        RiftArrivalCues.register(cues);
        RiftBlockingCues.register(cues);
        RiftBrewingCues.register(cues);
        RiftChronosCues.register(cues);
        RiftDiscoveryCues.register(cues);
        RiftGroundCues.register(cues);
        RiftLinkCues.register(cues);
    }

    /** A banked globe cracks in the hand: a tight shell splits outward in the globe's colour. */
    private static void bankedGlobeTake(CueKit k) {
        Rgb colour = k.color("color", RiftArt.VOID);
        RiftArt.pop(k, k.anchor(), 0.12D, 0.5D, colour.packed());
        k.sound("minecraft:entity.turtle.egg_crack", 0.7D, 1.3D);
    }
}
