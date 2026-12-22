package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Blocking: Running Guard's wake, Kite Shield's return and Slide Tackle's bash. */
final class AgilityPairCuesE {
    static final int PUFF_EVERY = 4;
    static final double WAKE_LENGTH = 1.1D;
    static final int RETURN_TICKS = 10;
    static final int TACKLE_TICKS = 10;

    private AgilityPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.cue("running_guard", 20, AgilityPairCuesE::runningGuard);
        cues.cue("kite_shield", RETURN_TICKS, AgilityPairCuesE::kiteShield);
        cues.cue("slide_tackle", TACKLE_TICKS, AgilityPairCuesE::slideTackle);
    }

    /**
     * Rides the runner while the guard is up: a faint shield-shaped wake streams back off the shield face and small cloud
     * puffs kick from the heels; both fade in over the first ticks.
     */
    static void runningGuard(CueKit k) {
        Vec3 shield = k.shieldPoint(false);
        Vec3 back = AgilityArt.flatUnit(k.motion(), k.heading()).multiply(-1.0D);
        double fade = k.envelope(3, 5) * k.firstPersonFade(shield);
        k.mesh(0, AgilityArt.card(AgilityArt.STREAK, shield.add(back.multiply(WAKE_LENGTH * 0.5D)), back, Vec3.UP, WAKE_LENGTH, 0.26D)
                .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.35D * fade));
        k.mesh(1, AgilityArt.card(AgilityArt.STREAK, shield.add(back.multiply(0.2D)), back, Vec3.UP, 0.5D, 0.18D)
                .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.25D * fade));
        if (k.every(PUFF_EVERY)) {
            Vec3 heel = k.ground().add(back.multiply(0.35D)).add(0.0D, 0.05D, 0.0D);
            k.point(k.brush("minecraft:cloud"), heel, back.multiply(0.03D).add(0.0D, 0.01D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_generic", 0.5D, 1.3D);
        }
    }

    /** A bright ring flashes across the shield face and a wind streak shoots back toward the shooter; a charge back gusts at the feet. */
    static void kiteShield(CueKit k) {
        Vec3 toward = k.vector("toward", k.heading());
        Vec3 face = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : k.heading();
        Vec3 shield = k.shieldPoint(k.flag("main"));
        double ring = MotionArt.strength(k, 0, 6, 0.6D);
        MotionArt.halo(k, 0, shield.add(face.multiply(0.05D)), face, 0.3D + 0.15D * MotionArt.through(k, 0, 6), ring,
                SkillMaterial.BLOCKING_GLASS.packed());
        MotionArt.thrust(k, 1, shield, shield.add(face.multiply(2.5D)), 0.12D, 1, RETURN_TICKS - 1, SkillMaterial.AGILITY_AIR.packed());
        if (k.flag("refund")) {
            MotionArt.gust(k, 2, k.anchor().add(0.0D, 0.1D, 0.0D), Vec3.UP, 0.2D, 0.9D, 2, 7, SkillMaterial.AGILITY_AIR.packed());
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.8D, 1.4D);
        }
    }

    /**
     * The shield lands: a flash in the shield's banner colour at the contact, a level crescent of dust thrown out ahead
     * and a dust cone sprayed along the slide; a faster run throws a wider spray.
     */
    static void slideTackle(CueKit k) {
        Vec3 ahead = AgilityArt.flatUnit(k.vector("direction", k.heading()), new Vec3(0.0D, 0.0D, 1.0D));
        double power = Math.max(0.0D, Math.min(1.0D, k.number("power", 0.0D)));
        Rgb banner = k.color("banner", SkillMaterial.BLOCKING_SLATE);
        Vec3 hit = k.anchor();
        MotionArt.impact(k, 0, hit, 0.7D + 0.4D * power, 0, 6, banner.packed());
        Vec3 ground = k.groundAt(hit);
        Vec3 floor = (ground == null ? hit.add(0.0D, -0.6D, 0.0D) : ground).add(0.0D, 0.06D, 0.0D);
        MotionArt.sweep(k, 1, floor.add(ahead.multiply(0.6D)), ahead, 1.4D + 1.2D * power, 90.0D, 0, TACKLE_TICKS,
                SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), floor, ahead.add(0.0D, 0.25D, 0.0D), 30.0D + 15.0D * power, k.count(10 + (int) (8 * power)),
                    0.2D, 0.35D + 0.2D * power);
            k.sound("minecraft:item.shield.block", 1.0D, 0.6D);
            k.sound("minecraft:entity.zombie.attack_wooden_door", 0.5D, 1.2D);
        }
    }
}
