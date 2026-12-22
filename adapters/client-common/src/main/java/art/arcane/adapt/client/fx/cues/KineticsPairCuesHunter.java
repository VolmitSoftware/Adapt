package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Hunter mutation: Brought to Bay, Pounce and Staked Snare. */
final class KineticsPairCuesHunter {
    static final int BAY_TICKS = 50;
    static final int POUNCE_TICKS = 10;
    static final int STAKE_TICKS = 200;
    private static final Id STONE = Id.minecraft("stone");
    private static final Id TRIPWIRE_HOOK = Id.minecraft("tripwire_hook");
    private static final Vec3 POST = new Vec3(0.08D, 0.45D, 0.08D);

    private KineticsPairCuesHunter() {
    }

    static void register(CueSet cues) {
        cues.cue("brought_to_bay", BAY_TICKS, KineticsPairCuesHunter::broughtToBay);
        cues.cue("pounce", POUNCE_TICKS, KineticsPairCuesHunter::pounce);
        cues.cue("staked_snare", STAKE_TICKS, KineticsPairCuesHunter::stakedSnare);
    }

    /**
     * Brought to Bay. Phase 0 where the prey is thrown: a white air thrust runs along the throw and a few blood drops
     * trail off it, with the knockback swish. Phase 1 at the struck face: an orange impact flash, the struck block's
     * crumbs and blood spray burst from it with the heavy mace smash and a low thud; a pinned creature then shows a
     * small ring of crits at its feet for the pin time.
     */
    static void broughtToBay(CueKit k) {
        Vec3 direction = flatUnit(k.vector("direction", null), k.heading());
        if (k.integer("phase", 0) == 0) {
            double blocks = Math.max(1.0D, k.number("blocks", 4.0D));
            Vec3 end = k.anchor().add(direction.multiply(Math.min(3.0D, blocks * 0.4D)));
            MotionArt.thrust(k, 0, k.anchor(), end, 0.05D, 0, 6, SkillMaterial.KINETICS_AIR.packed());
            if (k.during(0, 6) && k.every(2)) {
                k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), k.anchor().add(direction.multiply(0.2D * k.age())), 2, 0.1D, 0.02D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.knockback", 0.6D, 0.8D);
            }
            return;
        }
        int pin = Math.max(0, k.integer("pin", 0));
        boolean wall = k.flag("wall");
        if (k.at(0)) {
            MotionArt.impact(k, 0, k.anchor(), 0.6D, 0, 4, SkillMaterial.KINETICS_IMPACT.packed());
            k.cone(k.block(k.id("block", STONE)), k.anchor(), direction.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 50.0D,
                    wall ? 10 : 6, 0.1D, 0.25D);
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), k.anchor(), 4, 0.15D, 0.05D);
            k.sound("minecraft:item.mace.smash_ground_heavy", 0.8D, 0.9D);
            k.sound("minecraft:entity.generic.big_fall", 0.5D, 0.6D);
        } else if (k.age() < 4) {
            MotionArt.impact(k, 0, k.anchor(), 0.6D, 0, 4, SkillMaterial.KINETICS_IMPACT.packed());
        }
        if (pin > 0 && k.age() < pin && k.every(5)) {
            k.ring(k.brush("minecraft:crit"), floorUnder(k).add(0.0D, 0.1D, 0.0D), 0.45D, 6, 0.0D, 0.01D);
        }
    }

    /**
     * Pounce. Phase 0 on the braced player: a faint blood line from the chest to the chosen creature, fading in over 3
     * ticks and out over the last 5. Phase 1 at take-off: the ground block's crumbs and hide dust kick up inside a white
     * gust ring, with the goat's long jump. Phase 2 at the landing: an orange crack and a white pressure ring run out,
     * crumbs and blood fly, with the heavy smash.
     */
    static void pounce(CueKit k) {
        int phase = k.integer("phase", 0);
        if (phase == 0) {
            Vec3 to = k.vector("to", null);
            if (to == null) {
                return;
            }
            Vec3 chest = k.anchor().add(0.0D, 1.1D, 0.0D);
            double strength = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * Math.min(1.0D, (POUNCE_TICKS - k.age()) / 5.0D);
            Looks.tether(k, 0, chest, k.anchor().add(to), 0.015D, 0.5D * strength * k.firstPersonFade(chest),
                    SkillMaterial.HUNTER_BLOOD.packed());
            return;
        }
        Vec3 floor = k.ground().add(0.0D, 0.1D, 0.0D);
        if (phase == 1) {
            MotionArt.gust(k, 0, k.ground(), 0.3D, 1.2D, 0, 6, SkillMaterial.KINETICS_AIR.packed());
            if (k.at(0)) {
                k.scatter(k.block(k.id("block", STONE)), floor, 8, 0.4D, 0.12D);
                k.scatter(k.dust(SkillMaterial.HUNTER_HIDE, 0.8F), floor, 5, 0.4D, 0.05D);
                k.sound("minecraft:entity.goat.long_jump", 0.9D, 0.9D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 1.5D));
        MotionArt.crack(k, 0, k.ground(), radius, 0, POUNCE_TICKS, SkillMaterial.KINETICS_IMPACT.packed());
        Looks.wave(k, 1, floor, 0.4D, radius * 2.0D, 0, 6, 3, SkillMaterial.KINETICS_AIR.packed());
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", STONE)), floor, 12, radius * 0.5D, 0.15D);
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), floor.add(0.0D, 0.6D, 0.0D), 4, 0.3D, 0.05D);
            k.sound("minecraft:item.mace.smash_ground_heavy", 1.0D, 0.9D);
        }
    }

    /**
     * Staked Snare. Phase 0 at the target's feet: a hide stake stands in the ground with a taut bone string down to it,
     * fading in over 3 ticks and out over the last 5 of the stake's time, with the tripwire attach and a puff of the
     * ground block. Phase 1 at the stake when a crosser is caught: the string flashes and bone dust snaps off it, with
     * the tripwire click.
     */
    static void stakedSnare(CueKit k) {
        Vec3 base = floorUnder(k);
        Vec3 top = base.add(0.0D, POST.y(), 0.0D);
        Vec3 tie = base.add(0.35D, 0.02D, 0.2D);
        if (k.integer("phase", 0) == 1) {
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.HUNTER_BONE, 0.5F), top, 4, 0.1D, 0.04D);
                k.sound("minecraft:block.tripwire.click_on", 0.8D, 0.9D);
            }
            if (k.age() < 4) {
                Looks.tether(k, 0, top, tie, 0.03D, 0.9D * (1.0D - k.age() / 4.0D), SkillMaterial.HUNTER_BONE.packed());
            }
            return;
        }
        int ticks = Math.max(1, Math.min(STAKE_TICKS, k.integer("ticks", STAKE_TICKS)));
        if (k.age() >= ticks) {
            return;
        }
        double strength = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * Math.min(1.0D, (ticks - k.age()) / 5.0D);
        k.mesh(0, WorldMeshes.box(base.add(0.0D, POST.y() * 0.5D - 0.1D, 0.0D),
                new Transform(Vec3.ZERO, Quat.IDENTITY, POST, Quat.IDENTITY)).tint(SkillMaterial.HUNTER_HIDE.packed()).alpha(strength));
        Looks.tether(k, 1, top, tie, 0.015D, 0.8D * strength, SkillMaterial.HUNTER_BONE.packed());
        if (k.at(0)) {
            k.point(k.item(TRIPWIRE_HOOK), top, Vec3.ZERO);
            k.scatter(k.block(k.id("block", STONE)), base.add(0.0D, 0.1D, 0.0D), 4, 0.15D, 0.05D);
            k.sound("minecraft:block.tripwire.attach", 0.8D, 1.0D);
        }
    }

    /** The ground face under the anchor, or the anchor itself where none is in reach. */
    private static Vec3 floorUnder(CueKit k) {
        Vec3 ground = k.groundAt(k.anchor());
        return ground == null ? k.anchor() : ground;
    }

    private static Vec3 flatUnit(Vec3 given, Vec3 fallback) {
        Vec3 flat = given == null ? Vec3.ZERO : given.withY(0.0D);
        if (flat.lengthSquared() > 1.0E-6D) {
            return flat.normalize();
        }
        Vec3 other = fallback.withY(0.0D);
        return other.lengthSquared() > 1.0E-6D ? other.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }
}
