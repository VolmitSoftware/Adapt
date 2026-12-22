package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.RewindShade;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Chronos's cues for going back: rewinds, recalls, echoes and afterimages along a path. */
final class ChronosAdaptRewindCues {
    private static final Rgb ASH = Rgb.of(0x6E6455);
    private static final double MARK_RISE = 6.0D;

    private ChronosAdaptRewindCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rewind", 2, ChronosAdaptRewindCues::rewind);
        cues.cue("rewind_arrive", 3, ChronosAdaptRewindCues::rewindArrive);
        cues.cue("rewind_fizzle", 1, ChronosAdaptRewindCues::rewindFizzle);
        cues.cue("rewind_mark", 10, ChronosAdaptRewindCues::rewindMark);
        cues.hard("rewind_trace", RewindShade.DURATION, ChronosAdaptRewindCues::rewindTrace);
        cues.cue("recall", 2, ChronosAdaptRewindCues::recall);
        cues.cue("recall_blink", 100, ChronosAdaptRewindCues::recallBlink);
        cues.cue("rewound_companion", 4, ChronosAdaptRewindCues::rewoundCompanion);
        cues.cue("echo", 2, ChronosAdaptRewindCues::echo);
        cues.cue("echo_trail", 4, ChronosAdaptRewindCues::echoTrail);
        cues.hard("echo_strike", 3, ChronosAdaptRewindCues::echoStrike);
        cues.cue("dejavu", 3, ChronosAdaptRewindCues::dejavu);
    }

    /**
     * The snap back: sand runs along the path to the marked moment and a small ring closes where the player leaves.
     * The rewinding player's own copy is anchored at the feet and skips the path, which would run through the camera.
     */
    private static void rewind(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        boolean self = k.firstPersonActor();
        if (k.at(0)) {
            if (!self && path.lengthSquared() > 1.0E-4D) {
                Vec3 ground = new Vec3(0.0D, -0.4D, 0.0D);
                ChronosArt.streak(k, from.add(path).add(ground), from.add(ground));
            }
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(1)) {
            ChronosArt.closing(k, from.add(0.0D, self ? 0.1D : -0.8D, 0.0D), 0.45D, 6, 0.05D);
        }
    }

    /** Landing in the past: a ring closes at the feet and a faint afterimage stands there, for onlookers only. */
    private static void rewindArrive(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 0.9D);
        }
        if (k.firstPersonActor()) {
            return;
        }
        if (k.at(0)) {
            ChronosArt.closing(k, center.add(0.0D, -0.9D, 0.0D), 0.6D, 8, 0.06D);
        }
        if (k.at(2)) {
            ChronosArt.ghost(k, center.add(0.0D, -0.9D, 0.0D), 1.8D, new Vec3(0.0D, 0.01D, 0.0D));
        }
    }

    /** A rewind with nothing to go back to: a little ash falls and a dull tick. */
    private static void rewindFizzle(CueKit k) {
        Vec3 center = k.anchor();
        CueKit.Brush ash = k.dust(ASH, 0.8F);
        int total = k.count(3);
        for (int mote = 0; mote < total; mote++) {
            k.point(ash, center.add(k.gauss(0.15D), k.gauss(0.15D), k.gauss(0.15D)), new Vec3(0.0D, -0.02D, 0.0D));
        }
        k.sound("minecraft:block.note_block.hat", 0.35D, 0.6D);
    }

    /**
     * Fixed historical positions, independent of the actor's current position. The actor in first person sees the
     * shades too, each thinned away as it nears their camera or the middle of their screen.
     */
    static void rewindTrace(CueKit k) {
        int steps = Math.min(RewindShade.LIMIT, k.integer("steps", 0));
        for (int i = 0; i < steps; i++) {
            int age = k.age() - i * RewindShade.GAP;
            if (age < 0 || age >= RewindShade.LIFE) {
                continue;
            }
            Vec3 feet = k.vector("feet" + i, null);
            Vec3 pose = k.vector("pose" + i, null);
            if (feet == null || pose == null) {
                continue;
            }
            double fade = RewindShade.strength(age);
            List<Transform> body = RewindShade.pose(pose.x(), pose.y(), pose.z());
            double alpha = 0.56 * fade * fade * ownView(k, feet, body);
            if (alpha <= 0.0D) {
                continue;
            }
            int slot = i * 6;
            for (Transform part : body) {
                k.mesh(slot++, WorldMeshes.box(feet, part).tint(0x100F1C).alpha(alpha));
            }
        }
    }

    /**
     * The marked moment: a faint standing afterimage where the player will come back to. Given a {@code pose}, a
     * glass shade of the player also stands at {@code feet} until the server ends the mark.
     */
    static void rewindMark(CueKit k) {
        Vec3 feet = k.vector("feet", k.anchor());
        Vec3 rise = new Vec3(0.0D, 0.006D, 0.0D);
        boolean own = k.firstPersonActor();
        if (k.at(0)) {
            if (!own) {
                ChronosArt.ghost(k, feet, 1.8D, rise);
            }
            k.sound("minecraft:item.lodestone_compass.lock", 0.5D, 1.6D);
        }
        if (k.at(8) && !own) {
            ChronosArt.ghost(k, feet, 1.8D, rise);
        }
        Vec3 pose = k.vector("pose", null);
        if (pose == null) {
            return;
        }
        List<Transform> body = RewindShade.pose(pose.x(), pose.y(), pose.z());
        double alpha = 0.56 * Math.min(1.0D, (k.age() + 1.0D) / MARK_RISE) * clearOfCamera(k, feet, body);
        if (alpha <= 0.0D) {
            return;
        }
        int slot = 0;
        for (Transform part : body) {
            k.mesh(slot++, WorldMeshes.box(feet, part).tint(0x100F1C).alpha(alpha));
        }
    }

    /**
     * How much of a shade standing at {@code feet} this viewer sees: all of it for onlookers; for the actor in first
     * person, nothing while any part is near the camera or inside the middle third of the screen, all of it from
     * {@link CueKit#NEAR_CAMERA} away and off centre.
     */
    static double ownView(CueKit k, Vec3 feet, List<Transform> body) {
        if (!k.firstPersonActor()) {
            return 1.0D;
        }
        double view = 1.0D;
        for (Transform part : body) {
            Vec3 centre = feet.add(part.translation());
            view = Math.min(view, Math.min(k.nearCamera(centre), offCentre(k.camera(), centre)));
        }
        return view;
    }

    /**
     * As {@link #ownView} without the middle of the screen: the mark is the spot the player aims to return to, so they
     * may look straight at it and only the camera's own reach hides it.
     */
    static double clearOfCamera(CueKit k, Vec3 feet, List<Transform> body) {
        if (!k.firstPersonActor()) {
            return 1.0D;
        }
        double view = 1.0D;
        for (Transform part : body) {
            view = Math.min(view, k.nearCamera(feet.add(part.translation())));
        }
        return view;
    }

    /** 0 well inside the middle third of the screen, rising to 1 at its edge; 1 behind the camera or without one. */
    private static double offCentre(CueKit.Camera camera, Vec3 at) {
        if (camera == null) {
            return 1.0D;
        }
        Vec3 offset = at.subtract(camera.position());
        double depth = offset.dot(camera.forward());
        if (depth <= 0.0D) {
            return 1.0D;
        }
        double tall = depth * Math.tan(Math.toRadians(Math.max(1.0D, Math.min(179.0D, camera.view().fov())) / 2.0D));
        double wide = tall * camera.width() / Math.max(1, camera.height());
        double edge = Math.max(Math.abs(offset.dot(camera.up())) / (tall / 3.0D),
                Math.abs(offset.dot(camera.right())) / (wide / 3.0D));
        return Math.max(0.0D, Math.min(1.0D, (edge - 0.6D) / 0.4D));
    }

    /** Instant Recall: afterimages along the recorded way collapse toward the arrival and a ring closes there. */
    private static void recall(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        if (k.at(0)) {
            if (path.lengthSquared() > 1.0E-4D) {
                ChronosArt.rewindTrail(k, from.add(path), from, 4, Math.min(0.3D, path.length() / 10.0D));
            }
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.5D);
        }
        if (k.at(1)) {
            ChronosArt.closing(k, from.add(0.0D, 1.0D, 0.0D), 0.7D, 10, 0.1D);
        }
    }

    /** Recall the Blink: a thin tear stands at the departure point while the way back is open. */
    private static void recallBlink(CueKit k) {
        int window = (int) Math.max(10.0D, Math.min(k.lifetime(), k.number("ticks", 60.0D)));
        if (k.age() >= window) {
            return;
        }
        Vec3 feet = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.3D, 1.4D);
        }
        double left = 1.0D - (double) k.age() / window;
        double open = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 6.0D), Math.min(1.0D, left * 4.0D));
        RiftArt.tear(k, feet.add(0.0D, 0.9D, 0.0D), k.look(), 1.6D, 0.3D, open, 0xF6D58A);
    }

    /** Rewound Companion: a streak runs back along the pet's way and a ring closes where it is put. */
    private static void rewoundCompanion(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        if (k.at(0)) {
            if (path.lengthSquared() > 1.0E-4D) {
                ChronosArt.streak(k, from, from.add(path));
            }
            k.sound("minecraft:entity.illusioner.mirror_move", 0.4D, 1.2D);
        }
        if (k.at(3)) {
            ChronosArt.closing(k, from.add(path).add(0.0D, 0.1D, 0.0D), 0.5D, 8, 0.06D);
        }
    }

    /** Temporal Echo: afterimages run out along the first flight as the duplicate leaves. */
    private static void echo(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = ChronosArt.path(k);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.35D);
        }
        if (k.at(1) && path.lengthSquared() > 1.0E-4D) {
            ChronosArt.streak(k, from, from.add(path));
        }
    }

    /** The echo projectile's wake: a sparse afterimage left behind it. */
    private static void echoTrail(CueKit k) {
        if (k.every(3)) {
            k.point(ChronosArt.sprite(k, ChronosArt.GHOST).tint(ChronosArt.SHADE), k.anchor(), k.motion().multiply(-0.15D));
        }
    }

    /** The server animates the shade and its sword. A single dark nick follows the backhand. */
    private static void echoStrike(CueKit k) {
        Vec3 side = CueKit.side(k.heading());
        double t = (k.age() + 1.0) / 3;
        Vec3 tip = side.multiply(.73 * t);
        Vec3[] path = {side.multiply(-.57).add(0, -.12, 0), side.multiply(-.24),
                k.heading().multiply(.17).add(0, .09, 0), tip.add(0, .18 * t, 0)};
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), path, new double[]{.002, .043, .028, .001})
                .tint(0x322940).alpha(.83 - .57 * t));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.6D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.5D, 1.4D);
        }
    }

    /** Deja Vu: two afterimages either side slide together into one. */
    private static void dejavu(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            Vec3 side = CueKit.side(k.heading());
            Vec3 feet = center.add(0.0D, -0.9D, 0.0D);
            ChronosArt.ghost(k, feet.add(side.multiply(0.5D)), 1.8D, side.multiply(-0.05D));
            ChronosArt.ghost(k, feet.add(side.multiply(-0.5D)), 1.8D, side.multiply(0.05D));
            k.sound("minecraft:entity.illusioner.mirror_move", 0.3D, 1.2D);
        }
        if (k.at(2)) {
            ChronosArt.closing(k, center, 0.4D, 6, 0.04D);
        }
    }
}
