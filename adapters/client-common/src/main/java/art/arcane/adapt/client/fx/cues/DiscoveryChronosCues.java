package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Chronos: Discovery's brass on the reading, Chronos' dial, hands, sand and rewind trail. */
final class DiscoveryChronosCues {
    static final int MODE_MARK = 0;
    static final int MODE_DEPART = 1;
    static final int MODE_ARRIVE = 2;
    static final int MODE_SWING = 0;
    static final int MODE_SHOT = 1;
    static final int MODE_AURA = 2;
    private static final double MARK_RADIUS = 0.9D;
    private static final double SELECT_DEGREES = 90.0D;
    private static final double HAND_RADIUS = 0.45D;
    private static final double AURA_HAND_RADIUS = 0.3D;
    private static final double HAND_TURN = 5.0D;
    private static final double SHOT_STREAK = 1.6D;
    private static final double SPIN_RADIUS = 0.7D;
    private static final int SPIN_TICKS = 12;
    private static final int MIN_GLYPHS = 2;
    private static final int MAX_GLYPHS = 6;
    private static final int LEVELS_PER_GLYPH = 3;
    private static final int SAND_GRAINS = 5;

    private DiscoveryChronosCues() {
    }

    /**
     * First Sight Mark. Marking and picking, for the owner alone: a brass clock face lies at the feet and fades, with a
     * brass glint at its centre; picking an older mark turns two hands a quarter turn for each place back. Recalling:
     * the rewind trail streams from the departure point to the mark under a low bell, and at the mark a clock face
     * opens outward in a fall of sand. Everyone near either end sees the trail and the arrival.
     */
    static void firstSightMark(CueKit k) {
        int mode = k.integer("mode", MODE_MARK);
        if (mode == MODE_MARK) {
            if (!k.isSelf("viewer")) {
                return;
            }
            Vec3 floor = k.ground();
            int slot = k.integer("slot", -1);
            if (slot >= 0) {
                if (k.age() < 6) {
                    ChronosArt.hands(k, floor.add(0.0D, 0.04D, 0.0D), 0.7D, 2, SELECT_DEGREES * slot + k.age() * 4.0D);
                }
                if (k.at(0)) {
                    k.sound("minecraft:item.book.page_turn", 0.4D, 1.1D);
                }
                return;
            }
            double alpha = DiscoveryArt.envelope(k.age(), 0, 3, k.lifetime(), 8);
            ChronosArt.heldDial(k, 0, floor, MARK_RADIUS, 0.7D * alpha);
            DiscoveryArt.star(k, 1, floor.add(0.0D, 0.12D, 0.0D), 0.1D, alpha);
            if (k.at(0)) {
                k.sound("minecraft:block.lever.click", 0.4D, 1.4D);
            }
            return;
        }
        Vec3 from = k.anchor();
        if (mode == MODE_DEPART) {
            Vec3 to = from.add(ChronosArt.path(k));
            if (k.at(0)) {
                ChronosArt.rewindTrail(k, from, to, 4, 0.06D);
                ChronosArt.closing(k, from.add(0.0D, 0.05D, 0.0D), MARK_RADIUS, 6, 0.05D);
                k.sound("minecraft:block.bell.resonate", 0.5D, k.flag("back") ? 0.8D : 0.6D);
            }
            DiscoveryArt.star(k, 0, from.add(0.0D, 1.0D, 0.0D), 0.12D * (1.0D - k.progress()),
                    k.nearCamera(from.add(0.0D, 1.0D, 0.0D)));
            return;
        }
        if (k.at(0)) {
            ChronosArt.pulse(k, from.add(0.0D, 0.05D, 0.0D), 0.3D, 6, 0.08D);
            ChronosArt.sandFall(k, from.add(0.0D, 1.8D, 0.0D), SAND_GRAINS, 0.3D);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.6D);
        }
        DiscoveryArt.star(k, 0, from.add(0.0D, 0.9D, 0.0D), 0.14D * (1.0D - k.progress()),
                k.nearCamera(from.add(0.0D, 0.9D, 0.0D)));
    }

    /**
     * Seen It Coming, seen by everyone. A swing that comes late: two brass clock hands turn slowly level over the mob's
     * chest and fade, with a soft low take of the allay. A slowed shot: a pale stretched streak trails behind the arrow
     * under a small pair of turning hands. A read mob the whole while it is slowed: one pair of faint hands and a single
     * glint.
     */
    static void seenItComing(CueKit k) {
        int mode = k.integer("mode", MODE_SWING);
        if (mode == MODE_SHOT) {
            Vec3 at = k.anchor();
            Vec3 along = ChronosArt.path(k);
            Vec3 heading = along.lengthSquared() < 1.0E-6D ? Vec3.UP : along.normalize();
            if (k.at(0)) {
                MeshArt.streak(k, ChronosArt.BLADE_BAND, at, at.subtract(heading.multiply(SHOT_STREAK)), 0.04D, k.lifetime(),
                        SkillMaterial.CHRONOS_SAND.packed());
            }
            ChronosArt.hands(k, at, AURA_HAND_RADIUS, 2, k.age() * HAND_TURN);
            return;
        }
        Vec3 chest = k.anchor().add(0.0D, k.number("height", 1.8D) * 0.6D, 0.0D);
        if (mode == MODE_AURA) {
            ChronosArt.hands(k, chest, AURA_HAND_RADIUS, 2, k.age() * HAND_TURN * 0.5D);
            if (k.at(0)) {
                k.point(k.brush("minecraft:end_rod"), chest, new Vec3(0.0D, 0.01D, 0.0D));
            }
            return;
        }
        ChronosArt.hands(k, chest, HAND_RADIUS, 2, k.age() * HAND_TURN);
        if (k.at(0)) {
            k.sound("minecraft:entity.allay.item_taken", 0.4D, 0.5D);
        }
    }

    /**
     * Spent Years, seen by everyone near. Brass glyph cards, two plus one for every three levels paid up to six, spiral in
     * from the body to the clock in the hand while a clock face holds still at the hand, under one low experience orb
     * pickup. The level bar itself drains on the
     * client of the player who pays.
     */
    static void spentYears(CueKit k) {
        Vec3 hand = DiscoveryArt.held(k);
        double t = Shells.ease((k.age() + 1.0D) / SPIN_TICKS);
        int glyphs = Math.max(MIN_GLYPHS, Math.min(MAX_GLYPHS, MIN_GLYPHS + k.integer("levels", 0) / LEVELS_PER_GLYPH));
        for (int glyph = 0; glyph < glyphs; glyph++) {
            double angle = glyph * Math.PI * 2.0D / glyphs + k.age() * 0.5D;
            double radius = SPIN_RADIUS * (1.0D - t);
            Vec3 at = hand.add(Math.cos(angle) * radius, 0.25D * (1.0D - t), Math.sin(angle) * radius);
            DiscoveryArt.star(k, glyph, at, 0.05D, DiscoveryArt.envelope(k.age(), 0, 2, SPIN_TICKS, 3) * k.nearCamera(at));
        }
        ChronosArt.heldDial(k, MAX_GLYPHS, hand.add(0.0D, -0.02D, 0.0D), 0.18D,
                0.8D * DiscoveryArt.envelope(k.age(), 0, 3, k.lifetime(), 5));
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.4D, 0.6D);
        }
    }
}
