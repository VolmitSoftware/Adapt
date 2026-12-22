package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/**
 * Stealth leading Golemancy: Stealth's smoke carries the action, the golem's iron plates show the result. Hollow
 * Golem's chest plates part, its joints leak smoke while you ride and it clanks when you step out, Golem Cover's gray
 * flash and thread of smoke from the creature that turned, and Flanking Assassin's flash of the golem's eyes and the
 * glass sigil breaking on the struck creature.
 */
final class StealthGolemancyCues {
    static final int HOLLOW_TICKS = 12;
    static final int COVER_TICKS = 8;
    static final int FLANK_TICKS = 10;
    private static final int IRON = SkillMaterial.GOLEMANCY_IRON.packed();
    private static final int RUNE = SkillMaterial.GOLEMANCY_RUNE.packed();
    private static final Id IRON_BLOCK = Id.minecraft("iron_block");
    private static final double CHEST = 0.62D;
    private static final double PLATE_SLIDE = 0.45D;
    private static final double PLATE_OUT = 0.55D;
    private static final double THREAD_REACH = 24.0D;
    private static final int PHASE_ENTER = 0;
    private static final int PHASE_CREAK = 1;
    private static final int RIDE_PERIOD = 5;

    private StealthGolemancyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hollow_golem", HOLLOW_TICKS, StealthGolemancyCues::hollowGolem);
        cues.cue("hollow_ride", 1, StealthGolemancyCues::hollowRide);
        cues.cue("golem_cover", COVER_TICKS, StealthGolemancyCues::golemCover);
        cues.cue("flanking_assassin", FLANK_TICKS, StealthGolemancyCues::flankingAssassin);
    }

    /**
     * Hollow Golem. Enter: two iron plates on the chest part to either side and fade, with a low anvil creak. Creak:
     * the plates part again, slower, before the rider steps out. Exit: a ring of iron-gray smoke opens at chest height
     * and a few iron chips drop, with a clank.
     */
    static void hollowGolem(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, k.number("height", 2.7D) * CHEST, 0.0D);
        Vec3 dir = CueKit.flat(k.vector("dir", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 out = dir.lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.normalize();
        Vec3 side = CueKit.side(out);
        int phase = k.integer("phase", PHASE_ENTER);
        int age = k.age();
        if (phase <= PHASE_CREAK) {
            double open = Shells.ease(Math.min(1.0D, (age + 1.0D) / (phase == PHASE_ENTER ? 6.0D : 10.0D)));
            double alpha = 0.75D * k.envelope(2, 5);
            Id plate = TradeArt.blockTexture(IRON_BLOCK);
            Vec3 face = chest.add(out.multiply(PLATE_OUT));
            double slide = 0.18D + PLATE_SLIDE * open;
            k.mesh(0, StealthArt.pane(plate, face.add(side.multiply(slide)), out, 0.2D, 0.32D).tint(IRON).alpha(alpha));
            k.mesh(1, StealthArt.pane(plate, face.subtract(side.multiply(slide)), out, 0.2D, 0.32D).tint(IRON).alpha(alpha));
            StealthArt.curl(k, 2, chest, 0.5D, age * 30.0D, 200.0D, 0.1D, StealthArt.SMOKE, 0.4D * alpha);
            if (k.at(0)) {
                smoke(k, face, 2);
                k.sound(Id.minecraft("block.anvil.step"), chest, phase == PHASE_ENTER ? 0.5D : 0.7D,
                        phase == PHASE_ENTER ? 0.5D : 0.4D);
            }
            return;
        }
        double grown = 1.1D * Shells.ease(Math.min(1.0D, (age + 1.0D) / 5.0D));
        double alpha = 0.7D * k.envelope(2, 6);
        StealthArt.curl(k, 0, chest, grown, age * 40.0D, 330.0D, 0.18D, StealthArt.SMOKE, alpha);
        StealthArt.curl(k, 1, chest, grown * 0.8D, -age * 30.0D, 280.0D, 0.1D, IRON, 0.6D * alpha);
        Vec3 floor = k.groundAt(chest);
        StealthArt.pieces(k, 2, chest, Vec3.UP.add(out), IRON_BLOCK, 4, 0.06D, 0.07D,
                floor == null ? chest.y() - 1.6D : floor.y(), age, HOLLOW_TICKS);
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.iron_golem.step"), chest, 0.8D, 0.6D);
            k.sound(Id.minecraft("block.chain.fall"), chest, 0.5D, 0.7D);
        }
    }

    /** Hollow Golem while you ride, drawn on the golem: faint smoke leaks from its shoulder and knee joints. */
    static void hollowRide(CueKit k) {
        if (!k.every(RIDE_PERIOD)) {
            return;
        }
        Vec3 base = k.anchor();
        double height = k.number("height", 2.7D);
        int joint = (k.age() / RIDE_PERIOD) % 4;
        double across = joint % 2 == 0 ? 0.45D : -0.45D;
        double up = joint < 2 ? 0.78D : 0.28D;
        Vec3 side = CueKit.side(CueKit.flat(k.vector("dir", new Vec3(0.0D, 0.0D, 1.0D))));
        smoke(k, base.add(side.multiply(across)).add(0.0D, height * up, 0.0D), 1);
    }

    /**
     * Golem Cover: a ring of gray flashes round the golem's chest and fades, a thin thread of smoke runs from the
     * creature that turned, and the golem clanks.
     */
    static void golemCover(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, k.number("height", 2.7D) * CHEST, 0.0D);
        int age = k.age();
        double grown = 0.9D * Shells.ease(Math.min(1.0D, (age + 1.0D) / 4.0D));
        double alpha = 0.6D * k.envelope(1, 6);
        StealthArt.curl(k, 0, chest, grown, age * 50.0D, 340.0D, 0.16D, IRON, alpha);
        Vec3 from = k.vector("from", null);
        if (from != null) {
            Vec3 along = chest.subtract(from.add(0.0D, 1.0D, 0.0D));
            double reach = Math.min(THREAD_REACH, along.length());
            StealthArt.tongue(k, 1, from.add(0.0D, 1.0D, 0.0D), along, reach, 0.0D, 0.07D, StealthArt.SMOKE, 0.45D * alpha);
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.anvil.step"), chest, 0.4D, 1.4D);
        }
    }

    /**
     * Flanking Assassin, drawn on the struck creature: two small flashes of the golem's rune light show where its eyes
     * were and fade, and a pane of tinted glass breaks in pieces at the creature's chest.
     */
    static void flankingAssassin(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, k.number("height", 1.8D) * 0.6D, 0.0D);
        int age = k.age();
        Vec3 eyes = k.vector("from", null);
        if (eyes != null && age < 4) {
            Vec3 across = CueKit.side(CueKit.flat(chest.subtract(eyes)));
            double alpha = 0.8D * (1.0D - age / 4.0D);
            Id star = StealthArt.STAR;
            k.mesh(0, StealthArt.facing(star, eyes.add(across.multiply(0.12D)), chest.subtract(eyes), 0.1D).tint(RUNE).alpha(alpha));
            k.mesh(1, StealthArt.facing(star, eyes.subtract(across.multiply(0.12D)), chest.subtract(eyes), 0.1D).tint(RUNE).alpha(alpha));
        }
        Vec3 floor = k.groundAt(chest);
        StealthArt.pieces(k, 2, chest, Vec3.UP, StealthArt.TINTED_GLASS, 5, 0.04D, 0.05D,
                floor == null ? chest.y() - 1.2D : floor.y(), age, FLANK_TICKS);
        if (k.at(0)) {
            k.sound(Id.minecraft("block.glass.break"), chest, 0.4D, 0.6D);
        }
    }
}
