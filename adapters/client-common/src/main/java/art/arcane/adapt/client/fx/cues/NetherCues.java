package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.AimArc;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.util.UUID;

/** Nether's coded cues. */
public final class NetherCues {
    private static final Rgb SOUL = new Rgb(70, 210, 220);
    private static final Rgb FIRE = new Rgb(255, 120, 30);
    private static final Rgb GOLD = new Rgb(250, 200, 60);
    private static final Rgb ASH = new Rgb(90, 85, 80);
    private static final Rgb STEAM = new Rgb(225, 225, 230);
    private static final Rgb WITHER = new Rgb(40, 30, 40);
    /** Ticks a thrown skull flies before its trail starts, so the trail never begins at the thrower's eyes. */
    private static final int SKULL_TRAIL_DELAY = 3;
    /** How far ahead of the struck fireball the split fans out, clear of the striker's view. */
    private static final double SPLIT_AHEAD = 1.5D;
    /** Ticks the launch cue runs: the burst on the first, the wake behind the flier after it. */
    static final int LAUNCH_TICKS = 10;
    /** Ticks after the burst that soul streaks are laid beside the path ahead. */
    private static final int LAUNCH_STREAK_TICKS = 5;
    /** How far to either side of the flight the streaks stand, clear of the flier's eyes. */
    static final double LAUNCH_STREAK_CLEAR = 1.8D;
    /** Ticks Withering Hour takes to open, and the last ticks over which its rim thins out. */
    static final int HOUR_IN = 6;
    static final int HOUR_OUT = 6;
    /** Ticks before the field's end by which the look has stopped drawing, so its last motes go with the field. */
    static final int HOUR_TAIL = 4;
    /** Height of the clock face over the field's foot, clear of the block a skull struck. */
    private static final double HOUR_FACE = 0.6D;
    static final int HOUR_MARKS = 12;
    private static final Id HOUR_RIBS = Shells.texture("hour_ribs");
    private static final Id HOUR_DIAL = Shells.texture("hour_dial");
    private static final Id HOUR_HAND = Shells.texture("hour_hand");
    private static final int HOUR_RINGS = 8;
    private static final double[] HOUR_FADES = {0.0D, 0.8D, 1.0D, 1.0D, 1.0D, 1.0D, 1.0D, 1.0D, 1.0D};
    private static final double TAU = Math.PI * 2.0D;

    private NetherCues() {
    }

    public static void register(CueSet cues) {
        skulls(cues);
        lava(cues);
        souls(cues);
        barter(cues);
        body(cues);
        drops(cues);
        procs(cues);
    }

    /** Wither skulls: the flight, the hit, the flask and the siphon. */
    private static void skulls(CueSet cues) {
        cues.cue("skull", 100, (CueKit k) -> {
            if (k.age() >= SKULL_TRAIL_DELAY && k.every(2)) {
                k.point(k.dust(SOUL, 0.6F), k.anchor(), Vec3.ZERO);
                k.point(k.brush("minecraft:soul_fire_flame"), k.anchor(), k.motion().multiply(-0.05D));
            }
            if (k.at(0)) {
                k.sound(k.id("sound", Id.minecraft("entity.wither.shoot")), k.anchor(), 0.6D, 1.2D);
            }
        });
        cues.cue("skull_impact", 10, (CueKit k) -> {
            double radius = k.number("radius", 2.0D);
            Vec3 into = k.vector("velocity", Vec3.UP);
            if (k.at(0)) {
                k.cone(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor(), into.multiply(-1.0D), 60.0D, 5, 0.1D, 0.3D);
                k.sound("minecraft:entity.wither.break_block", 0.5D, 1.4D);
                if (k.flag("block")) {
                    k.scatter(k.block(Id.minecraft("soul_sand")), k.anchor(), 4, 0.2D, 0.1D);
                }
            }
            double run = Shells.ease((k.age() + 1.0D) / 7.0D);
            double fade = Looks.strength(k, 1.0D, 5.0D);
            Looks.wave(k, 0, k.anchor(), 0.3D, radius, 0x5A7880);
            ElementLooks.flames(k, 2, k.anchor(), 0.3D + radius * 0.6D * run, 0.55D * fade, fade, true);
        });
        cues.cue("skull_launch", LAUNCH_TICKS, NetherCues::skullLaunch);
        cues.cue("skull_flask", 60, (CueKit k) -> {
            double strength = FieldLookCues.rise(k);
            double radius = FieldLookCues.radius(k);
            GearMeshes.fence(k, 0, GearMeshes.VEIL, 0x8A4CC0, k.at(0.0D, 0.02D, 0.0D), radius, 1.3D * strength, 4.0D, k.age() * 0.004D, 0.9D * strength);
            GearMeshes.swirl(k, 1, GearMeshes.SWIRL, 0xD6A8FF, k.at(0.0D, 0.1D, 0.0D), Vec3.UP, radius * 0.55D, 1.8D, k.age() * 0.06D, strength);
            GearMeshes.swirl(k, 2, GearMeshes.SWIRL, 0xB078E8, k.at(0.0D, 0.3D, 0.0D), Vec3.UP, radius * 0.35D, 1.4D, -k.age() * 0.09D, strength);
            GearMeshes.face(k, 3, GearMeshes.RUNES, 0xB078E8, k.at(0.0D, 0.04D, 0.0D), Vec3.UP, Math.max(0.1D, radius - 0.45D), radius, k.age() * 0.01D,
                    0.9D * strength);
        });
        cues.cue("skull_siphon", 14, (CueKit k) -> {
            Vec3 to = k.entity("to");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.1D, 0.0D);
            double t = k.progress();
            Vec3 head = k.anchor().add(chest.subtract(k.anchor()).multiply(t));
            if (k.every(2)) {
                k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), head, Vec3.ZERO);
            }
            Looks.tether(k, 0, k.anchor(), head, 0.05D, Looks.strength(k, 1.0D, 4.0D), SOUL.packed());
            if (k.at(k.lifetime() - 1)) {
                k.scatter(k.dust(new Rgb(230, 60, 80), 0.8F), chest, 3 + (int) Math.min(6.0D, k.number("heal", 1.0D)), 0.25D, 0.02D);
                k.sound("minecraft:particle.soul_escape", 0.6D, 1.3D);
            }
        });
        CueRuntime.register(Id.adapt(cues.skill() + "/withering_hour"), (CueInstance cue) -> {
            CueKit kit = CueKit.of(cue, 1);
            if (kit != null) {
                witheringHour(kit);
            }
            return cue.attached() || cue.age() + 1 < cue.args().integer("ticks", 1);
        });
        cues.cue("skull_sight", 1, (CueKit k) -> {
            LocalPlayer self = Minecraft.getInstance().player;
            UUID owner = k.args().entity("owner", null);
            if (self != null && self.getUUID().equals(owner)) {
                AimArc.show(k.number("speed", 1.1D), 1.0D, k.number("gravity", 0.01D), false, true);
            }
        });
    }

    /**
     * Skull Launch: the skull bursts under the flier and the blast goes the other way. Bone shards and soul fire spray
     * back and down from the feet and a ring of wither smoke opens square to the launch. A wake of soul fire and smoke
     * thins out behind the flight, and soul streaks stand in the air to either side of where the flier looks, clear
     * of the eyes, so the flier sees them rush past.
     */
    static void skullLaunch(CueKit k) {
        CueKit.Brush soul = k.brush("adapt:soul_wisp", "minecraft:soul");
        if (k.at(0)) {
            Vec3 heading = CueKit.flat(k.look()).normalize();
            Vec3 back = heading.multiply(-1.0D).add(0.0D, -0.7D, 0.0D);
            Vec3 feet = k.at(0.0D, 0.2D, 0.0D);
            k.cone(soul, feet, back, 26.0D, 30, 0.12D, 0.4D);
            k.cone(k.brush("adapt:bone_shard", "minecraft:white_ash"), feet, back, 42.0D, 14, 0.18D, 0.45D);
            k.scatter(k.brush("adapt:shade", "minecraft:smoke"), k.at(0.0D, 0.7D, 0.0D), 5, 0.3D, 0.05D);
            k.sound("minecraft:entity.wither.shoot", 0.7D, 0.8D);
            return;
        }
        Vec3 heading = k.heading();
        Vec3 step = k.motion();
        Vec3 wake = k.at(0.0D, 0.6D, 0.0D);
        double fade = 1.0D - k.progress();
        int wisps = k.count(10, fade);
        for (int wisp = 0; wisp < wisps; wisp++) {
            Vec3 at = wake.subtract(step.multiply((double) wisp / wisps)).add(k.gauss(0.15D), k.gauss(0.15D), k.gauss(0.15D));
            k.point(soul, at, heading.multiply(-0.05D));
        }
        if (k.every(2)) {
            k.point(k.brush("adapt:shade", "minecraft:smoke"), wake, heading.multiply(-0.05D));
        }
        if (k.age() <= LAUNCH_STREAK_TICKS + 3) {
            Vec3 side = CueKit.side(heading);
            Vec3 ahead = k.at(0.0D, 1.5D, 0.0D).add(step.multiply(2.0D)).add(k.look().multiply(3.0D));
            double streak = Math.min(Shells.ease(k.age() / 2.0D), Shells.ease((LAUNCH_STREAK_TICKS + 4.0D - k.age()) / 3.0D));
            for (int flank = -1; flank <= 1; flank += 2) {
                double lift = ((k.seed() >> (flank + 8)) & 7L) / 7.0D - 0.5D;
                Vec3 from = ahead.add(side.multiply(flank * LAUNCH_STREAK_CLEAR)).add(0.0D, lift, 0.0D);
                Looks.tether(k, flank + 1, from, from.add(step.multiply(1.5D)), 0.03D, streak * 0.8D, SOUL.packed());
            }
        }

    }

    /**
     * Withering Hour: a cage of twelve wither-bone ribs with a soul membrane between them, over a clock face on the
     * ground. Once the cage is open a hand goes round once in the field's {@code ticks} and each hour it has passed
     * withers, rib and mark, so the cage empties sunwise; the last hour stands until the look stops. It opens over
     * {@link #HOUR_IN} ticks, fades over the last {@link #HOUR_OUT} and drawing stops {@link #HOUR_TAIL} ticks before
     * the field ends. Run as a field's look it lasts as long as the field; played by itself it lasts {@code ticks}.
     */
    static void witheringHour(CueKit k) {
        double radius = FieldLookCues.radius(k);
        int ticks = k.integer("ticks", 0);
        int age = k.age();
        int left = ticks > 0 ? ticks - HOUR_TAIL - age : Integer.MAX_VALUE;
        if (left <= 0) {
            return;
        }
        double rise = Shells.ease((age + 1.0D) / HOUR_IN);
        double strength = Math.min(rise, Shells.ease((double) left / HOUR_OUT));
        double swept = ticks > 0 ? hourSwept(age, ticks) : 0.0D;
        double standing = Math.max(1.0D / HOUR_MARKS, 1.0D - swept);
        double size = radius * (0.6D + 0.4D * rise);
        Vec3 face = k.at(0.0D, HOUR_FACE, 0.0D);
        int segments = Math.max(4, (int) Math.ceil(standing * HOUR_MARKS) * 4);
        k.mesh(0, WorldMeshes.sphere(HOUR_RIBS, k.anchor(), size, HOUR_RINGS, 0.0D, 0.5D).segments(segments)
                .repeat(HOUR_MARKS * standing).sweep(0.0D, TAU * standing).fades(HOUR_FADES).alpha(strength));
        k.mesh(1, WorldMeshes.disc(HOUR_DIAL, face, size * 0.62D, size * 0.98D).segments(segments).repeat(HOUR_MARKS * standing)
                .sweep(0.0D, TAU * standing).alpha(strength));
        double hand = ticks > 0 ? -swept * TAU : -age * TAU / 240.0D;
        k.mesh(2, WorldMeshes.disc(HOUR_HAND, face.add(0.0D, 0.03D, 0.0D), size * 0.08D, size * 0.9D).segments(128)
                .turn(hand - Math.PI).alpha(strength));
        if (k.at(0)) {
            k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul"), face, k.count(4), radius * 0.2D, 0.02D);
            k.sound("minecraft:particle.soul_escape", 0.8D, 0.6D);
        }
        int hour = (int) Math.floor(swept * HOUR_MARKS);
        if (ticks > 0 && age > 0 && hour < HOUR_MARKS && hour > (int) Math.floor(hourSwept(age - 1, ticks) * HOUR_MARKS)) {
            double fallen = -(hour - 0.5D) * TAU / HOUR_MARKS;
            Vec3 rib = k.at(Math.cos(fallen) * radius * 0.9D, HOUR_FACE + 0.3D, -Math.sin(fallen) * radius * 0.9D);
            k.scatter(k.dust(WITHER, 0.7F), rib, k.count(4), 0.1D, 0.01D);
            k.sound(Id.minecraft("block.bone_block.break"), rib, 0.3D, 0.6D);
            k.sound(Id.minecraft("block.lever.click"), rib, 0.3D, 1.3D);
        }
        if (strength >= 1.0D && k.every(6)) {
            k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), FieldLookCues.inside(k, radius * 0.7D, HOUR_FACE),
                    new Vec3(0.0D, 0.03D, 0.0D));
        }
    }

    /** The share of the round the hand has swept at {@code age} of a field of {@code ticks}: it starts once the cage is open. */
    static double hourSwept(int age, int ticks) {
        return Math.min(1.0D, Math.max(0, age - HOUR_IN) / (double) Math.max(1, ticks - HOUR_TAIL - HOUR_IN));
    }

    /** Lava: walking, swimming, plowing and spattering it. */
    private static void lava(CueSet cues) {
        cues.cue("lava_step", 1, (CueKit k) -> {
        });
        cues.cue("lava_swim", 10, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            k.cone(k.brush("adapt:ember", "minecraft:flame"), k.at(0.0D, 0.4D, 0.0D), back.add(0.0D, 0.3D, 0.0D), 30.0D, 2, 0.04D, 0.1D);
            if (k.at(0)) {
                k.sound("minecraft:block.lava.ambient", 0.4D, 1.2D);
            }
        });
        cues.cue("lava_skate", 6, (CueKit k) -> {
            Vec3 back = CueKit.flat(k.motion()).multiply(-1.0D);
            k.point(k.brush("adapt:brimstone", "minecraft:lava"), k.at(k.gauss(0.15D), 0.05D, k.gauss(0.15D)), back.multiply(0.3D));
            if (k.every(2)) {
                k.point(k.dust(FIRE, 0.9F), k.at(0.0D, 0.02D, 0.0D), Vec3.ZERO);
            }
        });
        cues.cue("lava_plow", 12, (CueKit k) -> {
            Vec3 ahead = CueKit.flat(k.vector("ahead", k.look()));
            Vec3 dir = ahead.lengthSquared() > 1.0E-6D ? ahead.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            double width = k.number("width", 2.0D);
            double reach = k.number("reach", 3.0D);
            double run = Shells.ease((k.age() + 1.0D) / 7.0D);
            double fade = Looks.strength(k, 1.0D, 5.0D);
            Vec3 front = k.anchor().add(dir.multiply(reach * run));
            int tongues = Math.max(2, Math.min(8, (int) Math.round(width / 0.45D)));
            for (int tongue = 0; tongue < tongues; tongue++) {
                double across = (tongue + 0.5D) / tongues - 0.5D;
                ElementLooks.flames(k, tongue * 2, front.add(CueKit.side(dir).multiply(across * width)), 0.24D,
                        (0.5D + 0.25D * ((tongue * 3) % 2)) * fade, fade, false);
            }
            ElementLooks.scorch(k, 20, k.anchor().add(dir.multiply(reach * run * 0.5D)), Math.max(0.4D, reach * run * 0.5D), 0.5D, fade * 0.7D);
            if (k.at(0)) {
                k.sound("minecraft:block.lava.extinguish", 0.6D, 0.7D);
            }
        });
        cues.cue("magma_spatter", 10, (CueKit k) -> {
            Vec3 to = k.entity("to");
            Vec3 target = to == null ? k.at(0.0D, 1.0D, 1.0D) : to.add(0.0D, 1.0D, 0.0D);
            if (k.at(0)) {
                Vec3 away = target.subtract(k.anchor());
                k.cone(k.brush("adapt:ember", "minecraft:lava"), k.anchor(), away.add(0.0D, away.length() * 0.4D, 0.0D), 20.0D, 8, 0.2D, 0.4D);
                k.sound("minecraft:block.lava.pop", 0.7D, 0.8D);
            }
            if (k.at(6)) {
                k.scatter(k.brush("adapt:brimstone", "minecraft:lava"), target, 5, 0.2D, 0.02D);
            }
        });
        cues.cue("lava_leash", 1, (CueKit k) -> {
        });
        cues.cue("strider_pave", 1, (CueKit k) -> {
        });
        cues.cue("strider_charge", 8, (CueKit k) -> {
            Vec3 back = CueKit.flat(k.motion()).multiply(-1.0D);
            k.cone(k.brush("adapt:ember", "minecraft:flame"), k.at(0.0D, 0.6D, 0.0D), back.add(0.0D, 0.2D, 0.0D), 25.0D, 2, 0.1D, 0.2D);
            ElementLooks.scorch(k, 0, k.anchor(), 0.3D + 0.6D * Shells.ease((k.age() + 1.0D) / 5.0D), 0.35D, Looks.strength(k, 1.0D, 4.0D));
            if (k.at(0)) {
                k.sound("minecraft:entity.strider.happy", 0.6D, 1.2D);
            }
        });
        cues.cue("steam_walker", 1, (CueKit k) -> {
        });
        cues.cue("hellfire_volley", 1, (CueKit k) -> {
        });
        cues.cue("fireball_split", 20, (CueKit k) -> {
            Vec3 velocity = k.vector("velocity", k.look());
            Vec3 ahead = velocity.lengthSquared() < 1.0E-6D ? k.look() : velocity.normalize();
            if (k.at(0)) {
                Vec3 fork = k.anchor().add(ahead.multiply(SPLIT_AHEAD));
                k.cone(k.brush("minecraft:flame"), fork, CueKit.turn(ahead, 25.0D), 8.0D, 4, 0.15D, 0.25D);
                k.cone(k.brush("minecraft:flame"), fork, CueKit.turn(ahead, -25.0D), 8.0D, 4, 0.15D, 0.25D);
                k.point(k.brush("minecraft:small_flame"), fork, Vec3.ZERO);
                k.sound("minecraft:entity.ghast.shoot", 0.6D, 1.4D);
            }
        });
        cues.cue("caught_fireball", 200, (CueKit k) -> {
            int ticks = Math.max(4, Math.min(200, k.integer("ticks", 20)));
            if (k.age() >= ticks) {
                return;
            }
            double strength = Math.min(Shells.ease((k.age() + 1.0D) / 4.0D), Shells.ease((ticks - k.age()) / 5.0D));
            Looks.swirl(k, 0, k.at(0.0D, -0.6D, 0.0D), 0.7D, 1.2D, k.age() * 0.04D, 0.8D * strength, 0xE8C878);
        });

        cues.cue("flame_sweep", 6, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            double arc = k.number("arc", 120.0D);
            double yaw = k.number("yaw", 0.0D);
            Vec3 facing = new Vec3(-Math.sin(Math.toRadians(yaw)), 0.0D, Math.cos(Math.toRadians(yaw)));
            double swing = Shells.ease((k.age() + 1.0D) / 4.0D);
            ElementLooks.slash(k, 0, k.anchor(), Vec3.UP, facing, radius, Math.min(1.2D, radius * 0.35D),
                    Math.toRadians(arc * (swing - 0.5D) * 0.6D), Looks.strength(k, 1.0D, 3.0D), 0xFF9A3C);
            if (k.at(0)) {
                k.sound("minecraft:item.firecharge.use", 0.6D, 0.9D);
            }
        });
        cues.cue("ghast_launch", 14, (CueKit k) -> {
            Looks.wave(k, 0, k.anchor(), 0.4D, 2.0D, 0, 7, 6, 0xEDEDF2);
            if (k.at(0)) {
                k.cone(k.brush("minecraft:cloud"), k.anchor(), new Vec3(0.0D, -1.0D, 0.0D), 40.0D, 6, 0.1D, 0.25D);
                k.sound("minecraft:entity.ghast.shoot", 0.6D, 0.7D);
            }
            if (k.age() < 10) {
                k.point(k.brush("adapt:speedline", "minecraft:cloud"), k.at(k.gauss(0.2D), -0.2D, k.gauss(0.2D)), new Vec3(0.0D, -0.2D, 0.0D));
            }
        });
        cues.cue("ash_cloud", 200, (CueKit k) -> {
            double strength = held(k, 8, 16);
            double radius = k.number("radius", 1.2D);
            if (k.every(2) && k.count(3, strength) > 0) {
                k.scatter(k.brush("adapt:ash_fall", "minecraft:ash"), k.at(0.0D, radius * 0.6D, 0.0D), k.count(3, strength), radius * 0.8D, 0.01D);
                k.point(k.dust(ASH, 1.2F), k.at(k.gauss(radius * 0.6D), k.gauss(radius * 0.4D), k.gauss(radius * 0.6D)), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.campfire.crackle", 0.6D, 0.7D);
            }
        });
        cues.cue("smolder", 200, (CueKit k) -> {
            double strength = held(k, 8, 16);
            double radius = k.number("radius", 0.6D);
            if (k.every(3) && k.count(2, strength) > 0) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(radius * 0.5D), -0.4D + k.random().nextDouble() * 0.4D, k.gauss(radius * 0.5D)), new Vec3(0.0D, 0.02D, 0.0D));
            }
            if (k.every(20) && strength > 0.5D) {
                k.sound("minecraft:block.campfire.crackle", 0.3D, 0.8D);
            }
        });
        cues.cue("leech", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.blaze.ambient", 0.4D, k.flag("defensive") ? 1.2D : 1.5D);
            }
        });
        cues.cue("rescue", 12, (CueKit k) -> {
            Looks.wave(k, 0, k.anchor(), 0.4D, 1.6D, 0xE6E6EA);
            if (k.at(0)) {
                k.cone(k.brush("adapt:ember", "minecraft:lava"), k.anchor(), Vec3.UP, 40.0D, 6, 0.1D, 0.25D);

                k.sound("minecraft:entity.strider.retreat", 0.6D, 1.2D);
            }
        });
    }

    /** Soul fire, ghast wards and strider gates. */
    private static void souls(CueSet cues) {
        cues.cue("soul_dome", 8, (CueKit k) -> {
            Vec3 from = k.vector("from", k.look());
            double radius = k.number("radius", 1.3D);
            boolean deflect = k.flag("deflect");
            double grow = Shells.ease((k.age() + 1.0D) / 4.0D);
            Looks.shell(k, 0, k.anchor(), radius * (0.6D + 0.4D * grow), true, Looks.strength(k, 1.0D, 4.0D), SOUL.packed());
            Vec3 face = k.anchor().add(from.lengthSquared() > 1.0E-6D ? from.normalize().multiply(radius) : Vec3.ZERO);
            ElementLooks.ring(k, 2, face, from, 0.1D, 0.55D, 0xD8E8F0);
            if (k.at(0)) {
                k.sound(deflect ? "minecraft:item.shield.block" : "minecraft:block.respawn_anchor.deplete", 0.6D, 1.3D);
            }
            if (k.flag("doused") && k.at(3)) {
                k.cone(k.dust(STEAM, 1.2F), k.anchor(), Vec3.UP, 40.0D, 6, 0.04D, 0.1D);
                k.sound("minecraft:block.fire.extinguish", 0.5D, 1.0D);
            }
        });
        cues.cue("soul_step", 8, (CueKit k) -> {
            if (!k.flag("burst")) {
                return;
            }
            double rise = ElementLooks.stand(k, 2.0D, 5.0D);
            ElementLooks.flames(k, 0, k.anchor(), 0.45D + 0.15D * k.progress(), 0.35D * rise, rise, true);
            if (k.at(0)) {
                k.sound("minecraft:block.soul_sand.step", 0.7D, 1.2D);
            }
        });
        cues.cue("rift_tear", 12, (CueKit k) -> {
            double open = Math.sin(Math.PI * k.progress());
            ElementLooks.ring(k, 0, k.anchor(), k.look(), 0.2D + 0.6D * open, 0.16D, Math.min(1.0D, open * 1.6D), 0xA060D8);
            ElementLooks.ring(k, 1, k.anchor(), k.look(), 0.1D + 0.45D * open, 0.08D, Math.min(1.0D, open * 1.2D), 0xFF8A3A);
            if (k.every(2)) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.anchor().add(k.gauss(0.3D), k.gauss(0.5D), k.gauss(0.3D)), new Vec3(0.0D, 0.03D, 0.0D));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.portal.trigger", 0.3D, 1.6D);
            }
        });
        cues.cue("strider_gate", 10, (CueKit k) -> {
            double open = Math.sin(Math.PI * k.progress());
            ElementLooks.ring(k, 0, k.at(0.0D, 1.0D, 0.0D), CueKit.flat(k.look()), 0.3D + 0.7D * open, 0.2D, Math.min(1.0D, open * 1.6D), 0x8A4BD0);
            if (k.at(2)) {
                k.cone(k.brush("adapt:ember", "minecraft:lava"), k.anchor(), Vec3.UP, 50.0D, 6, 0.08D, 0.18D);
                k.sound("minecraft:entity.strider.happy", 0.5D, 1.4D);
            }
        });
        cues.cue("warped_step", 10, (CueKit k) -> {
            Looks.gather(k, 0, k.anchor(), 0.6D, 1.8D, 0x14B4A0);
            if (k.at(0)) {
                k.sound("minecraft:block.nether_wart.break", 0.6D, 1.3D);
            }
            if (k.every(2)) {
                k.point(k.dust(new Rgb(40, 170, 160), 1.0F), k.at(k.gauss(0.3D), 0.1D, k.gauss(0.3D)), new Vec3(0.0D, 0.04D, 0.0D));
            }
        });
        cues.cue("brimstone_flask", 80, (CueKit k) -> {
            double strength = FieldLookCues.rise(k);
            int effects = Math.max(1, k.integer("effects", 1));
            double radius = FieldLookCues.radius(k);
            double tall = 0.7D + 0.12D * Math.min(4, effects);
            GearMeshes.fence(k, 0, GearMeshes.SOUL_FLAME, GearMeshes.WHITE, k.at(0.0D, 0.02D, 0.0D), radius, tall * Shells.ease((k.age() + 1.0D) / 8.0D),
                    4.0D, k.age() * 0.004D, strength);
            GearMeshes.fence(k, 1, GearMeshes.SOUL_FLAME, GearMeshes.WHITE, k.at(0.0D, 0.02D, 0.0D), radius * 0.97D,
                    tall * 0.7D * Shells.ease((k.age() - 2.0D) / 8.0D), 4.0D, 0.37D - k.age() * 0.006D, 0.8D * strength);
            if (k.every(12) && k.count(1, strength) > 0) {
                double angle = k.random().nextDouble() * Math.PI * 2.0D;
                k.point(k.brush("adapt:brimstone", "minecraft:lava"), k.at(Math.cos(angle) * radius, 0.6D, Math.sin(angle) * radius),
                        new Vec3(0.0D, 0.02D, 0.0D));
            }
        });
        cues.cue("wither_ward", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.5D, k.flag("mastery") ? 1.4D : 1.1D);
            }
        });
        cues.cue("soul_shell", 10, (CueKit k) -> {
            Looks.shell(k, 0, k.anchor(), 0.5D + 0.3D * Shells.ease((k.age() + 1.0D) / 5.0D), true, Looks.strength(k, 1.0D, 5.0D), SOUL.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.4D, 1.6D);
            }
        });
        cues.cue("soul_harvest", 14, (CueKit k) -> {
            if (k.age() < 8) {
                Looks.shell(k, 0, k.at(0.0D, 0.6D, 0.0D), 0.25D + 0.3D * Shells.ease((k.age() + 1.0D) / 4.0D), false,
                        Shells.ease((8.0D - k.age()) / 5.0D), SOUL.packed());
            }
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 0.9D);
            }
            if (k.flag("skull") && k.age() < 10) {
                k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(k.gauss(0.08D), 0.4D + k.age() * 0.2D, k.gauss(0.08D)), Vec3.ZERO);
            }
        });
        cues.cue("soul_to_gauge", 12, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.1D, 0.0D);
            double t = Math.min(1.0D, k.age() / 8.0D);
            if (k.age() <= 8) {
                k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.8D, 0.0D), Vec3.ZERO);
            } else {
                double after = (k.age() - 8.0D) / 4.0D;
                ElementLooks.ring(k, 0, chest.add(0.0D, -0.4D, 0.0D), Vec3.UP, 0.2D + 0.25D * Shells.ease(after), 0.12D, Shells.ease(1.0D - after) + 0.1D, 0x96141E);
            }
            if (k.at(8)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 1.4D);
            }
        });
        cues.cue("soul_crack", 14, (CueKit k) -> {
            boolean shatter = k.flag("shatter");
            Vec3 head = k.at(0.0D, k.number("height", 1.6D), 0.0D);
            if (!shatter && k.age() < 6) {
                for (int spoke = 0; spoke < 4; spoke++) {
                    double angle = Math.toRadians(spoke * 90.0D + 30.0D);
                    k.point(k.dust(SOUL, 0.5F), head.add(Math.cos(angle) * 0.06D * k.age(), Math.sin(angle) * 0.06D * k.age(), 0.0D), Vec3.ZERO);
                }
            }
            if (shatter && k.age() < 8) {
                Looks.shell(k, 0, head, 0.2D + 0.35D * Shells.ease((k.age() + 1.0D) / 3.0D), false, Shells.ease((8.0D - k.age()) / 6.0D), SOUL.packed());
            }
            if (shatter && k.at(0)) {
                k.sound("minecraft:block.glass.break", 0.6D, 1.4D);
            }

        });
        cues.cue("wither_tip", 14, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wither_skeleton.ambient", 0.4D, 1.6D);
            }
            if (k.every(2) && !k.firstPersonActor()) {
                Vec3 hand = k.at(0.0D, 1.35D, 0.0D).add(CueKit.flat(k.look()).multiply(0.5D)).add(CueKit.side(k.look()).multiply(0.38D));
                k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), hand, new Vec3(0.0D, 0.01D, 0.0D));
            }
        });
        cues.cue("soul_road", 1, (CueKit k) -> {
        });
    }

    /** Piglin barters and the items they throw. */
    private static void barter(CueSet cues) {
        cues.cue("barter_toss", 20, (CueKit k) -> {
            int kind = k.integer("kind", 0);
            Vec3 to = k.entity("target");
            Vec3 landing = to == null ? k.at(0.0D, 0.0D, 1.5D) : to.add(0.0D, 0.8D, 0.0D);
            int tosses = kind == 2 || kind == 3 ? 2 : 1;
            for (int toss = 0; toss < tosses; toss++) {
                int start = toss * (kind == 3 ? 8 : 4);
                if (k.during(start, start + 9)) {
                    double t = (k.age() - start) / 9.0D;
                    Vec3 at = k.anchor().add(landing.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 1.0D, 0.0D);
                    k.point(kind == 0 ? k.brush("adapt:soul_wisp", "minecraft:soul") : k.dust(GOLD, 1.0F), at, Vec3.ZERO);
                    if (kind == 4 && k.every(2)) {
                        k.point(k.dust(new Rgb(150, 90, 210), 0.6F), at.add(k.gauss(0.1D), 0.0D, k.gauss(0.1D)), Vec3.ZERO);
                    }
                }
                if (k.at(start)) {
                    k.sound("minecraft:entity.piglin.admiring_item", 0.5D, 1.2D + toss * 0.2D);
                }
            }
            if (kind == 1 && k.age() >= 10) {
                Looks.shell(k, 0, landing, 0.2D + 0.2D * Shells.ease((k.age() - 9.0D) / 3.0D), false, Shells.ease((20.0D - k.age()) / 7.0D), GOLD.packed());
            }
            if (kind == 1 && k.at(10)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.6D);
            }
        });
        cues.cue("broker_toss", 20, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.0D, 0.0D);
            double t = Math.min(1.0D, k.age() / 10.0D);
            Vec3 at = k.anchor().add(chest.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.9D, 0.0D);
            if (k.age() <= 10) {
                k.point(k.brush("adapt:ember", "minecraft:flame").tint(GOLD), at, Vec3.ZERO);
                k.point(k.dust(GOLD, 0.8F), at, Vec3.ZERO);
            }
            if (k.flag("bonus") && k.age() >= 11) {
                Looks.shell(k, 0, chest, 0.25D + 0.2D * Shells.ease((k.age() - 10.0D) / 3.0D), false, Shells.ease((20.0D - k.age()) / 6.0D), GOLD.packed());
            }
            if (k.flag("bonus") && k.at(11)) {
                k.sound("minecraft:entity.player.levelup", 0.3D, 1.8D);
            }
        });
    }

    /** Heat and fire on the player and the creatures they fight. */
    private static void body(CueSet cues) {
        cues.cue("fire_fizzle", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.extinguish", 0.4D, 1.4D);
            }
        });
        cues.cue("ash_puff", 1, (CueKit k) -> {
        });
        cues.cue("adrenaline", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.warden.heartbeat", 0.5D, 1.4D);
            }
        });
        cues.cue("blaze_heels", 1, (CueKit k) -> {
            if (k.at(0)) {
                if (k.integer("plates", 0) > 0) {
                    k.sound("minecraft:entity.blaze.burn", 0.4D, 1.1D + 0.1D * Math.min(4, k.integer("plates", 0)));
                }
            }
        });
        cues.cue("ember_return", 14, (CueKit k) -> {
            Vec3 to = k.entity("target");
            if (to == null) {
                return;
            }
            Vec3 chest = to.add(0.0D, 1.2D, 0.0D);
            for (int ember = 0; ember < 3; ember++) {
                double t = Math.min(1.0D, Math.max(0.0D, (k.age() - ember * 2) / 10.0D));
                if (t > 0.0D && t < 1.0D) {
                    k.point(k.brush("adapt:ember", "minecraft:flame"), k.anchor().add(chest.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), 5, 0.2D, 0.03D);
                k.sound("minecraft:entity.blaze.hurt", 0.3D, 1.6D);
            }
        });
        cues.cue("fire_thread", 8, (CueKit k) -> {
            double rise = ElementLooks.stand(k, 2.0D, 5.0D);
            ElementLooks.flames(k, 0, k.anchor(), 0.32D, 0.35D * rise, rise, false);
            if (k.at(0)) {
                k.sound("minecraft:entity.blaze.ambient", 0.3D, 1.8D);
            }
        });
        cues.cue("ember_mend", 14, (CueKit k) -> {
            Vec3 from = k.entity("source");
            Vec3 start = from == null ? k.at(0.0D, 1.0D, 1.0D) : from.add(0.0D, 1.1D, 0.0D);
            double t = Math.min(1.0D, k.age() / 8.0D);
            k.point(k.brush("adapt:ember", "minecraft:flame"), start.add(k.anchor().subtract(start).multiply(t)), Vec3.ZERO);
            if (k.age() >= 8) {
                Looks.shell(k, 0, k.anchor(), 0.2D + 0.15D * Shells.ease((k.age() - 7.0D) / 3.0D), false, Shells.ease((14.0D - k.age()) / 5.0D), FIRE.packed());
            }
            if (k.at(8)) {
                k.sound("minecraft:block.anvil.use", 0.3D, 1.8D);
            }
            if (k.during(9, 13)) {
                k.point(k.dust(new Rgb(255, 200, 120), 0.5F), k.anchor().add(k.gauss(0.15D), k.gauss(0.15D), k.gauss(0.15D)), Vec3.ZERO);
            }
        });
        cues.cue("heat_trail", 12, (CueKit k) -> {
            if (k.at(0) || k.at(6)) {
                k.cone(k.brush("minecraft:crimson_spore"), k.at(0.0D, 1.6D, 0.0D), Vec3.UP, 50.0D, 3, 0.03D, 0.06D);
                k.sound("minecraft:entity.strider.eat", 0.5D, 1.2D);
            }
        });
        cues.cue("spore_feet", 8, (CueKit k) -> {
            Looks.wave(k, 0, k.anchor(), 0.15D, 0.6D, 0xB4283C);
            if (k.at(0)) {
                k.sound("minecraft:block.fungus.step", 0.6D, 1.1D);
            }
        });
        cues.cue("idle_glint", 1, (CueKit k) -> {
        });
        cues.cue("shield_temper", 12, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.3D, 1.6D);
            }
            if (!k.firstPersonActor()) {
                Vec3 shield = k.at(0.0D, 1.1D, 0.0D).add(CueKit.flat(k.look()).multiply(0.5D)).add(CueKit.side(k.look()).multiply(-0.35D));
                double glow = Shells.ease((k.age() + 1.0D) / 8.0D);
                ElementLooks.ring(k, 0, shield, k.look(), 0.08D + 0.3D * glow, 0.08D + 0.3D * glow, Looks.strength(k, 1.0D, 5.0D),
                        new Rgb(255, (int) (150 + 80 * glow), 60).packed());
            }
        });
        cues.cue("blade_flame", 40, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 1));
            if (k.at(0)) {
                if (k.flag("out")) {
                    k.sound("minecraft:block.fire.extinguish", 0.4D, 1.6D);
                } else {
                    k.sound("minecraft:item.firecharge.use", 0.25D, 1.2D + 0.08D * Math.min(5, stacks));
                }
            }
            if (k.firstPersonActor()) {
                return;
            }
            Vec3 grip = k.at(0.0D, 1.05D, 0.0D).add(CueKit.flat(k.look()).multiply(0.35D)).add(CueKit.side(k.look()).multiply(0.38D));
            Vec3 tip = grip.add(k.look().multiply(0.25D + 0.12D * Math.min(5, stacks))).add(0.0D, 0.35D, 0.0D);
            if (k.flag("out")) {
                if (k.at(0)) {
                    k.cone(k.brush("minecraft:smoke"), tip, Vec3.UP, 40.0D, 5, 0.03D, 0.06D);
                }
            } else if (k.count(2, k.envelope(3, 10)) > 0) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), grip.add(tip.subtract(grip).multiply(k.random().nextDouble())), new Vec3(0.0D, 0.02D, 0.0D));
            }
        });
        cues.cue("hot_spring", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.bubble_column.upwards_ambient", 0.4D, 1.3D);
            }
        });
        cues.cue("scald", 10, (CueKit k) -> {
            Vec3 side = k.vector("direction", k.look()).multiply(-1.0D);
            if (k.at(0)) {
                k.cone(k.dust(STEAM, 1.5F), k.anchor().add(side.multiply(0.3D)), side.add(0.0D, 0.5D, 0.0D), 35.0D, 10, 0.06D, 0.14D);
                k.sound("minecraft:block.fire.extinguish", 0.5D, 1.0D);
            }
        });
        cues.cue("ember_bleed", 20, (CueKit k) -> {
            if (k.every(3)) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.at(k.gauss(0.2D), 0.9D, k.gauss(0.2D)), new Vec3(0.0D, -0.03D, 0.0D));
            }
            if (k.every(5)) {
                k.point(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), k.at(k.gauss(0.2D), 0.8D, k.gauss(0.2D)), Vec3.ZERO);
            }
        });
        cues.cue("fungal_feast", 1, (CueKit k) -> {
        });
        cues.cue("smelt_wound", 9, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.furnace.fire_crackle", 0.6D, 1.2D);
            }
            if (k.at(8)) {
                k.sound("adapt:pickaxe.quench", 0.4D, 1.4D);
            }
        });
        cues.cue("ash_letters", 16, (CueKit k) -> {
            Vec3 book = k.at(0.0D, 0.3D, 0.0D);
            if (k.age() < 10 && k.every(2)) {
                Vec3 from = k.at(k.gauss(0.4D), 1.2D + k.gauss(0.3D), k.gauss(0.4D));
                k.point(k.brush("adapt:glyph", "minecraft:enchant"), from, book.subtract(from).multiply(0.12D));
                k.point(k.brush("adapt:ember", "minecraft:flame"), from, new Vec3(0.0D, 0.02D, 0.0D));
            }
            Looks.wave(k, 0, book.add(0.0D, -0.3D, 0.0D), 0.1D, 0.55D, 12, 14, 2, 0x8A8580);
            if (k.at(12)) {
                k.sound("minecraft:item.book.put", 0.6D, 0.8D);
            }
        });
    }

    /** Drops that come out of blocks changed: fired, smelted, charred or found. */
    private static void drops(CueSet cues) {
        cues.cue("drop_fired", 1, (CueKit k) -> {
        });
        cues.cue("brimstone_grit", 1, (CueKit k) -> {
        });
        cues.cue("find_pop", 12, (CueKit k) -> {
            Vec3 out = k.vector("direction", Vec3.UP);
            Id block = k.id("block", Id.minecraft("netherrack"));
            if (k.at(0)) {
                k.cone(k.block(block), k.anchor(), out, 35.0D, 8, 0.06D, 0.18D);
            }
            if (k.at(3)) {
                k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(k.color("color", GOLD)), k.anchor().add(out.multiply(0.5D)), Vec3.ZERO);
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.3D);
            }
        });
        cues.cue("crater_lift", 14, (CueKit k) -> {
            if (k.age() < 8) {
                k.point(k.brush("adapt:rock_chip", "minecraft:crit"), k.at(k.gauss(0.6D), -0.5D + k.age() * 0.15D, k.gauss(0.6D)), new Vec3(0.0D, 0.05D, 0.0D));
                k.point(k.brush("adapt:ash_fall", "minecraft:ash"), k.at(k.gauss(0.8D), 0.0D, k.gauss(0.8D)), new Vec3(0.0D, 0.02D, 0.0D));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.gravel.break", 0.6D, 0.8D);
            }
        });
    }

    /** Secondary beats: hit procs, meals, strides, digs, recruits. */
    private static void procs(CueSet cues) {
        cues.cue("skull_kill", 10, (CueKit k) -> {
            double radius = k.number("radius", 1.5D);
            boolean longBomb = k.flag("long");
            if (k.at(0)) {
                k.scatter(k.brush("adapt:ash_fall", "minecraft:smoke"), k.anchor(), 4, 0.3D, 0.04D);
                k.sound("minecraft:entity.wither.hurt", 0.6D, 1.1D);
            }
            double reach = 0.3D + radius * Shells.ease((k.age() + 1.0D) / 8.0D);
            double fade = Looks.strength(k, 1.0D, 4.0D);
            ElementLooks.flames(k, 0, k.anchor(), reach, 0.45D * fade, fade, !longBomb);
            if (longBomb && k.at(3)) {
                k.sound("minecraft:ui.toast.challenge_complete", 0.7D, 1.0D);
            }
        });
        cues.cue("skull_denied", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.conduit.deactivate", 0.6D, 0.8D);
            }
            if (k.age() < 6 && k.every(2) && !k.firstPersonActor()) {
                Vec3 hand = k.anchor().add(CueKit.side(k.look()).multiply(-0.35D)).add(0.0D, -0.4D, 0.0D);
                k.point(k.brush("adapt:ash_fall", "minecraft:ash"), hand.add(k.gauss(0.05D), 0.0D, k.gauss(0.05D)), new Vec3(0.0D, -0.02D, 0.0D));
                k.point(k.dust(WITHER, 0.6F), hand, new Vec3(0.0D, 0.03D, 0.0D));
            }
        });
        cues.cue("fungus_bite", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.eat", 0.6D, 1.1D);
            }
        });
        cues.cue("fire_ward", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.ambient", 0.3D, 1.2D);
            }
        });
        cues.cue("lava_stride", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:brimstone", "minecraft:lava"), k.at(0.0D, 0.1D, 0.0D), k.heading().multiply(-1.0D).add(0.0D, 0.7D, 0.0D), 25.0D, 5, 0.15D, 0.3D);
                k.sound("minecraft:block.fire.extinguish", 0.25D, 1.4D);
            }
        });
        cues.cue("stride_ward", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.ambient", 0.3D, 1.2D);
            }
        });
        cues.cue("magma_brand", 10, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor().add(k.look().multiply(-1.0D)));
            Vec3 through = k.anchor().subtract(from);
            Vec3 dir = through.lengthSquared() > 1.0E-6D ? through.normalize() : Vec3.UP;
            Vec3 face = k.anchor().subtract(dir.multiply(0.3D));
            if (k.at(0)) {
                k.cone(k.brush("adapt:ember", "minecraft:flame"), face, dir.multiply(-1.0D).add(0.0D, 0.5D, 0.0D), 35.0D, 6, 0.12D, 0.25D);
                k.sound("minecraft:entity.blaze.hurt", 0.35D, 1.5D);
            }
            if (k.at(2)) {
                k.cone(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), k.anchor().add(dir.multiply(0.3D)), dir, 25.0D, 2, 0.05D, 0.1D);
            }
            if (k.age() >= 3 && k.age() < 8) {
                k.point(k.dust(FIRE, 0.7F), face.add(k.gauss(0.1D), -0.1D * (k.age() - 3), k.gauss(0.1D)), new Vec3(0.0D, -0.03D, 0.0D));
            }
        });
        cues.cue("ember_release", 6, (CueKit k) -> {
            Vec3 fist = k.vector("from", k.at(0.0D, 0.0D, -1.0D));
            int charges = Math.max(1, k.integer("charges", 1));
            Vec3 span = k.anchor().subtract(fist);
            if (k.age() < 2) {
                Vec3 at = fist.add(span.multiply(0.6D + 0.2D * k.age()));
                k.point(k.brush("adapt:ember", "minecraft:flame"), at, span.normalize().multiply(0.2D));
            }
            if (k.at(2)) {
                k.cone(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), span, 50.0D, Math.min(10, 4 + charges * 2), 0.08D, 0.22D);
                k.sound("minecraft:entity.blaze.shoot", 0.5D, 0.9D);
            }
        });
        cues.cue("ember_bank", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.fire.ambient", 0.4D, 1.4D + Math.max(1, k.integer("charges", 1)) * 0.08D);
            }
        });
        cues.cue("brimstone_harden", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.netherrack.break", 0.5D, 0.8D + (Math.max(1, k.integer("tier", 1)) - 1) * 0.2D);
            }
        });
        cues.cue("grip_sear", 4, (CueKit k) -> {
            if (k.at(0)) {
                if (!k.firstPersonActor()) {
                    k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), 3, 0.2D, 0.03D);
                }
                k.sound("minecraft:block.fire.ambient", 0.35D, 1.4D);
            }
        });
        cues.cue("forge_strike", 10, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor().add(0.0D, 0.0D, -1.0D));
            Vec3 dir = CueKit.flat(k.anchor().subtract(from));
            Vec3 facing = dir.lengthSquared() > 1.0E-6D ? dir.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            double swing = Shells.ease((k.age() + 1.0D) / 3.0D);
            ElementLooks.slash(k, 0, k.anchor(), Vec3.UP, facing, 0.7D, 0.3D, Math.toRadians(-40.0D + 80.0D * swing),
                    Looks.strength(k, 1.0D, 5.0D), 0xFFB050);
            if (k.at(0)) {
                k.scatter(k.brush("adapt:forge_spark", "minecraft:lava"), k.anchor(), 4, 0.25D, 0.1D);
                k.sound("minecraft:block.anvil.place", 0.25D, 1.7D);
            }
            if (k.at(2)) {
                k.cone(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), facing.add(0.0D, 0.6D, 0.0D), 30.0D, 4, 0.06D, 0.14D);
                k.sound("minecraft:block.fire.ambient", 0.3D, 1.3D);
            }
        });
        cues.cue("hound_bite", 10, (CueKit k) -> {
            Vec3 from = k.vector("from", k.anchor().add(0.0D, 0.0D, -1.0D));
            Vec3 dir = CueKit.flat(k.anchor().subtract(from));
            Vec3 facing = dir.lengthSquared() > 1.0E-6D ? dir.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            double gap = 0.32D * (1.0D - Shells.ease((k.age() + 1.0D) / 3.0D)) + 0.04D;
            double fade = Looks.strength(k, 1.0D, 5.0D);
            Vec3 side = CueKit.side(facing);
            Vec3 front = k.anchor().subtract(facing.multiply(0.3D));
            ElementLooks.slash(k, 0, front.add(0.0D, gap + 0.3D, 0.0D), side, new Vec3(0.0D, -1.0D, 0.0D), 0.32D, 0.12D, 0.0D, fade, 0xFF8A3A);
            ElementLooks.slash(k, 1, front.add(0.0D, -gap - 0.3D, 0.0D), side, Vec3.UP, 0.32D, 0.12D, 0.0D, fade, 0xFF8A3A);
            if (k.at(3)) {
                k.scatter(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), 5, 0.2D, 0.04D);
                k.sound("minecraft:entity.wolf.growl", 0.3D, 1.5D);
                k.sound("minecraft:block.fire.ambient", 0.3D, 1.2D);
            }
        });
        cues.cue("leash_pull", 8, (CueKit k) -> {
            Vec3 back = k.heading().multiply(-1.0D);
            if (k.at(0)) {
                k.sound("minecraft:block.lava.pop", 0.3D, 1.4D);
            }
            if (k.age() < 4 && !k.firstPersonActor()) {
                Vec3 hand = k.at(0.0D, 1.0D, 0.0D).add(CueKit.side(back).multiply(0.3D));
                k.point(k.brush("adapt:ember", "minecraft:flame"), hand.add(back.multiply(0.2D * k.age())), back.multiply(0.08D).add(0.0D, -0.03D, 0.0D));
            }
            if (k.at(3)) {
                k.point(k.brush("adapt:brimstone", "minecraft:lava"), k.at(0.0D, 0.05D, 0.0D).add(back.multiply(0.6D)), Vec3.ZERO);
            }
        });
        cues.cue("siphon_drink", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.5D, 1.4D);
            }
        });
        cues.cue("gate_landing", 12, (CueKit k) -> {
            Looks.gather(k, 0, k.anchor(), 1.0D, 2.2D, 0x8A4BD0);
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 0.8D);
            }
            if (k.age() >= 8) {
                ElementLooks.scorch(k, 4, k.anchor(), 0.3D + 0.4D * Shells.ease((k.age() - 7.0D) / 3.0D), 0.3D, Shells.ease((12.0D - k.age()) / 4.0D));
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.strider.happy", 0.5D, 1.2D);
            }
        });
        cues.cue("recruit_rise", 18, (CueKit k) -> {
            double rise = ElementLooks.stand(k, 4.0D, 7.0D);
            ElementLooks.spikes(k, 0, k.at(0.0D, -0.95D, 0.0D), ElementLooks.BONE_TEXTURE, 0.6D, 0.55D * rise, 0.2D, 1.2D,
                    Math.min(1.0D, rise * 2.0D), 0xD8D0C0);
            Looks.gather(k, 2, k.at(0.0D, -0.95D, 0.0D), 0.6D, 2.0D, SOUL.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.wither_skeleton.hurt", 0.7D, 0.6D);
            }
            if (k.at(12)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 0.9D);
            }

        });
        cues.cue("recruit_fade", 16, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:particle.soul_escape", 0.6D, 0.7D);
            }
            if (k.age() < 10) {
                k.point(k.brush("adapt:ash_fall", "minecraft:ash"), k.at(k.gauss(0.25D), 0.8D - k.age() * 0.18D, k.gauss(0.25D)), new Vec3(0.0D, -0.04D, 0.0D));
                if (k.every(2)) {
                    k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), k.at(k.gauss(0.2D), 0.2D, k.gauss(0.2D)), new Vec3(k.gauss(0.02D), 0.08D, k.gauss(0.02D)));
                }
            }
        });
    }

    /** Fade in over {@code in} ticks, hold, and fade out over {@code out} ticks before the {@code ticks} argument ends. */
    private static double held(CueKit k, int in, int out) {
        int ticks = k.integer("ticks", k.lifetime());
        double fadeIn = Math.min(1.0D, (k.age() + 1.0D) / in);
        double fadeOut = Math.max(0.0D, Math.min(1.0D, (ticks - k.age()) / (double) out));
        return Math.min(fadeIn, fadeOut);
    }
}
