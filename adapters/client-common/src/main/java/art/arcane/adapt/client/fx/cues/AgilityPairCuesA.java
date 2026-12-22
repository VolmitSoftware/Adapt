package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues, Bloodline Drain through Wall Spring Cut. */
final class AgilityPairCuesA {
    private static final Rgb BLOOD = new Rgb(150, 18, 24);

    private AgilityPairCuesA() {
    }

    static void register(CueSet cues) {
        cues.cue("bloodline_drain", 9, AgilityPairCuesA::bloodlineDrain);
        cues.cue("blur_lost", 1, AgilityPairCuesA::blurLost);
        cues.cue("blur_trail", 6, AgilityPairCuesA::blurTrail);
        cues.cue("bone_roll", 1, AgilityPairCuesA::boneRoll);
        cues.cue("boot_print", 10, AgilityPairCuesA::bootPrint);
        cues.cue("echo_dash", 10, AgilityPairCuesA::echoDash);
        cues.cue("flying_kick", 1, AgilityPairCuesA::flyingKick);
        cues.cue("hamstring", 8, AgilityPairCuesA::hamstring);
        cues.cue("hamstring_limp", LIMP_DRIP_TICKS, AgilityPairCuesA::hamstringLimp);
        cues.cue("ink_kick", 10, AgilityPairCuesA::inkKick);
        cues.cue("kicked_dirt", 6, AgilityPairCuesA::kickedDirt);
        cues.cue("kicked_dirt_burst", 8, AgilityPairCuesA::kickedDirtBurst);
        cues.cue("leap_frog", 8, AgilityPairCuesA::leapFrog);
        cues.cue("light_plating", 1, AgilityPairCuesA::lightPlating);
        cues.cue("low_slash", 7, AgilityPairCuesA::lowSlash);
        cues.cue("phase_dash", 10, AgilityPairCuesA::phaseDash);
    }

    private static Vec3 offset(CueKit k, double fallbackY) {
        return new Vec3(k.number("dx", 0.0D), k.number("dy", fallbackY), k.number("dz", 0.0D));
    }

    private static Vec3 flatUnit(Vec3 vector, Vec3 fallback) {
        Vec3 flat = CueKit.flat(vector);
        return flat.lengthSquared() < 1.0E-6D ? fallback : flat.normalize();
    }

    /** The blood tether pulls from the drained creature's body into the dasher's chest, thinning out short of any camera. */
    static void bloodlineDrain(CueKit k) {
        Vec3 from = k.at(0.0D, 1.0D, 0.0D);
        Vec3 chest = k.anchor().add(offset(k, 0.0D)).add(0.0D, 0.9D, 0.0D);
        double t = Math.min(1.0D, (k.age() + 1) / 6.0D);
        Vec3 end = from.add(chest.subtract(from).multiply(t));
        CueKit.Camera camera = k.camera();
        if (camera != null) {
            end = trimmed(from, end, camera.position(), TETHER_CLEARANCE);
        }
        if (end != null) {
            Looks.tether(k, 0, from, end, 0.05D, MotionArt.strength(k, 0, 9, 0.4D) * k.nearCamera(end), BLOOD.packed());
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.hurt", 0.3D, 1.6D);
        }
        if (k.at(8)) {
            k.sound(Id.minecraft("entity.warden.heartbeat"), chest, 0.35D, 1.3D);
        }
    }

    /** Room the tether keeps round a camera: its own half width past the near-camera radius. */
    static final double TETHER_CLEARANCE = CueKit.NEAR_CAMERA + 0.05D;

    /**
     * The segment from {@code from} to {@code to} cut where it first enters the sphere of {@code radius} round
     * {@code eye}; {@code to} when it never does, null when {@code from} is already inside.
     */
    static Vec3 trimmed(Vec3 from, Vec3 to, Vec3 eye, double radius) {
        Vec3 span = to.subtract(from);
        Vec3 start = from.subtract(eye);
        double a = span.lengthSquared();
        double c = start.lengthSquared() - radius * radius;
        if (c <= 0.0D) {
            return null;
        }
        if (a < 1.0E-12D) {
            return to;
        }
        double b = 2.0D * start.dot(span);
        double disc = b * b - 4.0D * a * c;
        if (disc < 0.0D) {
            return to;
        }
        double enter = (-b - Math.sqrt(disc)) / (2.0D * a);
        return enter >= 0.0D && enter <= 1.0D ? from.add(span.multiply(enter)) : to;
    }

    /** Played on the runner's own client only: a quiet step as the shooter loses them. */
    static void blurLost(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wool.step", 0.25D, 1.4D);
        }
    }

    /** The runner's own view of the blur: a faint smoke tongue laid at the heels every 2 ticks, never in first person. */
    static void blurTrail(CueKit k) {
        if (!k.every(2) || k.firstPersonActor()) {
            return;
        }
        Vec3 back = flatUnit(k.motion(), k.heading()).multiply(-1.0D);
        Vec3 heel = k.at(0.0D, 0.05D, 0.0D).add(back.multiply(0.2D));
        Vec3[] points = {Vec3.ZERO, back.multiply(0.25D).add(0.0D, 0.02D, 0.0D), back.multiply(0.5D).add(0.0D, 0.04D, 0.0D)};
        k.flourish(6, (int age) -> WorldMeshes.ribbon(AgilityArt.SOLID, heel, points, new double[]{0.001D, 0.05D, 0.001D})
                .tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(0.25D * AgilityArt.fade(age, 0, 6)));
    }

    private static void boneRoll(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("bone_shard"), k.at(0.0D, 0.2D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.6D, 0.0D), 45.0D, 10, 0.15D, 0.3D);
            k.sound("minecraft:block.bone_block.break", 0.8D, 1.0D);
            k.sound("minecraft:item.armor.equip_leather", 0.7D, 1.0D);
        }
    }

    private static void bootPrint(CueKit k) {
        MotionArt.impact(k, 0, k.anchor(), 1.1D, 2, 8, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.8D, 1.1D);
        }
    }

        private static void echoDash(CueKit k) {
        Vec3 path = offset(k, 0.0D);
        Vec3 start = k.anchor().add(path);
        double t = Math.min(1.0D, k.age() / 8.0D);
        MotionArt.afterimage(k, 0, start.subtract(path.multiply(t)), Vec3.ZERO, 0, 10, 0xC4B0FF);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.6D);
        }
        if (k.at(9)) {
            k.sound("minecraft:entity.phantom.flap", 0.5D, 0.8D);
        }
    }

            private static void flyingKick(CueKit k) {
        Vec3 kick = flatUnit(offset(k, 0.0D), k.heading());
        Vec3 hit = k.at(0.0D, k.number("height", 1.0D), 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("gust"), hit, kick, 35.0D, 12, 0.2D, 0.45D);
            k.sound("minecraft:entity.player.attack.knockback", 0.9D, 0.8D);
            k.sound("minecraft:entity.breeze.jump", 0.6D, 1.1D);
        }
    }

    /**
     * The slide kicks a pale streak and floor grit along its path at the mob's feet; the mob's shin takes a blood nick
     * whose drops fall and pool.
     */
    static void hamstring(CueKit k) {
        Vec3 slide = flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
        Vec3 feet = k.at(0.0D, 0.05D, 0.0D);
        MotionArt.thrust(k, 0, feet.subtract(slide.multiply(0.45D)), feet.add(slide.multiply(0.45D)), 0.04D, 0, 6, AgilityArt.AIR);
        Vec3 nick = nickPoint(k, slide);
        drawNick(k, 1, nick, slide, 1.0D);
        double floor = k.ground().y();
        int drops = 2 + (int) (Math.abs(k.seed()) % 2L);
        boolean landed = false;
        for (int i = 0; i < drops; i++) {
            Vec3 start = nick.add(CueKit.side(slide).multiply(0.03D * (i - 1)));
            landed |= drop(k, 3 + 2 * i, start, floor, i, 6, 8);
        }
        if (k.at(0)) {
            k.cone(k.block(k.id("floor", AgilityArt.STONE)), feet, slide.add(0.0D, 0.5D, 0.0D), 30.0D, 2, 0.06D, 0.12D);
            k.sound("minecraft:block.wool.step", 0.4D, 1.2D);
            k.sound(Id.minecraft("block.sculk.step"), nick, 0.4D, 1.3D);
        }
        if (landed) {
            k.sound(Id.minecraft("block.pointed_dripstone.drip_lava"), nick.withY(floor), 0.2D, 1.0D);
        }
    }

    /** The cursed mob's limp: the nick stays on the shin and one drop falls and pools every second until the curse ends. */
    static void hamstringLimp(CueKit k) {
        Vec3 slide = flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading());
        Vec3 nick = nickPoint(k, slide);
        drawNick(k, 0, nick, slide, 0.8D);
        int beat = k.age() % LIMP_DRIP_TICKS;
        if (beat == 0 && k.age() > 0) {
            Vec3 start = nick;
            double floor = k.ground().y();
            k.flourish(12, (int age) -> dropMesh(start, floor, age, 6, 10));
        }
        if (beat == dropLands(nick.y() - k.ground().y()) && k.age() > LIMP_DRIP_TICKS) {
            k.sound(Id.minecraft("block.pointed_dripstone.drip_lava"), nick.withY(k.ground().y()), 0.2D, 1.0D);
        }
    }

    static final int LIMP_DRIP_TICKS = 20;
    private static final double DROP_GRAVITY = 0.08D;

    /** The shin point facing the slider: 0.18 of the mob's height up, on its near side. */
    static Vec3 nickPoint(CueKit k, Vec3 slide) {
        double height = k.number("height", 1.9D);
        double half = k.number("width", 0.6D) * 0.5D + 0.01D;
        return k.at(0.0D, height * 0.18D, 0.0D).subtract(slide.multiply(half));
    }

    private static void drawNick(CueKit k, int slot, Vec3 nick, Vec3 slide, double alpha) {
        Vec3 across = CueKit.side(slide);
        k.mesh(slot, AgilityArt.card(AgilityArt.SOLID, nick, across, Vec3.UP, 0.16D, 0.02D)
                .tint(SkillMaterial.TRAGOUL_BLOOD.packed()).alpha(alpha));
        k.mesh(slot + 1, AgilityArt.card(AgilityArt.SOLID, nick.add(across.multiply(0.1D)).subtract(slide.multiply(0.002D)), across,
                Vec3.UP, 0.04D, 0.02D).tint(SkillMaterial.TRAGOUL_IVORY.packed()).alpha(alpha));
    }

    /** Ticks a drop takes to fall {@code height}. */
    static int dropLands(double height) {
        return (int) Math.ceil(Math.sqrt(2.0D * Math.max(0.0D, height) / DROP_GRAVITY));
    }

    /** One blood drop leaving the nick on tick {@code start}; true on the tick it lands. */
    private static boolean drop(CueKit k, int slot, Vec3 nick, double floor, int start, int shrinkFrom, int gone) {
        int age = k.age() - start;
        if (age < 0) {
            return false;
        }
        k.mesh(slot, dropMesh(nick, floor, age, shrinkFrom - start, gone - start));
        return age == dropLands(nick.y() - floor);
    }

    /** A drop falling from {@code nick} {@code age} ticks ago, then a pool on the floor that grows and shrinks away. */
    static WorldMeshes.Mesh dropMesh(Vec3 nick, double floor, int age, int shrinkFrom, int gone) {
        int fall = dropLands(nick.y() - floor);
        if (age < fall) {
            double y = nick.y() - 0.5D * DROP_GRAVITY * age * age;
            return WorldMeshes.sphere(AgilityArt.SOLID, nick.withY(Math.max(floor + 0.025D, y)), 0.025D, 4, 0.0D, 1.0D).segments(6)
                    .tint(SkillMaterial.TRAGOUL_BLOOD.packed());
        }
        double grow = Math.min(1.0D, (age - fall + 1) / 2.0D);
        double r = (0.04D + 0.04D * grow) * AgilityArt.fade(age, shrinkFrom, Math.max(shrinkFrom + 1, gone));
        return WorldMeshes.disc(AgilityArt.SOLID, nick.withY(floor), 0.0D, Math.max(0.001D, r))
                .tint(SkillMaterial.TRAGOUL_BLOOD.packed()).alpha(r <= 0.001D ? 0.0D : 0.9D);
    }

    /** Ink drops trail the kicking feet and a pale wake streak runs back along the kick; the field draws the cloud itself. */
    static void inkKick(CueKit k) {
        Vec3 back = flatUnit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), k.heading()).multiply(-1.0D);
        Vec3 feet = k.at(0.0D, 0.3D, 0.0D);
        MotionArt.thrust(k, 0, feet, feet.add(back.multiply(1.2D)), 0.05D, 0, 6, AgilityArt.AIR);
        if (k.at(0)) {
            double down = Math.toRadians(40.0D);
            k.cone(k.brush("ink").tint(k.color("tint", INK)), feet, back.multiply(Math.cos(down)).add(0.0D, -Math.sin(down), 0.0D),
                    25.0D, 8, 0.15D, 0.4D);
            if (!k.flag("field")) {
                k.sound("minecraft:entity.squid.squirt", 0.8D, 0.8D);
            }
        }
    }

    /** Squid ink, the colour an ink kick's drops take when the server sends none. */
    static final Rgb INK = new Rgb(24, 22, 34);

        private static void kickedDirt(CueKit k) {
        Vec3 line = offset(k, 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.8D, 1.2D);
        }
        if (k.during(1, 5)) {
            double t = k.age() / 6.0D;
            k.point(k.brush("dirt_clod"), k.at(0.0D, 0.2D, 0.0D).add(line.multiply(t)), Vec3.ZERO);
        }
    }

    private static void kickedDirtBurst(CueKit k) {
        CueKit.Brush clod = CueMotifs.ground(k, "block", "dirt_clod");
        MotionArt.impact(k, 0, k.anchor(), 0.9D, 0, 6, 0xB08A64);
        if (k.at(0)) {
            k.scatter(clod, k.anchor(), 6, 0.15D, 0.18D);
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 1.1D);
        }
    }

    private static void leapFrog(CueKit k) {
        // Two scuffs where the hind hooves leave the ground, one beat apart.
        for (int hoof = 0; hoof < 2; hoof++) {
            double t = Shells.ease((k.age() + 1 - hoof) / 6.0);
            Vec3 side = CueKit.side(k.heading()).multiply(hoof == 0 ? 0.37 : -0.37);
            Vec3 heel = k.at(0, 0.08, 0).add(side).subtract(k.heading().multiply(0.54));
            Vec3 kick = k.heading().multiply((-0.7 - hoof * 0.15) * t);
            Vec3[] dirt = {Vec3.ZERO, kick.multiply(0.4), kick.multiply(0.77).add(0, t * 0.19, 0),
                    kick.add(side.multiply(0.3)).add(0, t * 0.28, 0)};
            k.mesh(hoof, WorldMeshes.ribbon(MeshArt.BAND, heel, dirt, new double[]{0.001, 0.1, 0.047, 0.001})
                    .tint(0xB89972).alpha(k.envelope(1, 4)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.horse.jump", 0.8D, 1.1D);
            k.sound("minecraft:entity.horse.breathe", 0.6D, 1.4D);
        }
    }

    private static void lightPlating(CueKit k) {
    }

    private static void lowSlash(CueKit k) {
        MotionArt.sweep(k, 0, k.at(0.0D, 0.2D, 0.0D), k.heading(), 1.0D, 120.0D, 0, 7, MotionArt.WHITE);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.6D);
        }
    }

    private static void phaseDash(CueKit k) {
        Vec3 path = offset(k, 0.0D);
        Vec3 far = k.anchor().add(path);
        Vec3 axis = path.lengthSquared() < 1.0E-6D ? k.heading() : path.normalize();
        int rift = 0xB070E0;
        MotionArt.gust(k, 0, k.at(0.0D, 1.0D, 0.0D), axis, 0.9D, 0.3D, 0, 7, rift);
        MotionArt.gust(k, 1, far.add(0.0D, 1.0D, 0.0D), axis, 0.3D, 1.0D, 3, 7, rift);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.8D, 1.2D);
        }
    }
}
