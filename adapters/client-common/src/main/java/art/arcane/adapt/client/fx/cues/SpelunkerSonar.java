package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

import java.util.Random;

/**
 * The ore sonar's shell. Each tick it lights the faces of rock the shell crossed since the last one with bright streaks
 * one or two blocks long lying on the rock along the front, each fading behind it, so one band runs out over every floor, wall
 * and ceiling it passes instead of a ring redrawn in steps. A client without the streak sprite gets a short row of
 * glints in its place. The band thickens as the shell widens and thins out over its last blocks. Nothing is drawn in
 * open air or inside rock, where a shell has nothing to touch. Flag {@code charge} is the press before the shell is
 * released: a click and nothing drawn.
 */
public final class SpelunkerSonar {
    /** The longest a shell travels: 32 blocks at 0.8 a tick, and two ticks to spare. */
    static final int LIFETIME = 42;
    static final int MAX_STREAKS = 84;
    static final int MAX_SAMPLES = 600;
    static final int STREAK_GLINTS = 3;
    private static final double STREAK_STEP = 0.24D;
    /** From this many blocks out the front is flat enough for each touch to lay two streaks end to end. */
    static final double LONG_FROM = 4.0D;
    /** Nothing is lit closer than this, where the streaks would pile onto one spot. */
    static final double START = 1.5D;
    private static final int TAIL_TICKS = 4;
    private static final Rgb ORE = Rgb.of(0xE8C44A);
    private static final double FACE_INSET = 0.46D;
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private SpelunkerSonar() {
    }

    /** Which block cells stop the shell. */
    @FunctionalInterface
    interface Rock {
        boolean solid(int x, int y, int z);
    }

    /** A point of rock face the shell lights, and which way that face looks. */
    record Touch(Vec3 at, Vec3 normal) {
    }

    public static void register(CueSet cues) {
        cues.cue("sonar", LIFETIME, (CueKit k) -> {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
                draw(k, (int x, int y, int z) -> level.getBlockState(cell.set(x, y, z)).canOcclude());
            }
        });
    }

    static void draw(CueKit k, Rock rock) {
        if (k.flag("charge")) {
            if (k.at(0)) {
                k.sound("minecraft:block.sculk_sensor.clicking", 0.5D, 1.0D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 8.0D));
        double speed = Math.max(0.1D, k.number("speed", 0.8D));
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bell", 0.6D, 0.8D);
            k.sound("minecraft:block.sculk_sensor.clicking", 0.4D, 1.4D);
        }
        double inner = k.age() * speed;
        if (inner >= radius || inner < START) {
            return;
        }
        double outer = Math.min(radius, inner + speed);
        CueKit.Brush streak = k.brush("adapt:sonar_streak", "minecraft:wax_off").tint(k.color("color", ORE)).always();
        boolean laid = k.oriented(streak);
        int budget = k.count(streaks(inner, radius, speed));
        int samples = (int) Math.min(MAX_SAMPLES, 96.0D + 10.0D * outer * outer);
        Random random = k.random();
        Vec3 origin = k.anchor();
        for (int sample = 0; sample < samples && budget > 0; sample++) {
            Vec3 direction = direction(random);
            Touch lit = touch(origin, direction, inner + (outer - inner) * random.nextDouble(), rock);
            if (lit != null) {
                Vec3 along = along(lit.normal(), direction);
                if (laid && inner >= LONG_FROM) {
                    k.streak(streak, lit.at().add(along.multiply(0.5D)), along);
                    k.streak(streak, lit.at().subtract(along.multiply(0.5D)), along);
                } else if (laid) {
                    k.streak(streak, lit.at(), along);
                } else {
                    for (int glints = 0; glints < STREAK_GLINTS; glints++) {
                        k.point(streak, lit.at().add(along.multiply((glints - (STREAK_GLINTS - 1) * 0.5D) * STREAK_STEP)), Vec3.ZERO);
                    }
                }
                budget--;
            }
        }
    }

    /**
     * Streaks drawn in the tick the shell stands {@code inner} blocks out: more as it widens, fewer over its last
     * {@link #TAIL_TICKS} ticks before {@code radius}.
     */
    static int streaks(double inner, double radius, double speed) {
        double tail = Math.min(1.0D, (radius - inner) / (TAIL_TICKS * speed));
        return (int) Math.ceil(Math.min(MAX_STREAKS, 18.0D + 4.0D * inner) * Math.max(0.0D, tail));
    }

    /** The line of the front on a face looking along {@code normal}: across the shell's travel, flat on the face. */
    static Vec3 along(Vec3 normal, Vec3 direction) {
        Vec3 across = cross(normal, direction);
        if (across.lengthSquared() < 1.0E-6D) {
            across = cross(normal, Math.abs(normal.y()) > 0.5D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP);
        }
        return across.normalize();
    }

    private static Vec3 cross(Vec3 a, Vec3 b) {
        return new Vec3(a.y() * b.z() - a.z() * b.y(), a.z() * b.x() - a.x() * b.z(), a.x() * b.y() - a.y() * b.x());
    }

    /**
     * Where the shell point {@code reach} blocks out along {@code direction} lights rock: on the face of the solid cell
     * it is about to enter, tried along its travel first. Null when the point is inside rock or touches none.
     */
    static Touch touch(Vec3 origin, Vec3 direction, double reach, Rock rock) {
        Vec3 point = origin.add(direction.multiply(reach));
        int x = (int) Math.floor(point.x());
        int y = (int) Math.floor(point.y());
        int z = (int) Math.floor(point.z());
        if (rock.solid(x, y, z)) {
            return null;
        }
        int[] best = null;
        double bestAlong = -2.0D;
        for (int[] face : FACES) {
            double along = face[0] * direction.x() + face[1] * direction.y() + face[2] * direction.z();
            if (along > bestAlong && rock.solid(x + face[0], y + face[1], z + face[2])) {
                best = face;
                bestAlong = along;
            }
        }
        if (best == null) {
            return null;
        }
        return new Touch(new Vec3(best[0] == 0 ? point.x() : x + 0.5D + best[0] * FACE_INSET,
                best[1] == 0 ? point.y() : y + 0.5D + best[1] * FACE_INSET,
                best[2] == 0 ? point.z() : z + 0.5D + best[2] * FACE_INSET), new Vec3(-best[0], -best[1], -best[2]));
    }

    private static Vec3 direction(Random random) {
        double height = random.nextDouble() * 2.0D - 1.0D;
        double turn = random.nextDouble() * Math.PI * 2.0D;
        double flat = Math.sqrt(Math.max(0.0D, 1.0D - height * height));
        return new Vec3(Math.cos(turn) * flat, height, Math.sin(turn) * flat);
    }
}
