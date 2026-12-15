package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Brief first-visit cues. Offsets are local to the crossing, or to the traveler carrying the find. */
final class DiscoveryTravel {
    private DiscoveryTravel() {
    }

    static void register(CueSet cues) {
        cues.cue("botanist", 14, DiscoveryTravel::botanist);
        cues.cue("remedy", 12, DiscoveryTravel::remedy);
        cues.cue("first_footfall", 11, DiscoveryTravel::footfall);
        cues.cue("overlook", 12, DiscoveryTravel::overlook);
        cues.cue("bookmark", 13, DiscoveryTravel::bookmark);
    }

    /** A furled shoot opens one broad leaf, then folds toward the hand. */
    static void botanist(CueKit k) {
        double t = (k.age() + 1) / 14.0;
        double open = 4 * t * (1 - t);
        Vec3 side = CueKit.side(k.heading());
        Vec3 bud = k.heading().multiply(1.05 - .53 * t).add(side.multiply(-.34)).add(0, .72 + .28 * t, 0);
        Vec3 stem = bud.add(side.multiply(-.12 * open)).add(0, .31 * open, 0);
        MeshArt.taper(k, 0, 0x96C863, .039, 1 - t * t,
                bud, bud.add(side.multiply(.07)).add(0, .19 * open, 0), stem,
                stem.add(side.multiply(-.1 * open)).add(0, .04, 0));
        MeshArt.taper(k, 1, 0xD0E87A, .114 * open, 1 - t * t,
                stem, stem.add(side.multiply(.095 * open)).add(0, .1 * open, .01),
                stem.add(side.multiply(.2 * open)).add(0, .145 * open, 0),
                stem.add(side.multiply(.33 * open)).add(0, .12 * open, 0));
        if (k.at(2)) k.sound("minecraft:block.grass.place", .34, 1.42);
    }

    /** A single bead of the local remedy gathers and drops into the bottle. */
    static void remedy(CueKit k) {
        double t = (k.age() + 1) / 12.0;
        int tint = switch (k.id("effect", Id.minecraft("regeneration")).path()) {
            case "fire_resistance" -> 0xFFB234;
            case "water_breathing" -> 0x5ADBCD;
            case "night_vision" -> 0xAE86ED;
            case "speed" -> 0x98D9FF;
            default -> 0xEC729A;
        };
        Vec3 side = CueKit.side(k.heading());
        Vec3 bead = k.heading().multiply(.87 - .3 * t).add(side.multiply(-.38 + .06 * t))
                .add(0, 1.29 + .18 * t - .54 * t * t, 0);
        double fade = 1 - t * t * t;
        MeshArt.taper(k, 0, tint, .093, fade, bead.add(0, .14 + .08 * t, 0),
                bead.add(side.multiply(.018)).add(0, .055, 0), bead, bead.add(0, -.044, 0));
        MeshArt.taper(k, 1, 0xFFF9CF, .024, fade, bead.add(side.multiply(.014)).add(0, .075, 0),
                bead.add(side.multiply(.026)).add(0, .052, 0), bead.add(side.multiply(.02)).add(0, .034, 0));
        if (k.at(8)) k.sound("minecraft:item.bottle.fill", .5, 1.2);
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

    /** Two staggered chalk ledges climb up to the next step as the foundation refills. */
    static void overlook(CueKit k) {
        for (int i = 0; i < 2; i++) {
            double t = (k.age() + 1 - 2 * i) / (12.0 - 2 * i);
            if (t <= 0) continue;
            Vec3 side = CueKit.side(k.heading());
            Vec3 lip = k.heading().multiply(.8 + .58 * i).add(0, .1 + (.18 + .15 * i) * Shells.ease(t), 0);
            double width = .43 * Shells.ease(t * 2);
            Vec3 end = lip.add(side.multiply(width));
            MeshArt.taper(k, i, i == 0 ? 0xA4E2DC : 0xF5E9BE, .055, 1 - t * t,
                    lip.subtract(side.multiply(width)).add(0, -.12, 0), lip.subtract(side.multiply(width * .82)),
                    lip.add(0, .017, 0), end, end.add(k.heading().multiply(.18)).add(0, -.05, 0));
        }
        if (k.at(1)) k.sound("minecraft:block.stone.place", .25, 1.6);
    }

    /** A red bookmark pulls free at departure and slips back into a fold at the saved position. */
    static void bookmark(CueKit k) {
        boolean arriving = k.flag("arrival");
        double t = (k.age() + 1) / 13.0;
        double pull = arriving ? 1 - t : t;
        Vec3 side = CueKit.side(k.heading());
        Vec3 fold = k.heading().multiply(.73).add(side.multiply(.44 - .38 * pull)).add(0, .11 + .66 * pull, 0);
        Vec3 curl = k.heading().multiply(.34 * pull);
        MeshArt.taper(k, 0, 0xCF4143, .105, 1 - t * t, fold,
                fold.add(side.multiply(-.22)).add(0, .27, 0),
                fold.add(side.multiply(-.04)).add(curl).add(0, .51, 0),
                fold.add(side.multiply(.36)).add(curl).add(0, .57, 0),
                fold.add(side.multiply(.34)).add(0, .89, 0));
        if (k.at(0)) k.sound("minecraft:item.book.page_turn", .48, arriving ? .75 : 1.36);
    }
}
