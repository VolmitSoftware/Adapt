package art.arcane.adapt.client.entity;

import art.arcane.adapt.mod.registry.entity.AdaptEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * End-over-end spin for a thrown item, like a thrown axe: the sprite stands in the vertical plane that holds the
 * flight, so from behind it is a thin upright line, and it rolls about the horizontal axis across the flight, its top
 * going over and forward. Item models drawn with no display transform are centred on the origin, so the roll turns
 * about the middle of the sprite.
 */
final class Tumble {
    private static final float SCALE = 0.5F;
    private static final double MOVING = 1.0E-6D;
    private static final float EDGE_ON = (float) Math.toRadians(-90.0D);
    private static final Map<AdaptEntity, Track> TRACKS = new WeakHashMap<>();

    private Tumble() {
    }

    /** The heading and spin to draw {@code entity} with this frame, smoothed across frames. */
    static Track track(AdaptEntity entity, float partialTick) {
        Track track = TRACKS.computeIfAbsent(entity, (AdaptEntity key) -> new Track());
        Vec3 motion = entity.getDeltaMovement();
        boolean moving = motion.lengthSqr() > MOVING;
        float heading = motion.x * motion.x + motion.z * motion.z > MOVING
            ? (float) Math.atan2(motion.x, motion.z) : Float.NaN;
        track.frame(entity.tickCount + partialTick, entity.spin(), moving, heading);
        return track;
    }

    /** The yaw in radians an item that has not moved sideways yet is drawn with. */
    static float restingHeading(AdaptEntity entity) {
        return (float) Math.toRadians(-entity.getYRot());
    }

    /** The item's turn: heading yaw, then the roll about the axis across the flight, then the sprite turned edge-on. */
    static Quaternionf orientation(float heading, float spinDegrees) {
        return new Quaternionf().rotationY(heading)
            .rotateX((float) Math.toRadians(spinDegrees))
            .rotateY(EDGE_ON);
    }

    static void apply(PoseStack pose, float heading, float spinDegrees, float lift) {
        pose.translate(0.0F, lift, 0.0F);
        Quaternionf turn = orientation(heading, spinDegrees);
        pose.last().pose().rotate(turn);
        pose.last().normal().rotate(turn);
        pose.scale(SCALE, SCALE, SCALE);
    }

    static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        } else if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    /**
     * Per-entity flight look on the client. The server sends the spin about once a tick, and those packets bunch and
     * skip, so the drawn angle runs on its own clock: it turns at the measured rate since the last packet and is pulled
     * gently toward where the server is, never jumping. Once it stops it stays where it came to rest. Time is in client
     * ticks.
     */
    static final class Track {
        private static final float PULL = 0.6F;
        private static final float LOOK_AHEAD = 1.5F;
        private static final float RESYNC = 5.0F;
        private boolean started;
        private float last;
        private float synced;
        private float arrived;
        private float rate;
        private boolean spun;
        private float spin;
        private float heading = Float.NaN;

        void frame(float now, float syncedSpin, boolean moving, float headingRadians) {
            if (!started) {
                started = true;
                last = now;
                synced = syncedSpin;
                arrived = now;
                spin = syncedSpin;
                heading = headingRadians;
                return;
            }
            float step = now - last;
            last = now;
            if (syncedSpin != synced) {
                float gap = Math.max(1.0F, Math.round(now - arrived));
                rate = wrapDegrees(syncedSpin - synced) / gap;
                spun = true;
                synced = syncedSpin;
                arrived = now;
            }
            float target = synced + rate * Math.min(now - arrived, LOOK_AHEAD);
            if (!moving) {
                rate = 0.0F;
            } else if (step < 0.0F || step > RESYNC) {
                spin = target;
            } else {
                spin += rate * step;
                spin += wrapDegrees(target - spin) * Math.min(1.0F, step * PULL);
            }
            spin %= 360.0F;
            if (spin < 0.0F) {
                spin += 360.0F;
            }
            if (!Float.isNaN(headingRadians)) {
                if (Float.isNaN(heading) || step < 0.0F || step > RESYNC) {
                    heading = headingRadians;
                } else {
                    float turn = wrapDegrees((float) Math.toDegrees(headingRadians - heading));
                    heading += (float) Math.toRadians(turn * Math.min(1.0F, step * PULL));
                }
            }
        }

        /** True once the item has been seen to spin; an item that never spins faces the camera instead. */
        boolean spins() {
            return spun || synced != 0.0F;
        }

        /** The spin in degrees to draw this frame. */
        float spin() {
            return spin;
        }

        /** The heading in radians to draw this frame, or {@code fallback} before any horizontal motion was seen. */
        float heading(float fallback) {
            return Float.isNaN(heading) ? fallback : heading;
        }
    }
}
