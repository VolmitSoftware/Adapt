package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Brief first-visit cues. Offsets are local to the crossing, or to the traveler carrying the find. */
final class DiscoveryTravel {
    private DiscoveryTravel() {
    }

    static void register(CueSet cues) {
        cues.cue("first_footfall", 11, DiscoveryTravel::footfall);
    }

    /** A landing bends two blades of grass flat and flings their tips down the trail. */
    static void footfall(CueKit k) {
        double t = (k.age() + 1) / 11.0;
        Vec3 ahead = k.heading();
        for (int i = 0; i < 2; i++) {
            Vec3 across = CueKit.side(ahead).multiply(i == 0 ? -.37 : .29);
            Vec3 root = across.multiply(.38).add(0, .07, 0);
            Vec3 lean = ahead.multiply((i == 0 ? 2.31 : 1.59) * Shells.ease(t));
            double lift = .49 * (1 - t);
            MeshArt.taper(k, i, i == 0 ? 0xD5E988 : 0x9FC775, .094, 1 - t * t,
                    root, root.add(lean.multiply(.24)).add(across).add(0, lift, 0),
                    root.add(lean.multiply(.62)).add(across.multiply(1.3)).add(0, .04, 0),
                    root.add(lean).add(across.multiply(.56)).add(0, .7 * lift, 0));
        }
        if (k.at(0)) k.sound("minecraft:block.wool.fall", .55, .75);
    }
}
