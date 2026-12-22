package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/**
 * Stealth leading Agility: smoke and stone carry the action, Agility's pale air shows the result. Gargoyle's perch dust,
 * dive streak and landing; Rooftop Chain's streak off the shoulders; Pounce Strike's shattered sigil and low arc.
 */
final class StealthAgilityCues {
    static final int PHASE_PERCH = 0;
    static final int PHASE_DIVE = 1;
    static final int PHASE_LAND = 2;
    static final int PHASE_CRACK = 3;
    private static final int STREAK_TICKS = 10;
    private static final double STREAK_REACH = 16.0D;
    private static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    private static final Id STONE = Id.minecraft("stone");

    private StealthAgilityCues() {
    }

    static void register(CueSet cues) {
        cues.cue("gargoyle", 12, StealthAgilityCues::gargoyle);
        cues.cue("rooftop_chain", 10, StealthAgilityCues::rooftopChain);
        cues.cue("pounce", 10, StealthAgilityCues::pounce);
    }

    /**
     * Gargoyle by phase. Perch: gray dust settles off the shoulders. Dive: a dark streak from the wall to the landing.
     * Land: stone chips and a puff of smoke with a muffled thud. Crack: the warning for a player target.
     */
    static void gargoyle(CueKit k) {
        Vec3 at = k.anchor();
        int phase = k.integer("phase", PHASE_DIVE);
        int age = k.age();
        if (phase == PHASE_PERCH) {
            Vec3 floor = k.groundAt(at);
            StealthAgilityCues.chips(k, 0, at.add(0.0D, 1.3D, 0.0D), 3, floor == null ? at.y() - 0.4D : floor.y(), age, 12);
            if (k.at(0)) {
                k.sound(Id.minecraft("block.stone.hit"), at, 0.2D, 1.4D);
            }
            return;
        }
        if (phase == PHASE_DIVE) {
            Vec3 to = k.vector("to", at.add(0.0D, 0.0D, 1.0D));
            streak(k, 0, at.add(0.0D, 0.9D, 0.0D), to.add(0.0D, 0.9D, 0.0D).subtract(at.add(0.0D, 0.9D, 0.0D)), 0.14D);
            if (k.at(0)) {
                k.sound(Id.minecraft("entity.phantom.swoop"), at, 0.4D, 0.7D);
            }
            return;
        }
        Vec3 floor = k.groundAt(at);
        double floorY = floor == null ? at.y() - 1.0D : floor.y();
        int count = phase == PHASE_CRACK ? 6 : 5;
        StealthAgilityCues.chips(k, 0, at.add(0.0D, 0.2D, 0.0D), count, floorY, age, 12);
        if (k.at(0)) {
            smoke(k, at.add(0.0D, 0.2D, 0.0D), 3);
            k.sound(Id.minecraft(phase == PHASE_CRACK ? "block.stone.break" : "block.stone.fall"), at,
                    phase == PHASE_CRACK ? 0.6D : 0.5D, phase == PHASE_CRACK ? 0.8D : 0.6D);
        }
    }

    /** Rooftop Chain: a quick dark streak trails off the shoulders and the kill gives a small puff of smoke. */
    static void rooftopChain(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 back = k.vector("dir", new Vec3(0.0D, 0.0D, -1.0D));
        streak(k, 0, at.add(0.0D, 1.3D, 0.0D), back, 0.1D);
        Vec3 body = k.vector("body", at);
        if (k.at(0)) {
            smoke(k, body.add(0.0D, 0.6D, 0.0D), 3);
            k.sound(Id.minecraft("item.armor.equip_leather"), at, 0.4D, 1.6D);
        }
    }

    /**
     * Pounce Strike: the sigil's tinted glass shatters off the body in shards, and a dark arc marks where the strike
     * came from, with the air dash whoosh pitched low.
     */
    static void pounce(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 from = k.vector("from", at.add(0.0D, 0.0D, -2.0D));
        streak(k, 0, from.add(0.0D, 1.0D, 0.0D), at.add(0.0D, 1.0D, 0.0D).subtract(from.add(0.0D, 1.0D, 0.0D)), 0.12D);
        Vec3 head = at.add(0.0D, k.number("height", 1.8D) + 0.35D, 0.0D);
        Vec3 floor = k.groundAt(at);
        StealthArt.pieces(k, 2, head, Vec3.UP, StealthArt.TINTED_GLASS, 5, 0.03D, 0.05D,
                floor == null ? at.y() : floor.y(), k.age(), 10);
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.phantom.flap"), at, 0.6D, 0.7D);
            k.sound(Id.minecraft("block.glass.break"), head, 0.4D, 0.6D);
        }
    }

    private static void streak(CueKit k, int slot, Vec3 root, Vec3 along, double width) {
        double fade = 1.0D - k.age() / (double) STREAK_TICKS;
        double reach = Math.min(STREAK_REACH, along.length());
        StealthArt.tongue(k, slot, root, along, reach, 0.0D, width, StealthArt.SMOKE_DARK, 0.7D * fade);
        StealthArt.tongue(k, slot + 1, root, along, reach * 0.8D, 0.0D, width * 0.5D, AIR, 0.35D * fade);
    }

    private static void chips(CueKit k, int slot, Vec3 origin, int count, double floorY, int age, int life) {
        StealthArt.pieces(k, slot + 2, origin, Vec3.UP, STONE, count, 0.04D, 0.04D, floorY, age, life);
    }
}
