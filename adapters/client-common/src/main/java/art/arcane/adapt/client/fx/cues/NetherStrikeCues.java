package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Nether on the body and in a fight: feeding on fire, the fungus meal, punched fireballs, the lance and the siphon. */
final class NetherStrikeCues {
    private static final Id LINE = Shells.texture("line");
    static final int LEECH_TICKS = 12;
    static final double CHEST = 1.1D;
    static final double MOUTH = 1.45D;
    static final double SHOULDER = 1.4D;
    static final int THREAD_TICKS = 12;
    static final double THREAD_SHARE_SELF = 0.4D;

    private NetherStrikeCues() {
    }

    static void register(CueSet cues) {
        cues.cue("leech", LEECH_TICKS, NetherStrikeCues::leech);
        cues.cue("fungus_bite", 8, NetherStrikeCues::fungusBite);
        cues.cue("fire_ward", 10, NetherStrikeCues::fireWard);
        cues.cue("strider_charge", 8, NetherStrikeCues::striderCharge);
        cues.cue("fire_thread", THREAD_TICKS, NetherStrikeCues::fireThread);
        cues.cue("hellfire_volley", 20, NetherStrikeCues::hellfireVolley);
        cues.cue("hellfire_burst", 12, NetherStrikeCues::hellfireBurst);
    }

    /**
     * Blaze Leech: embers peel off the burning target into the chest, or a ring of ember heat lifts from the feet when the
     * player took the fire, and a warm glow at the chest marks the meal landing.
     */
    static void leech(CueKit k) {
        boolean defensive = k.flag("defensive");
        boolean self = k.firstPersonActor();
        Vec3 chest = k.at(0.0D, CHEST, 0.0D);
        Vec3 source = defensive ? null : k.entity("source");
        CueKit.Brush ember = k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER);
        if (source != null && k.age() <= 3) {
            Vec3 to = self ? k.handPoint(true) : chest;
            Vec3 from = source.add(k.gauss(0.25D), 0.6D + k.random().nextDouble() * 0.8D, k.gauss(0.25D));
            if (!self || k.count(1, k.nearCamera(to)) > 0) {
                k.point(ember, from, to.subtract(from).multiply(1.0D / 6.0D));
            }
        }
        if (defensive && k.age() <= 8) {
            double t = k.age() / 8.0D;
            double height = 0.05D + (CHEST - 0.05D) * t;
            Vec3 center = k.at(0.0D, height, 0.0D);
            double alpha = Math.min((k.age() + 1.0D) / 2.0D, (9.0D - k.age()) / 3.0D);
            if (self) {
                alpha *= height > 0.9D ? 0.0D : k.nearCamera(center);
            }
            if (alpha > 0.0D) {
                k.mesh(0, WorldMeshes.band(ElementLooks.EMBER_TEXTURE, center, 0.6D + (0.22D - 0.6D) * t, -0.06D, 0.06D)
                        .segments(24).tint(SkillMaterial.NETHER_EMBER.packed()).alpha(Math.min(1.0D, alpha)));
            }
            if (k.at(0)) {
                for (int i = 0; i < k.count(3); i++) {
                    k.point(ember, k.at(k.gauss(0.2D), 0.05D, k.gauss(0.2D)), new Vec3(0.0D, 0.06D, 0.0D));
                }
            }
        }
        if (!self && k.during(6, 12)) {
            k.mesh(1, WorldMeshes.sphere(MeshArt.BAND, chest, 0.3D).tint(SkillMaterial.NETHER_EMBER.packed())
                    .alpha(0.25D * (1.0D - (k.age() - 6) / 6.0D)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.ambient", 0.4D, defensive ? 1.2D : 1.5D);
        }
    }

    /** Crumbs of the eaten fungus fall from the mouth, or from the hand for the eater in first person. */
    static void fungusBite(CueKit k) {
        CueKit.Brush crumb = k.item(k.id("item", Id.minecraft("crimson_fungus")));
        Vec3 ahead = CueKit.flat(k.look());
        if (k.firstPersonActor()) {
            if (k.age() < 3) {
                k.point(crumb, k.handPoint(true), new Vec3(k.gauss(0.02D), -0.02D, k.gauss(0.02D)));
            }
        } else if (k.age() < 5) {
            Vec3 mouth = k.at(0.0D, MOUTH, 0.0D).add(ahead.multiply(0.25D));
            k.point(crumb, mouth, new Vec3(k.gauss(0.02D), -0.02D, k.gauss(0.02D)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.6D, 1.1D);
        }
    }

    /** A few embers flicker up off the shoulders as the fire resistance takes hold. */
    static void fireWard(CueKit k) {
        CueKit.Brush ember = k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER);
        if (k.firstPersonActor()) {
            if (k.at(0)) {
                k.point(ember, k.handPoint(true), new Vec3(0.0D, 0.025D, 0.0D));
            }
        } else if (k.age() <= 4 && k.age() % 2 == 0) {
            Vec3 side = CueKit.side(CueKit.flat(k.look()));
            double flank = k.age() == 2 ? -0.3D : 0.3D;
            k.point(ember, k.at(0.0D, SHOULDER, 0.0D).add(side.multiply(flank)), new Vec3(0.0D, 0.025D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.ambient", 0.3D, 1.2D);
        }
    }

    /** Strider Charge: embers burst out of the struck mob along the charge, an air ring at its chest and a scorch under it. */
    static void striderCharge(CueKit k) {
        Vec3 heading = k.heading();
        double speed = Math.max(0.0D, k.number("speed", 0.0D));
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("adapt:ember", "minecraft:flame"), chest, heading, 25.0D, 6, 0.1D, 0.25D);
            k.sound("minecraft:item.firecharge.use", 0.7D, 0.9D);
            if (speed > 0.0D) {
                k.sound("minecraft:block.piston.extend", 0.3D * Math.min(1.0D, speed), 1.2D);
            }
        }
        double run = Shells.ease((k.age() + 1.0D) / 5.0D);
        if (k.age() <= 5) {
            double strength = k.age() < 3 ? 1.0D : (6.0D - k.age()) / 3.0D;
            double radius = 0.4D + (ringReach(speed) - 0.4D) * run;
            ElementLooks.ring(k, 1, chest, heading, radius, 0.08D, strength, SkillMaterial.KINETICS_AIR.packed());
            ElementLooks.ring(k, 2, chest, heading, Math.max(0.1D, radius - 0.05D), 0.03D, strength, SkillMaterial.KINETICS_IMPACT.packed());
        }
        ElementLooks.scorch(k, 0, k.ground(), 0.3D + 0.6D * run, 0.35D, Looks.strength(k, 1.0D, 4.0D));
    }

    /** How wide the charge ring opens at {@code speed}, the share of full strider speed. */
    static double ringReach(double speed) {
        return Math.max(0.6D, 0.4D + 0.5D * speed);
    }

    /**
     * Burning Siphon: flames lick the wound and a soot-dark blood thread pulls from it to the healed player's chest with a
     * drop sliding along it. The healed player in first person sees only the wound end, gone within 4 ticks, and two
     * drops at the hand.
     */
    static void fireThread(CueKit k) {
        double rise = ElementLooks.stand(k, 2.0D, 5.0D);
        ElementLooks.flames(k, 0, k.anchor(), 0.32D, 0.35D * rise, rise, false);
        if (k.at(0)) {
            k.sound("minecraft:entity.blaze.ambient", 0.3D, 1.8D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.4D, 1.0D);
        }
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 wound = k.anchor();
        Vec3 chest = target.add(0.0D, CHEST, 0.0D);
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        if (k.firstPersonSelf("target")) {
            double alpha = 1.0D - k.age() / 4.0D;
            if (alpha > 0.0D) {
                thread(k, wound, chest, THREAD_SHARE_SELF * Math.min(1.0D, (k.age() + 1.0D) / 2.0D), alpha, blood);
            }
            if (k.at(6)) {
                Vec3 toward = CueKit.flat(wound.subtract(target));
                Vec3 ahead = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                Vec3 hand = target.add(0.0D, 1.0D, 0.0D).add(CueKit.side(ahead).multiply(0.35D)).add(ahead.multiply(0.5D));
                for (int i = 0; i < 2; i++) {
                    k.point(k.dust(SkillMaterial.TRAGOUL_BLOOD, 0.6F), hand.add(k.gauss(0.05D), 0.0D, k.gauss(0.05D)), new Vec3(0.0D, -0.03D, 0.0D));
                }
            }
            return;
        }
        double alpha = k.age() < 8 ? 1.0D : Math.max(0.0D, (THREAD_TICKS - k.age()) / 4.0D);
        thread(k, wound, chest, Math.min(1.0D, (k.age() + 1.0D) / 6.0D), alpha, blood);
        if (k.during(2, 9)) {
            double t = (k.age() - 2) / 6.0D;
            k.mesh(4, WorldMeshes.sphere(MeshArt.BAND, threadPoint(wound, chest, t), 0.06D).tint(blood));
        }
    }

    /** The thread from the wound {@code share} of the way to the chest: a soot edge with the blood strand over it. */
    private static void thread(CueKit k, Vec3 wound, Vec3 chest, double share, double alpha, int blood) {
        int points = 6;
        Vec3[] path = new Vec3[points];
        double[] widths = new double[points];
        double[] soot = new double[points];
        for (int i = 0; i < points; i++) {
            double t = share * i / (points - 1);
            path[i] = threadPoint(wound, chest, t).subtract(k.anchor());
            widths[i] = 0.05D + (0.03D - 0.05D) * t;
            soot[i] = widths[i] * 1.6D;
        }
        int edge = NetherFootCues.mix(SkillMaterial.TRAGOUL_BLOOD, new Rgb(0, 0, 0), 0.6D).packed();
        k.mesh(2, WorldMeshes.ribbon(LINE, k.anchor(), path, soot).tint(edge).alpha(0.7D * alpha));
        k.mesh(3, WorldMeshes.ribbon(LINE, k.anchor(), path, widths).tint(blood).alpha(alpha));
    }

    /** A point {@code t} of the way along the thread from the wound to the chest, sagging 0.15 in the middle. */
    static Vec3 threadPoint(Vec3 wound, Vec3 chest, double t) {
        return wound.add(chest.subtract(wound).multiply(t)).add(0.0D, -0.15D * 4.0D * t * (1.0D - t), 0.0D);
    }

    /** Hellfire Volley, on the punched fireball: a linen impact ring as it leaves, then an ember tail scaled to its speed. */
    static void hellfireVolley(CueKit k) {
        Vec3 motion = k.motion();
        Vec3 along = motion.lengthSquared() > 1.0E-6D ? motion.normalize() : k.look();
        double speed = Math.max(1.0D, k.number("speed", 1.0D));
        if (k.age() <= 3) {
            double strength = k.age() < 2 ? 1.0D : (4.0D - k.age()) / 2.0D;
            ElementLooks.ring(k, 0, k.anchor(), along, 0.4D + 0.4D * (k.age() + 1.0D) / 4.0D, 0.12D, strength,
                    SkillMaterial.UNARMED_LINEN.packed());
        }
        double length = tailLength(speed);
        int points = 5;
        Vec3[] tail = new Vec3[points];
        double[] widths = new double[points];
        double[] fades = new double[points];
        for (int i = 0; i < points; i++) {
            double t = (double) i / (points - 1);
            tail[i] = along.multiply(-length * t);
            widths[i] = 0.35D * (1.0D - t);
            fades[i] = 0.7D * (1.0D - t);
        }
        k.mesh(1, WorldMeshes.ribbon(ElementLooks.EMBER_TEXTURE, k.anchor(), tail, widths).fades(fades)
                .tint(SkillMaterial.NETHER_EMBER.packed()));
        if (k.every(2)) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), k.anchor().add(along.multiply(-0.4D)), Vec3.ZERO);
        }
    }

    static double tailLength(double speed) {
        return 0.8D + 0.6D * speed;
    }

    /** A volley's blast: an orange shock ring and scorch on the ground under it, or a brief ember shell in the air. */
    static void hellfireBurst(CueKit k) {
        double radius = Math.max(0.6D, k.number("radius", 3.0D));
        if (k.flag("grounded")) {
            Vec3 ground = k.ground();
            if (k.age() < 5) {
                double outer = 0.5D + (radius - 0.5D) * Shells.ease((k.age() + 1.0D) / 5.0D);
                k.mesh(0, WorldMeshes.disc(ElementLooks.EMBER_TEXTURE, ground, Math.max(0.05D, outer - 0.3D), outer).segments(48)
                        .tint(SkillMaterial.NETHER_EMBER.packed()).alpha(1.0D - k.age() / 5.0D));
            }
            ElementLooks.scorch(k, 1, ground, 0.8D, 0.35D, 1.0D - k.age() / 12.0D);
            return;
        }
        if (k.age() < 8) {
            double shell = 0.5D + (radius - 0.5D) * Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
            k.mesh(0, WorldMeshes.sphere(ElementLooks.EMBER_TEXTURE, k.anchor(), shell).tint(SkillMaterial.NETHER_EMBER.packed())
                    .alpha(0.35D * (1.0D - k.age() / 8.0D)));
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), 4, 0.3D, 0.2D);
        }
    }
}
