package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter leading Agility: Skyfang's dive and strike, Run Down's sprint hit and carried ramp, Near Miss's blood streak. */
final class HunterPairCuesA {
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int BONE = SkillMaterial.HUNTER_BONE.packed();
    private static final Id FEATHER = Id.minecraft("feather");
    static final int DIVE_TICKS = 10;
    static final int STRIKE_TICKS = 8;
    static final int RUN_TICKS = 6;
    static final int CARRY_TICKS = 12;
    static final int MISS_TICKS = 10;
    /** Longest blood streak a near miss draws toward its shooter, in blocks. */
    private static final double MISS_REACH = 16.0D;

    private HunterPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("skyfang_dive", DIVE_TICKS, HunterPairCuesA::skyfangDive);
        cues.cue("skyfang_strike", STRIKE_TICKS, HunterPairCuesA::skyfangStrike);
        cues.cue("run_down", RUN_TICKS, HunterPairCuesA::runDown);
        cues.cue("run_down_carry", CARRY_TICKS, HunterPairCuesA::runDownCarry);
        cues.cue("near_miss", MISS_TICKS, HunterPairCuesA::nearMiss);
    }

    /**
     * A bone-pale feather streak trails the diver's body, bending from where it came toward the prey, with a loose
     * feather shed every other tick and a low phantom swoop as the dive starts.
     */
    static void skyfangDive(CueKit k) {
        Vec3 body = k.at(0.0D, 0.9D, 0.0D);
        Vec3 prey = k.vector("prey", null);
        Vec3 toward = prey == null ? k.heading() : AgilityArt.flatUnit(prey.subtract(body), k.heading());
        Vec3 moving = CueKit.flat(k.motion());
        Vec3 back = (moving.lengthSquared() > 1.0E-4D ? moving.normalize() : toward).multiply(-1.0D);
        double alpha = 0.7D * AgilityArt.fade(k.age(), 4, DIVE_TICKS) * k.firstPersonFade(body);
        if (alpha > 0.0D) {
            Vec3 bend = CueKit.side(back).multiply(toward.dot(CueKit.side(back)) * 0.3D);
            Vec3[] path = {Vec3.ZERO, back.multiply(0.8D).add(bend.multiply(0.5D)), back.multiply(1.6D).add(bend)};
            k.mesh(0, WorldMeshes.ribbon(AgilityArt.STREAK, body, path, new double[]{0.06D, 0.04D, 0.001D})
                    .tint(BONE).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:cloud"), body.add(back.multiply(0.4D)), 2, 0.15D, 0.01D);
            k.sound("minecraft:entity.phantom.swoop", 0.6D, 0.7D);
        }
        if (k.every(2) && k.age() < DIVE_TICKS - 2 && k.firstPersonFade(body) > 0.0D) {
            k.scatter(k.item(FEATHER), body.add(back.multiply(0.6D)), 1, 0.15D, 0.02D);
        }
    }

    /**
     * Three dark-red talon rakes open on the struck face, with a sweep and a drop of blood; a refunded charge adds a
     * pale puff of air at the contact, the dash given back.
     */
    static void skyfangStrike(CueKit k) {
        Vec3 hit = k.anchor();
        Vec3 direction = HunterArt.level(k.vector("direction", null), k.heading());
        double alpha = 0.85D * HunterArt.fadeAfter(k.age(), 3, STRIKE_TICKS);
        for (int rake = 0; rake < 3; rake++) {
            Vec3 at = hit.add(CueKit.side(direction).multiply((rake - 1) * 0.12D));
            k.mesh(rake, HunterArt.nick(at, HunterArt.cut(direction, 20.0D), direction, 0.22D, 0.025D, BLOOD, alpha));
        }
        if (k.at(0)) {
            k.point(k.brush("minecraft:sweep_attack"), hit, Vec3.ZERO);
            k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), hit, 3, 0.15D, 0.05D);
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.0D);
            if (k.flag("refund")) {
                k.scatter(k.brush("minecraft:cloud"), hit.add(0.0D, 0.3D, 0.0D), 2, 0.1D, 0.02D);
            }
        }
    }

    /**
     * A thin wind streak trails from the runner's feet along the run; at full speed the swing adds a sweep at the hand
     * side and a raised strong hit.
     */
    static void runDown(CueKit k) {
        Vec3 heading = HunterArt.level(k.vector("direction", null), k.heading());
        Vec3 feet = k.ground().add(0.0D, 0.05D, 0.0D);
        double alpha = 0.6D * AgilityArt.fade(k.age(), 2, RUN_TICKS) * k.firstPersonFade(feet);
        if (alpha > 0.0D) {
            Vec3[] path = {Vec3.ZERO, heading.multiply(-0.9D).add(0.0D, 0.08D, 0.0D), heading.multiply(-1.8D).add(0.0D, 0.12D, 0.0D)};
            k.mesh(0, WorldMeshes.ribbon(AgilityArt.STREAK, feet, path, new double[]{0.05D, 0.03D, 0.001D})
                    .tint(AgilityArt.AIR).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:cloud"), feet, 2, 0.12D, 0.01D);
            if (k.flag("full")) {
                k.point(k.brush("minecraft:sweep_attack"), k.handPoint(true), Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.strong", 0.7D, 1.2D);
            } else {
                k.sound("minecraft:block.wool.step", 0.4D, 1.2D);
            }
        }
    }

    /** A dark-red thread runs from the fallen prey to the next one, a mote for each carried stack, and fades. */
    static void runDownCarry(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from.add(k.heading().multiply(2.0D)));
        Vec3 span = to.subtract(from);
        double alpha = 0.75D * AgilityArt.fade(k.age(), 6, CARRY_TICKS);
        if (span.lengthSquared() > 1.0E-4D && alpha > 0.0D) {
            Vec3[] path = {Vec3.ZERO, span.multiply(0.5D).add(0.0D, -0.15D, 0.0D), span};
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, from, path, new double[]{0.015D, 0.02D, 0.015D})
                    .tint(BLOOD).alpha(alpha * k.firstPersonFade(to)));
        }
        if (k.at(0)) {
            int motes = Math.max(1, Math.min(5, k.integer("stacks", 1)));
            k.line(k.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), from, to, motes + 1, Vec3.ZERO);
            k.sound("minecraft:entity.fox.sniff", 0.4D, 1.0D);
        }
    }

    /** A thin dark-red streak along the dodged shot's line toward the shooter, and a muffled arrow hit. */
    static void nearMiss(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from.add(k.heading().multiply(4.0D)));
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length > MISS_REACH) {
            span = span.multiply(MISS_REACH / length);
        }
        double alpha = 0.7D * AgilityArt.fade(k.age(), 3, MISS_TICKS);
        if (span.lengthSquared() > 1.0E-4D && alpha > 0.0D) {
            double grown = Math.min(1.0D, (k.age() + 1) / 3.0D);
            Vec3 start = from.add(span.normalize().multiply(0.4D));
            Vec3[] path = {Vec3.ZERO, span.multiply(0.5D * grown), span.multiply(grown)};
            k.mesh(0, WorldMeshes.ribbon(AgilityArt.STREAK, start, path, new double[]{0.001D, 0.03D, 0.001D})
                    .tint(BLOOD).alpha(alpha * k.firstPersonFade(start)));
        }
        if (k.at(0)) {
            k.point(k.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), from, Vec3.ZERO);
            k.sound("minecraft:entity.arrow.hit_player", 0.3D, 0.6D);
            if (k.flag("trailed")) {
                k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), from.add(span), 2, 0.1D, 0.02D);
            }
        }
    }
}
