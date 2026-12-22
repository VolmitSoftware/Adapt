package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Optional;

/** Agility pair cues, Reach Arc through Waterfall Latch. */
final class AgilityPairCuesB {
    private static final Rgb FROST = new Rgb(200, 235, 255);
    private static final Id WOLF = Id.minecraft("wolf");
    private static final Id CAT = Id.minecraft("cat");
    private static final double LINE_HEIGHT = 1.0D;
    private static final double LINE_WIDTH = 0.012D;
    private static final double LINE_NEAR = 1.5D;
    private static final double LINE_MIN_SPAN = 1.0D;
    private static final double LINE_BEAD = 0.06D;
    private static final double LINE_BEAD_SPEED = 0.12D;
    private static final int LINE_POINTS = 6;
    private static final int PIPS_MOST = 6;
    private static final double PIP_GAP = 0.18D;
    private static final double PIP_SIZE = 0.07D;
    private static final double PIP_HEIGHT = 2.0D;
    private static final double CHARGE_HEIGHT = 1.9D;
    private static final double EYE_SHARE = 0.85D;
    private static final double STRAP_FLICK = 50.0D;
    private static final double STRAP_LENGTH = 0.22D;
    private static final Id HORSE_SADDLE = Id.minecraft("entity.horse.saddle");

    private AgilityPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("next_quarry", 8, AgilityPairCuesB::nextQuarry);
        cues.cue("reach_arc", 8, AgilityPairCuesB::reachArc);
        cues.cue("run_it_down", 6, AgilityPairCuesB::runItDown);
        cues.cue("running_pack", 8, AgilityPairCuesB::runningPack);
        cues.cue("saddle_drop", 10, AgilityPairCuesB::saddleDrop);
        cues.cue("shadow_dash", 10, AgilityPairCuesB::shadowDash);
        cues.cue("sideways_smash", 1, AgilityPairCuesB::sidewaysSmash);
        cues.cue("sliding_tackle", 9, AgilityPairCuesB::slidingTackle);
        cues.cue("splitting_dash", 2, AgilityPairCuesB::splittingDash);
        cues.cue("springback_riposte", 7, AgilityPairCuesB::springbackRiposte);
        cues.cue("springback_rise", 8, AgilityPairCuesB::springbackRise);
        cues.cue("tuck_and_vanish", 1, AgilityPairCuesB::tuckAndVanish);
        cues.cue("wall_kick_off", 8, AgilityPairCuesB::wallKickOff);
        cues.cue("wall_spring_cut", 7, AgilityPairCuesB::wallSpringCut);
    }

    private static void reachArc(CueKit k) {
        double radius = k.number("radius", 3.0D);
        Vec3 facing = Vec3.fromRotation((float) k.number("yaw", 0.0D), 0.0F);
        MotionArt.sweep(k, 0, k.at(0.0D, -0.4D, 0.0D), facing, radius, 130.0D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.3D, 1.9D);
        }
    }

    /** Owner only: a thin blood line from the runner's chest to the quarry, a bone bead running along it. */
    static void runItDown(CueKit k) {
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 from = k.at(0.0D, LINE_HEIGHT, 0.0D);
        Vec3 span = target.add(0.0D, LINE_HEIGHT, 0.0D).subtract(from);
        double length = span.length();
        if (length < LINE_MIN_SPAN) {
            return;
        }
        double fade = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * k.firstPersonFade(from.add(span.multiply(LINE_NEAR / length)));
        Vec3[] points = new Vec3[LINE_POINTS];
        double[] widths = new double[LINE_POINTS];
        for (int i = 0; i < LINE_POINTS; i++) {
            points[i] = span.multiply(i / (LINE_POINTS - 1.0D));
            widths[i] = i == 0 || i == LINE_POINTS - 1 ? 0.001D : LINE_WIDTH;
        }
        k.mesh(0, WorldMeshes.ribbon(AgilityArt.SOLID, from, points, widths).tint(SkillMaterial.HUNTER_BLOOD.packed())
                .alpha(0.7D * fade));
        double along = (k.age() * LINE_BEAD_SPEED) % 1.0D;
        k.mesh(1, WorldMeshes.sprite(AgilityArt.SOLID, from.add(span.multiply(along)), LINE_BEAD, LINE_BEAD)
                .tint(SkillMaterial.HUNTER_BONE.packed()).alpha(0.9D * fade));
    }

    /** On a pet newly falling in: dust from its hind feet, and a warm glint at the collar of a wolf or cat. */
    static void runningPack(CueKit k) {
        Id floor = k.id("floor", AgilityArt.STONE);
        Id pet = k.id("pet", Id.minecraft("wolf"));
        double width = k.number("width", 0.6D);
        double height = k.number("height", 0.85D);
        Vec3 heading = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 back = heading.multiply(-1.0D);
        Vec3 side = CueKit.side(heading);
        if (k.at(0)) {
            Vec3 hind = k.at(0.0D, 0.05D, 0.0D).add(back.multiply(0.3D * width));
            for (int i = 0; i < 2; i++) {
                Vec3 foot = hind.add(side.multiply(i == 0 ? 0.12D : -0.12D));
                AgilityArt.kick(k, floor, foot, back, 0.35D, 0.06D, 0.12D, 7);
            }
            k.cone(k.block(floor), hind, back.add(0.0D, 0.5D, 0.0D), 30.0D, 3, 0.05D, 0.12D);
            if (k.flag("voice")) {
                if (pet.equals(WOLF)) {
                    k.sound("minecraft:entity.wolf.pant", 0.3D, 1.1D);
                } else if (pet.equals(CAT)) {
                    k.sound("minecraft:entity.cat.purreow", 0.25D, 1.0D);
                }
            }
        }
        if (pet.equals(WOLF) || pet.equals(CAT)) {
            double size = 0.1D * Math.min(1.0D, (k.age() + 1) / 2.0D);
            Vec3 collar = k.at(0.0D, height * EYE_SHARE - 0.15D, 0.0D).add(heading.multiply(0.3D * width));
            k.mesh(0, WorldMeshes.sprite(AgilityArt.STAR, collar, size, size).tint(SkillMaterial.TAMING_GOLD.packed())
                    .alpha(AgilityArt.fade(k.age(), 2, 6)));
        }
    }

    /** On the mount: leather straps flick at the saddle as the rider lands, and the hooves kick floor dust as it goes. */
    static void saddleDrop(CueKit k) {
        Id floor = k.id("floor", AgilityArt.STONE);
        Id mount = k.id("mount", Id.minecraft("horse"));
        double width = k.number("width", 1.4D);
        double height = k.number("height", 1.6D);
        Vec3 heading = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 back = heading.multiply(-1.0D);
        Vec3 side = CueKit.side(heading);
        double flick = Math.toRadians(STRAP_FLICK) * (k.age() <= 3 ? k.age() / 3.0D : Math.max(0.0D, 1.0D - (k.age() - 3) / 3.0D));
        for (int i = 0; i < 2; i++) {
            Vec3 out = side.multiply(i == 0 ? 1.0D : -1.0D);
            Vec3 hinge = k.at(0.0D, height, 0.0D).add(out.multiply(width * 0.5D));
            Vec3 hang = new Vec3(0.0D, -Math.cos(flick), 0.0D).add(out.multiply(Math.sin(flick)));
            k.mesh(i, AgilityArt.card(AgilityArt.SOLID, hinge.add(hang.multiply(STRAP_LENGTH * 0.5D)), hang, heading, STRAP_LENGTH,
                    0.025D).tint(AgilityArt.LEATHER).alpha(AgilityArt.fade(k.age(), 6, k.lifetime())));
        }
        if (k.at(2) || k.at(4)) {
            for (int i = 0; i < 4; i++) {
                Vec3 corner = k.at(0.0D, 0.05D, 0.0D).add(side.multiply((i % 2 == 0 ? 1 : -1) * width * 0.35D))
                        .add(heading.multiply((i < 2 ? 1 : -1) * width * 0.35D));
                AgilityArt.kick(k, floor, corner, back, 0.4D, 0.07D, 0.1D, 5);
                k.cone(k.block(floor), corner, back.add(0.0D, 0.5D, 0.0D), 30.0D, 3, 0.05D, 0.12D);
            }
        }
        Optional<Id> saddle = SpeciesSounds.of(mount, SpeciesSounds.Voice.SADDLE);
        if (k.at(0)) {
            if (saddle.isPresent()) {
                k.sound(saddle.get(), k.anchor(), 0.7D, 1.0D);
            } else {
                k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.0D);
            }
        }
        if (k.at(4)) {
            if (saddle.isPresent() && saddle.get().equals(HORSE_SADDLE)) {
                k.sound("minecraft:entity.horse.gallop", 0.5D, 1.0D);
            } else {
                SpeciesSounds.of(mount, SpeciesSounds.Voice.STEP).ifPresent((Id step) -> k.sound(step, k.anchor(), 0.6D, 1.0D));
            }
        }
    }

        private static void shadowDash(CueKit k) {
        if (k.at(0)) {
            StealthCues.smoke(k, k.at(0, 0.13D, 0), 2);
            k.sound("minecraft:entity.phantom.flap", 0.18D, 0.7D);
        }
    }

    private static void sidewaysSmash(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        if (k.at(0)) {
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.3D, 0.0D), side, 25.0D, 10, 0.25D, 0.45D);
            k.cone(k.brush("dustwave"), k.at(0.0D, 0.3D, 0.0D), side.multiply(-1.0D), 25.0D, 10, 0.25D, 0.45D);
            k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.7D);
            k.sound("minecraft:block.anvil.land", 0.28D, 0.72D);
        }
    }

    /** The slide's gust in the lead's air, a flash in the partner's bone and one blood pip per Apex stack given. */
    static void slidingTackle(CueKit k) {
        MotionArt.gust(k, 0, k.anchor(), 0.3D, 1.5D, 0, 9, SkillMaterial.AGILITY_AIR.packed());
        MotionArt.impact(k, 1, k.at(0.0D, 0.6D, 0.0D), 1.0D, 0, 6, SkillMaterial.HUNTER_BONE.packed());
        int stacks = Math.min(PIPS_MOST, k.integer("stacks", 0));
        double rise = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        for (int i = 0; i < stacks; i++) {
            double across = (i - (stacks - 1) * 0.5D) * PIP_GAP;
            k.mesh(2 + i, WorldMeshes.sprite(AgilityArt.SOLID, k.at(across, PIP_HEIGHT + 0.1D * rise, 0.0D), PIP_SIZE, PIP_SIZE)
                    .tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha(0.9D * AgilityArt.fade(k.age(), 3, k.lifetime())));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.tripwire.attach", 0.8D, k.flag("player") ? 1.3D : 0.9D);
        }
    }

    /**
     * Owner only: charge pips relight over the runner's shoulder one after another, and a blood tracer runs from the
     * chest to the next quarry.
     */
    static void nextQuarry(CueKit k) {
        int charges = Math.min(PIPS_MOST, k.integer("charges", 0));
        for (int i = 0; i < charges; i++) {
            double lit = Math.min(1.0D, Math.max(0.0D, (k.age() - i + 1.0D) / 2.0D));
            if (lit > 0.0D) {
                k.mesh(i, WorldMeshes.sprite(AgilityArt.SOLID, k.at((i - (charges - 1) * 0.5D) * PIP_GAP, CHARGE_HEIGHT, 0.0D),
                        PIP_SIZE, PIP_SIZE).tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.9D * lit * k.firstPersonFade(k.at(0.0D, CHARGE_HEIGHT, 0.0D))));
            }
        }
        Vec3 to = k.vector("to", null);
        if (to != null) {
            Vec3 from = k.at(0.0D, LINE_HEIGHT, 0.0D);
            Vec3 span = to.subtract(from);
            double reach = Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
            Vec3[] points = new Vec3[LINE_POINTS];
            double[] widths = new double[LINE_POINTS];
            for (int i = 0; i < LINE_POINTS; i++) {
                points[i] = span.multiply(reach * i / (LINE_POINTS - 1.0D));
                widths[i] = i == 0 || i == LINE_POINTS - 1 ? 0.001D : LINE_WIDTH;
            }
            k.mesh(PIPS_MOST, WorldMeshes.ribbon(AgilityArt.SOLID, from, points, widths).tint(SkillMaterial.HUNTER_BLOOD.packed())
                    .alpha(0.8D * AgilityArt.fade(k.age(), 3, k.lifetime()) * k.firstPersonFade(from.add(span.normalize().multiply(LINE_NEAR)))));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.goat_horn.sound.1", 0.5D, 1.4D);
        }
    }

    private static void splittingDash(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(1)) {
            k.cone(k.brush("woodchip"), k.at(0.0D, 1.0D, 0.0D), heading, 40.0D, 8, 0.12D, 0.25D);
            k.sound("minecraft:item.axe.strip", 0.6D, 1.2D);
        }
    }

    private static void springbackRiposte(CueKit k) {
        Vec3 heading = k.heading();
        MotionArt.thrust(k, 0, k.at(0.0D, 0.2D, 0.0D), k.at(0.0D, 1.6D, 0.0D).add(heading.multiply(0.4D)), 0.12D, 0, 7,
                0xFFF4D8);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.4D);
        }
    }

    private static void springbackRise(CueKit k) {
        MotionArt.gust(k, 0, k.anchor().subtract(k.motion().multiply(k.age())), 0.3D, 1.3D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.breeze.jump", 0.5D, 1.5D);
        }
    }

    private static void tuckAndVanish(CueKit k) {
        if (k.at(0)) {
            StealthCues.smoke(k, k.at(0.12D, 0.16D, 0D), 1);
            k.sound("minecraft:block.wool.break", 0.2D, 0.8D);
        }
    }

    private static void wallKickOff(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 wall = k.at(0.0D, 0.9D, 0.0D).subtract(heading.multiply(0.4D)).subtract(k.motion().multiply(k.age()));
        MotionArt.gust(k, 0, wall, heading, 0.2D, 0.9D, 0, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.1D);
        }
    }

    private static void wallSpringCut(CueKit k) {
        MotionArt.sweep(k, 0, k.at(0.0D, 1.0D, 0.0D), k.heading(), 1.6D, 140.0D, 0, 7, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.8D, 1.3D);
        }
    }
}
