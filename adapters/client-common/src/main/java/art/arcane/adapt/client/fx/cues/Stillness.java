package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Small motions around the hands, clothing and nearby companions during Meditation. */
final class Stillness {
    private Stillness() {
    }

    /** A fold of air slides down the loose sleeve and trails off beside the foot. */
    static void settle(CueKit k) {
        Vec3 front = k.heading();
        Vec3 side = CueKit.side(front);
        double t = Shells.ease(k.progress());
        Vec3 hem = side.multiply(-.49 - .23 * Math.sin(t * Math.PI)).add(front.multiply(.34 + .18 * t))
                .add(0, .71 - .68 * t, 0);
        MeshArt.taper(k, 0, 0xE0FFF4, .071, .93 * MeshArt.fade(k.age(), 15), hem.add(side.multiply(.18)),
                hem, hem.add(side.multiply(-.115)).add(0, .06, 0),
                hem.add(side.multiply(-.04)).add(0, .21, 0), hem.add(front.multiply(-.24)).add(0, .38 - .22 * t, 0));
        if (k.at(0)) {
            k.sound("minecraft:block.wool.place", .25, .87);
        }
    }

    /** The shield edge catches a glint as the arm braces. */
    static void guard(CueKit k) {
        double yaw = Math.toRadians(k.number("yaw", 0));
        Vec3 front = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 side = CueKit.side(front);
        Vec3 rim = front.multiply(.54).add(side.multiply(-.52)).add(0, .17 - .56 * k.progress(), 0);
        MeshArt.taper(k, 0, UnarmedCues.GUARD.packed(), k.number("points", 6) * .006, .95 * MeshArt.fade(k.age(), 9),
                rim.add(side.multiply(.14)).add(0, -.06, 0), rim, rim.add(0, .15, 0), rim.add(0, .24, 0));
    }

    /** The last grain of borrowed time rises back up the cuff. */
    static void hours(CueKit k) {
        Vec3 side = CueKit.side(k.heading());
        Vec3 wrist = side.multiply(.54).add(k.heading().multiply(.28));
        double t = k.progress();
        Vec3 grain = wrist.add(side.multiply(.23 * Math.sin(t * Math.PI))).add(0, .43 + .53 * t * t, 0);
        MeshArt.taper(k, 0, 0xFFE59B, .063, .98, grain.add(0, .05, 0), grain,
                grain.add(side.multiply(.09 * t)).add(0, -.08, 0), grain.add(0, -.10 - .15 * t, 0));
        if (k.at(4)) {
            k.sound("minecraft:block.note_block.hat", .2, 1.4);
        }
    }

    /** A heavy drop pulls free of the hand as the harmful effect wears off. */
    static void water(CueKit k) {
        double t = k.progress();
        Vec3 drop = CueKit.side(k.heading()).multiply(-.52).add(k.heading().multiply(.35 + .16 * t))
                .add(0, .72 - .64 * t * t, 0);
        MeshArt.taper(k, 0, 0xB2EEFF, .078, .96, drop.add(0, -.04, 0), drop,
                drop.add(0, .06, 0), drop.add(0, .12 + .16 * t, 0));
        if (k.at(6)) {
            k.sound("minecraft:block.pointed_dripstone.drip_water", .35, 1.2);
        }
    }

    /** A warm shaving curls off the charged bench. */
    static void craft(CueKit k) {
        double t = k.progress();
        Vec3 curl = new Vec3(-.36 + .64 * t, .02 + .12 * t, -.24 + .43 * t);
        MeshArt.taper(k, 0, 0xFFDC97, .062, .98 * MeshArt.fade(k.age(), 13), curl.add(-.08, .09, 0),
                curl.add(0, .13, .03), curl.add(.05, .08, .06), curl, curl.add(-.19, -.05, -.06));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", .35, 1.3);
        }
    }

    /** Two uneven draughts under the door die out at the player's feet. */
    static void room(CueKit k) {
        for (int i = 0; i < 2; i++) {
            int age = k.age() - i * 3;
            if (age < 0 || age >= 9) {
                continue;
            }
            double t = Shells.ease(age / 9.0);
            Vec3 floor = new Vec3((i == 0 ? -1 : 1) * (.94 - .62 * t), -.94, .32 - i * .54);
            MeshArt.taper(k, i, 0xFFF2D9, .043, .82 * (1 - t), floor.add(.04, .04, -.08), floor,
                    floor.add(-.03, .01, .12), floor.add(.13, .02, .39 - .16 * i));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wool.place", .31, .6);
        }
    }

    /** A fresh sprout uncurls on the golem's crown. */
    static void sprout(CueKit k) {
        double t = Shells.ease(k.progress());
        Vec3 tip = new Vec3(.25 * t, .03 + .25 * t, -.06);
        MeshArt.taper(k, 0, 0xB7EA8C, .08, .98 * MeshArt.fade(k.age(), 12),
                tip.add(.13 * t, -.06, 0), tip, tip.add(-.08, -.04, .02), Vec3.ZERO);
        if (k.at(0)) {
            k.sound("minecraft:block.azalea_leaves.place", .32, 1.5);
        }
    }

    /** A short bound from the owner's hand to the pet, with a flick at the landing. */
    static void pack(CueKit k) {
        Vec3 from = UnarmedCues.offset(k);
        double t = Math.min(1, k.age() / 6.0);
        Vec3 head = from.multiply(1 - t).add(0, 1.6 * t * (1 - t), 0);
        Vec3 trail = from.multiply(.18);
        MeshArt.taper(k, 0, UnarmedCues.TAMING.packed(), .073, .97 * MeshArt.fade(k.age(), 10),
                head, head.add(trail.multiply(.4)).add(0, .08, 0), head.add(trail).add(0, .17 * t, 0),
                head.add(trail.multiply(1.5)).add(0, .22 * t, 0));
        if (k.at(6)) {
            k.point(k.brush("chi").tint(UnarmedCues.TAMING), k.anchor(), new Vec3(.035, .07, 0));
            k.sound("minecraft:entity.wolf.ambient", .19, 1.4);
        }
    }
}
