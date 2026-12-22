package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** Nether underfoot: basalt crust on walked lava, the plate under a standing walker, soul footprints and the lava leash. */
final class NetherFootCues {
    static final Id BASALT = Id.minecraft("textures/block/basalt_top.png");
    static final Id MAGMA = Id.minecraft("textures/block/magma.png");
    private static final Id SOUL_FLAME = Shells.texture("soul_flame");
    private static final Id LEASH = Shells.texture("leash");
    static final int STEP_CRUST = 20;
    static final int CRUST_SINK = 6;
    static final double STEP_SIZE = 0.7D;
    static final double FOOTING_SIZE = 0.8D;
    /** Flat speed at which a walker's footing plate has faded out, in blocks per tick. */
    static final double FOOTING_SPEED = 0.08D;
    static final int LEASH_TICKS = 40;
    static final int PET_CRUST = 16;
    static final double PET_STRIDE = 0.6D;
    static final int PET_CRUST_LIFE = 22;
    /** Client ticks after which a pet's last crust no longer counts. */
    static final long PET_STALE = 60L;
    private static final long PET_SOUND_GAP = 8L;
    private static final int LEASH_POINTS = 9;
    private static final double LEASH_SAG = 0.3D;
    private static final double LEASH_HOT_END = 0.3D;
    private static final Map<UUID, Pet> PETS = new ConcurrentHashMap<>();
    /** The client's game clock in ticks; the pet crust ages run on it so overlapping leash cues agree. */
    static LongSupplier clock = NetherFootCues::gameTime;

    private NetherFootCues() {
    }

    static void register(CueSet cues) {
        cues.timed("lava_step", STEP_CRUST + CRUST_SINK, NetherFootCues::lavaStep);
        cues.cue("lava_footing", 20, NetherFootCues::footing);
        cues.cue("hellwalker_soul_step", 12, NetherFootCues::soulStep);
        cues.timed("lava_leash", LEASH_TICKS, NetherFootCues::leash);
    }

    /** One footprint of basalt crust under the step, keyed by its block so a second step there replaces it. */
    static void lavaStep(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), k.at(0.0D, 0.07D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
            k.sound(Id.minecraft("block.basalt.step"), k.anchor(), 0.25D, 1.0D);
        }
        int crust = Math.max(1, k.integer("crustTicks", STEP_CRUST));
        Vec3 at = k.anchor();
        crust(k, List.of((int) Math.floor(at.x()), (int) Math.floor(at.z()), "lava_step"), at, k.number("yaw", 0.0D), STEP_SIZE,
                crust, k.age());
    }

    /**
     * A flat basalt footprint {@code size} wide at {@code at}, turned to {@code yaw}, cooling from ember to crust over
     * {@code crustTicks} while a magma heart draws in from its edges to its centre, then sinking and fading.
     */
    static void crust(CueKit k, Object key, Vec3 at, double yaw, double size, int crustTicks, int age) {
        double sink = Math.max(0, age - crustTicks) / (double) CRUST_SINK;
        if (sink >= 1.0D) {
            return;
        }
        double cooled = Math.min(1.0D, age / (double) crustTicks);
        Vec3 facing = facing(yaw);
        double half = size * 0.5D;
        Vec3 floor = at.add(0.0D, 0.01D - 0.04D * sink, 0.0D);
        k.keyed(List.of(key, 0), flat(BASALT, floor, facing, half).tint(cooling(cooled)).alpha(0.85D * (1.0D - sink)));
        double heart = heart(size, crustTicks, age);
        if (heart > 0.0D) {
            k.keyed(List.of(key, 1), flat(MAGMA, floor.add(0.0D, 0.005D, 0.0D), facing, heart * 0.5D).alpha(0.85D));
        }
    }

    /** Side of the hot heart of a footprint {@code size} wide: 0.6 of its width shrinking to nothing by 60% of the crust. */
    static double heart(double size, int crustTicks, int age) {
        double share = 1.0D - age / (0.6D * crustTicks);
        return share <= 0.0D ? 0.0D : size * (0.6D / STEP_SIZE) * share;
    }

    /** Ember orange darkening through a deep ember to the cold crust as {@code cooled} goes from 0 to 1. */
    static int cooling(double cooled) {
        Rgb hot = SkillMaterial.NETHER_EMBER;
        Rgb deep = mix(hot, new Rgb(0, 0, 0), 0.65D);
        return cooled < 0.5D ? mix(hot, deep, cooled * 2.0D).packed() : mix(deep, SkillMaterial.NETHER_CRUST, cooled * 2.0D - 1.0D).packed();
    }

    /** The dark plate under a walker standing on held lava; it fades as they walk off and the footprints take over. */
    static void footing(CueKit k) {
        double alpha = footingAlpha(CueKit.flat(k.motion()).length());
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 facing = CueKit.flat(k.look());
        Vec3 ahead = facing.lengthSquared() > 1.0E-6D ? facing.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 floor = k.at(0.0D, 0.01D, 0.0D);
        k.mesh(0, flat(BASALT, floor, ahead, FOOTING_SIZE * 0.5D).tint(SkillMaterial.NETHER_CRUST.packed()).alpha(alpha));
        k.mesh(1, flat(MAGMA, floor.add(0.0D, 0.005D, 0.0D), ahead, 0.175D).alpha(0.6D * alpha));
    }

    static double footingAlpha(double flatSpeed) {
        return Math.max(0.0D, Math.min(1.0D, 1.0D - flatSpeed / FOOTING_SPEED));
    }

    /** Two soul-blue prints at the feet as a soul-ground stride starts, browning into the sand. */
    static void soulStep(CueKit k) {
        Vec3 facing = facing(k.number("yaw", 0.0D));
        Vec3 side = CueKit.side(facing);
        int tint = mix(SkillMaterial.NETHER_SOUL, SkillMaterial.NETHER_CRUST, k.progress()).packed();
        double alpha = k.envelope(2, 6);
        for (int foot = 0; foot < 2; foot++) {
            Vec3 at = k.at(0.0D, 0.02D, 0.0D).add(side.multiply(foot == 0 ? -0.06D : 0.06D));
            k.mesh(foot, WorldMeshes.card(SOUL_FLAME, at, new double[]{0.06D, 0.06D}, new double[]{0.11D, -0.11D})
                    .axis(facing).across(side).tint(tint).alpha(alpha));
            if (k.at(0)) {
                k.point(k.brush("adapt:soul_wisp", "minecraft:soul"), at, new Vec3(0.0D, 0.03D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.soul_sand.step"), k.anchor(), 0.35D, 1.0D);
        }
    }

    /** Crust under the pet's steps on lava and a hot leash from the owner's hand to its collar. */
    static void leash(CueKit k) {
        UUID petId = k.args().entity("pet", null);
        Vec3 pet = k.entity("pet");
        if (petId == null || pet == null) {
            return;
        }
        long now = clock.getAsLong();
        PETS.entrySet().removeIf((Map.Entry<UUID, Pet> entry) -> now - entry.getValue().last.time() > PET_STALE);
        Vec3 owner = k.entity("owner");
        Pet state = PETS.get(petId);
        if (isLava(k, pet)) {
            Step last = state == null ? null : state.last;
            if (last == null || CueKit.flat(pet.subtract(last.at())).length() >= PET_STRIDE) {
                Vec3 heading = last == null ? (owner == null ? Vec3.ZERO : CueKit.flat(pet.subtract(owner))) : CueKit.flat(pet.subtract(last.at()));
                double yaw = heading.lengthSquared() > 1.0E-6D ? Math.toDegrees(Math.atan2(-heading.x(), heading.z())) : 0.0D;
                boolean sound = last == null || now - last.sounded() >= PET_SOUND_GAP;
                Step laid = new Step(pet, now, sound ? now : last.sounded(), yaw);
                state = state == null ? new Pet(laid) : state.with(laid);
                PETS.put(petId, state);
                if (sound) {
                    k.sound(Id.minecraft("block.basalt.step"), pet, 0.2D, 1.3D);
                }
            }
        }
        if (state != null) {
            for (Step step : state.crusts) {
                int age = (int) (now - step.time());
                if (age < PET_CRUST_LIFE) {
                    crust(k, List.of(petId, (int) Math.floor(step.at().x()), (int) Math.floor(step.at().z())), step.at(),
                            step.yaw(), 0.45D, PET_CRUST, age);
                }
            }
        }
        if (owner != null) {
            leashLine(k, petId, owner, pet);
        }
    }

    /** The sagging leash, hide in the middle and ember at both ends, faded near any first-person camera. */
    private static void leashLine(CueKit k, UUID petId, Vec3 owner, Vec3 pet) {
        Vec3 line = CueKit.flat(pet.subtract(owner));
        Vec3 hand = owner.add(0.0D, 1.0D, 0.0D).add(CueKit.side(line.lengthSquared() > 1.0E-6D ? line : new Vec3(0.0D, 0.0D, 1.0D)).multiply(0.35D));
        Vec3 collar = pet.add(0.0D, 0.5D, 0.0D);
        double length = collar.subtract(hand).length();
        double hot = length <= 0.0D ? 0.5D : Math.min(0.5D, LEASH_HOT_END / length);
        double strength = k.envelope(4, 6);
        int part = 0;
        double[][] spans = {{0.0D, hot}, {hot, 1.0D - hot}, {1.0D - hot, 1.0D}};
        for (double[] span : spans) {
            Vec3[] points = new Vec3[LEASH_POINTS];
            double[] widths = new double[LEASH_POINTS];
            double[] fades = new double[LEASH_POINTS];
            for (int i = 0; i < LEASH_POINTS; i++) {
                double t = span[0] + (span[1] - span[0]) * i / (LEASH_POINTS - 1);
                Vec3 at = leashPoint(hand, collar, t);
                points[i] = at.subtract(k.anchor());
                widths[i] = 0.05D;
                fades[i] = k.nearCamera(at);
            }
            int tint = part == 1 ? SkillMaterial.TAMING_HIDE.packed() : SkillMaterial.NETHER_EMBER.packed();
            k.keyed(List.of(petId, "leash", part), WorldMeshes.ribbon(LEASH, k.anchor(), points, widths).fades(fades).tint(tint)
                    .alpha(strength));
            part++;
        }
    }

    /** Where the leash runs {@code t} of the way from the hand to the collar, sagging in the middle. */
    static Vec3 leashPoint(Vec3 hand, Vec3 collar, double t) {
        return hand.add(collar.subtract(hand).multiply(t)).add(0.0D, -LEASH_SAG * 4.0D * t * (1.0D - t), 0.0D);
    }

    static boolean isLava(CueKit k, Vec3 at) {
        Id lava = Id.minecraft("lava");
        return lava.equals(k.fluid(at)) || lava.equals(k.fluid(at.add(0.0D, -1.0D, 0.0D)));
    }

    static void forgetPets() {
        PETS.clear();
    }

    private static WorldMeshes.Mesh flat(Id texture, Vec3 center, Vec3 facing, double half) {
        return WorldMeshes.card(texture, center, new double[]{half, half}, new double[]{half, -half}).axis(facing).across(CueKit.side(facing));
    }

    /** Minecraft yaw in degrees as a level unit vector. */
    static Vec3 facing(double yaw) {
        double radians = Math.toRadians(yaw);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    static Rgb mix(Rgb from, Rgb to, double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * t),
                (int) Math.round(from.green() + (to.green() - from.green()) * t),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * t));
    }

    private static long gameTime() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.level == null ? 0L : minecraft.level.getGameTime();
    }

    private record Step(Vec3 at, long time, long sounded, double yaw) {
    }

    /** A pet's last crust and the crusts still cooling behind it, oldest first. */
    private record Pet(Step last, Deque<Step> crusts) {
        private Pet(Step first) {
            this(first, new ArrayDeque<>(List.of(first)));
        }

        private Pet with(Step laid) {
            Deque<Step> kept = new ArrayDeque<>(crusts);
            kept.addLast(laid);
            while (kept.size() > 4) {
                kept.removeFirst();
            }
            return new Pet(laid, kept);
        }
    }
}
