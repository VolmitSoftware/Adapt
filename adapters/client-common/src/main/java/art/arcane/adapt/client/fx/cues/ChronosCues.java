package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;


/** Chronos's coded cues. */
public final class ChronosCues {
    static final int TIME_LORD_TICKS = 12;
    static final int ROOT_TICKS = 20;
    static final double THREAD_WIDTH = .078D;
    static final double PREY_THREAD_WIDTH = .09D;
    private ChronosCues() {
    }

    public static void register(CueSet cues) {
        ChronosHitCues.register(cues);
        ChronosFieldCues.register(cues);
        cues.cue("fast_hours_bank", 1, ChronosCues::fastHoursBank);
        cues.cue("accel", 4, ChronosCues::accel);
        cues.cue("growth", 2, ChronosCues::growth);
        cues.cue("bottle_empty", 4, ChronosCues::bottleEmpty);
        cues.cue("bottle_full", 1, ChronosCues::bottleFull);
        cues.cue("sand_pour", 4, ChronosCues::sandPour);
        cues.cue("root", ROOT_TICKS, ChronosCues::root);
        cues.cue("freeze", 6, ChronosCues::freeze);
        cues.cue("debt", 1, ChronosCues::debt);
        cues.cue("overtime", 2, ChronosCues::overtime);
        cues.cue("overtime_stretch", 1, ChronosCues::overtimeStretch);
        cues.cue("hourglass", 6, ChronosCues::hourglass);
        cues.cue("time_lord_restored", TIME_LORD_TICKS, ChronosCues::timeLordRestored);
        cues.cue("slowfall", 1, ChronosCues::slowfall);
        cues.cue("pocket_drift", 1, ChronosCues::pocketDrift);
        cues.cue("restore", 2, ChronosCues::restore);
        cues.cue("overclock", 6, ChronosCues::overclock);
        cues.cue("season_turn", 1, ChronosCues::seasonTurn);
        ChronosAdaptRewindCues.register(cues);
        ChronosPairCues.register(cues);
    }

    /** Fast Hours' bank around the dome's foot: a band of sand filled round as far as the time already earned. */
    private static void fastHoursBank(CueKit k) {
        double radius = k.number("radius", 3.0D);
        int cap = Math.max(1, Math.min(24, k.integer("cap", 12)));
        int banked = Math.max(0, Math.min(cap, k.integer("banked", 0)));
        if (banked == 0) {
            return;
        }
        ChronosArt.bank(k, k.anchor().add(0.0D, 0.06D, 0.0D), radius, (double) banked / cap);
    }

    /** Time spent on a block: two hands turn once over the face and a ring goes out, with a quickening tick. */
    private static void accel(CueKit k) {
        Vec3 face = k.anchor();
        if (k.at(0)) {
            ChronosArt.pulse(k, face, 0.5D, 10, 0.03D);
            k.sound("minecraft:block.note_block.hat", 0.4D, 1.5D);
        }
        if (k.during(0, 3)) {
            ChronosArt.hands(k, face.add(0.0D, 0.05D, 0.0D), 0.35D, 2, 60.0D * k.age());
        }
    }

    /** A crop or station given time: one ring at its base and a chime. */
    private static void growth(CueKit k) {
        if (k.at(0)) {
            ChronosArt.pulse(k, k.anchor(), 0.45D, 8, 0.03D);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.5D);
        }
    }

    /** The bottle runs dry: a low note, then a dead tick. */
    private static void bottleEmpty(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bass", 0.35D, 0.7D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.note_block.hat", 0.35D, 0.6D);
        }
    }

    /** The bottle fills: one high chime; the bottle's fill model shows the rest. */
    private static void bottleFull(CueKit k) {
        k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.9D);
    }

    /** A short pour of sand from about a block up. */
    private static void sandPour(CueKit k) {
        if (k.at(0)) {
            ChronosArt.sandFall(k, k.anchor().add(0.0D, 1.1D, 0.0D), 5, 0.06D);
            k.sound("minecraft:block.sand.place", 0.4D, 1.4D);
        }
    }

    /**
     * A thread catches, then draws its tail into the contact point. Rooted Prey's thread is brass with a bone tip that
     * stays at its end, and two blood drops fall from there to the ground and spread.
     */
    static void root(CueKit k) {
        ChronosBind bind = ChronosBind.read(k.args());
        if (k.at(0)) {
            k.sound(bind.sound, k.anchor(), bind.volume, bind.pitch);
        }
        double width = k.number("width", .6);
        Vec3 forward = k.heading();
        catchThread(k, bind, forward, width, k.age(), 0);
        if (bind == ChronosBind.ECHO) {
            catchThread(k, bind, forward, width, k.age() - 2, 1);
        }
        if (bind == ChronosBind.ROOTED_PREY) {
            preyResult(k, bind, forward, width);
        }
    }

    /** Rooted Prey's Hunter result: the bone tip riding and then holding the thread's end, and the blood it draws. */
    private static void preyResult(CueKit k, ChronosBind bind, Vec3 forward, double width) {
        int ticks = bind.ticks();
        Vec3 tip = k.anchor().add(bind.point(forward, width, Math.min(ticks, k.age() + 1)));
        if (k.age() < ticks + 7) {
            double alpha = k.age() <= ticks + 3 ? 1.0D : (ticks + 7.0D - k.age()) / 4.0D;
            k.mesh(2, WorldMeshes.piece(tip, FxPiece.SHARD, new Transform(Vec3.ZERO, Quat.IDENTITY,
                    new Vec3(0.05D, 0.16D, 0.05D), Quat.IDENTITY)).tint(SkillMaterial.HUNTER_BONE.packed()).alpha(alpha));
        }
        int fall = k.age() - ticks;
        Vec3 end = k.anchor().add(bind.point(forward, width, ticks));
        Vec3 floor = k.groundAt(end);
        Vec3 ground = floor == null ? new Vec3(end.x(), k.anchor().y() + CueKit.GROUND_LIFT, end.z()) : floor;
        if (fall >= 0 && fall < 4) {
            for (int drop = 0; drop < 2; drop++) {
                double start = end.y() - 0.06D * drop;
                double y = Math.max(ground.y(), start - 0.04D * fall * (fall + 1));
                k.mesh(3 + drop, WorldMeshes.sphere(MeshArt.BAND, new Vec3(end.x() + 0.05D * (drop - 0.5D), y, end.z()), 0.04D)
                        .tint(SkillMaterial.HUNTER_BLOOD.packed()));
            }
        }
        if (fall >= 1 && fall <= 10) {
            double radius = 0.12D * (10 - fall) / 9.0D;
            if (radius > 1.0E-3D) {
                k.mesh(5, WorldMeshes.disc(MeshArt.BAND, ground, 0.0D, radius).segments(16).tint(SkillMaterial.HUNTER_BLOOD.packed()));
            }
        }
    }

    private static void catchThread(CueKit k, ChronosBind bind, Vec3 forward, double width, int age, int slot) {
        if (age < 0 || age >= bind.ticks() + 3) {
            return;
        }
        double head = Math.min(bind.ticks(), age + 1);
        double tail = Math.max(0, age - 3);
        Vec3[] points = new Vec3[9];
        for (int i = 0; i < points.length; i++) {
            points[i] = bind.point(forward, width, head + (tail - head) * i / 8).add(0, -.12 * slot, 0);
        }
        boolean prey = bind == ChronosBind.ROOTED_PREY;
        MeshArt.taper(k, slot, slot == 0 ? bind.tint : 0x362746, prey ? PREY_THREAD_WIDTH : THREAD_WIDTH,
                .96 * Math.min(1, (head - tail) / 2), points);
    }

    /** A single fleck pinned to the point where a projectile stopped. */
    private static void freeze(CueKit k) {
        double size = 0.26 * (1 - k.progress());
        k.mesh(0, WorldMeshes.sprite(Shells.texture("star"), k.anchor(), size, size * 1.7)
                .turn(0.34).tint(0xF6D6FF));
    }

    /** Borrowed Time's debt moving: a sand step; the HUD hourglass shows what is owed. */
    private static void debt(CueKit k) {
        k.sound("minecraft:block.sand.step", 0.3D, 1.0D);
    }

    /** Overtime: one clock ring sweeps round the chest. */
    private static void overtime(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            ChronosArt.sweep(k, ChronosArt.BLADE_BAND, chest, 0.7D, 0.14D, -90.0D, 300.0D, 0.12D);
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 0.8D);
        }
    }

    /** A stretched effect: a chime; the effect icon's ring shows the extra time. */
    private static void overtimeStretch(CueKit k) {
        k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
    }

    /**
     * The hourglass: with {@code flip} it turns over once at the chest; otherwise one ring closes on the spot with the
     * bell.
     */
    private static void hourglass(CueKit k) {
        Vec3 neck = k.anchor().add(0.0D, 0.6D, 0.0D);
        if (k.flag("flip")) {
            double angle = Math.PI * Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
            Vec3 axis = Vec3.UP.multiply(Math.cos(angle)).add(CueKit.side(k.heading()).multiply(Math.sin(angle)));
            ChronosArt.hourglass(k, neck, axis, 0.4D, 0.3D);
            return;
        }
        if (k.at(0)) {
            ChronosArt.closing(k, neck, 0.45D, 10, 0.04D);
            k.sound("minecraft:block.bell.use", 0.6D, 0.5D);
        }
    }

    /** A restoration finished: a brass dial closes flat on the clicked block's top face, sand settles on it, a bell. */
    static void timeLordRestored(CueKit k) {
        double radius = Math.max(1.0D, Math.min(3.0D, k.number("radius", 2.0D) * 0.5D));
        if (k.at(0)) {
            ChronosArt.closing(k, k.anchor().add(0.0D, CueKit.GROUND_LIFT * 2.0D, 0.0D), radius, 12, radius * 0.07D);
            k.sound("minecraft:block.bell.resonate", 0.4D, 0.8D);
        }
        if (k.at(2)) {
            ChronosArt.sandFall(k, k.anchor().add(0.0D, 0.8D, 0.0D), 6, 0.3D);
        }
    }

    /** Slow fall starting or running out: one soft ring under the feet and a chime. */
    private static void slowfall(CueKit k) {
        ChronosArt.pulse(k, k.anchor(), 0.5D, 8, 0.03D);
        k.sound("minecraft:block.amethyst_block.chime", 0.3D, 0.8D);
    }

    /** A Pocket Watch drift pulse: the chime the server asks for, nothing drawn. */
    private static void pocketDrift(CueKit k) {
        double volume = k.number("volume", 0.0D);
        if (volume > 0.0D) {
            k.sound("minecraft:block.amethyst_block.chime", volume, k.number("pitch", 1.0D));
        }
    }

    /** Broken gear made whole: a ring and a glint where it reforms. */
    private static void restore(CueKit k) {
        Vec3 center = k.anchor();
        if (k.at(0)) {
            ChronosArt.closing(k, center, 0.5D, 10, 0.05D);
            k.sound("minecraft:block.anvil.use", 0.3D, 1.8D);
        }
        if (k.at(1)) {
            k.scatter(k.brush("adapt:xp_glint"), center, 3, 0.1D, 0.0D);
        }
    }

    /** Overclock cast: four hands spin fast over the head for a moment. */
    private static void overclock(CueKit k) {
        Vec3 dial = k.anchor().add(0.0D, 1.2D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.charge", 0.4D, 1.6D);
        }
        ChronosArt.hands(k, dial, 0.5D, 4, 45.0D * k.age());
    }

    /** Season Turn: a few sprouts and a chime over each batch of crops it ages. */
    private static void seasonTurn(CueKit k) {
        k.scatter(k.brush("adapt:sprout"), k.anchor().add(0.0D, 0.6D, 0.0D), 4, 0.3D, 0.02D);
        k.sound("minecraft:block.note_block.chime", 0.3D, 1.2D);
    }
}
