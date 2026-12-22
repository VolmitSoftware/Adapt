package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Excavation's solid bits that fly and settle: soil and steel pieces, liquid drops, and their timing. */
final class ExcavationArt {
    /** A life long enough that {@link TradeArt#flight} never shrinks a piece; pieces fade by alpha instead. */
    private static final int NO_SHRINK = 1000;
    static final Id DROP = Shells.texture("splash");
    static final Id GLOBE = Shells.texture("blood_globe");

    private ExcavationArt() {
    }

    /**
     * Pieces of {@code piece} flown by {@code spec} from {@code origin} along {@code normal} (level and round when
     * null), {@code length} long, tumbling while they fly and lying still once they rest. They fade from tick
     * {@code fadeFrom} and are gone at {@code goneAt}. Surfaces {@code slot} to {@code slot + count - 1}.
     */
    static void pieces(CueKit k, int slot, FxPiece piece, Vec3 origin, Vec3 normal, TradeArt.Chips spec, double length,
                       int tint, int fadeFrom, int goneAt) {
        int age = k.age();
        if (age >= goneAt) {
            return;
        }
        double alpha = age < fadeFrom ? 1.0D : (goneAt - age) / (double) Math.max(1, goneAt - fadeFrom);
        List<TradeArt.Chip> flown = TradeArt.flight(spec, origin, normal, age, NO_SHRINK);
        for (int index = 0; index < flown.size(); index++) {
            TradeArt.Chip bit = flown.get(index);
            double size = length * bit.size() / Math.max(1.0E-6D, spec.sizeMax());
            boolean resting = bit.at().y() <= spec.floorY() + 1.0E-3D;
            Quat turn = resting ? Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) bit.spin())
                    : Quat.axisAngle(bit.tipped() ? 1.0F : 0.0F, 0.6F, bit.tipped() ? 0.0F : 1.0F, (float) (bit.spin() * 2.0D));
            k.mesh(slot + index, WorldMeshes.piece(bit.at(), piece,
                    new Transform(Vec3.ZERO, turn, new Vec3(size, size * 0.35D, size * 0.5D), Quat.IDENTITY)).tint(tint).alpha(alpha));
        }
    }

    /**
     * Drops of liquid {@code radius} across flown by {@code spec}; each is gone on the tick it reaches the floor, and
     * all of them by {@code goneAt}. Surfaces {@code slot} to {@code slot + count - 1}.
     */
    static void drops(CueKit k, int slot, Id texture, Vec3 origin, Vec3 normal, TradeArt.Chips spec, double radius, int tint,
                      double alpha, int goneAt) {
        if (k.age() >= goneAt) {
            return;
        }
        List<TradeArt.Chip> flown = TradeArt.flight(spec, origin, normal, k.age(), NO_SHRINK);
        for (int index = 0; index < flown.size(); index++) {
            Vec3 at = flown.get(index).at();
            if (k.age() > 0 && at.y() <= spec.floorY() + 1.0E-3D) {
                continue;
            }
            k.mesh(slot + index, WorldMeshes.sphere(texture, at, radius, 6, 0.0D, 1.0D).tint(tint).alpha(alpha));
        }
    }

    /** Strength {@code t} ticks into a beat that rises over {@code in}, holds {@code hold} and falls over {@code out}. */
    static double pulse(int t, int in, int hold, int out) {
        if (t < 0 || t >= in + hold + out) {
            return 0.0D;
        }
        if (t < in) {
            return (t + 1.0D) / Math.max(1, in);
        }
        if (t < in + hold) {
            return 1.0D;
        }
        return (in + hold + out - t) / (double) Math.max(1, out);
    }

    /** {@code from} moved {@code share} of the way to {@code to}, channel by channel. */
    static int mix(int from, int to, double share) {
        double s = Math.max(0.0D, Math.min(1.0D, share));
        int red = (int) Math.round(((from >> 16) & 0xFF) + ((((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * s));
        int green = (int) Math.round(((from >> 8) & 0xFF) + ((((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * s));
        int blue = (int) Math.round((from & 0xFF) + (((to & 0xFF) - (from & 0xFF)) * s));
        return (red << 16) | (green << 8) | blue;
    }

    /** The floor under {@code at}, or {@code fallback} lifted to the ground's height when none is in reach. */
    static Vec3 floor(CueKit k, Vec3 at, Vec3 fallback) {
        Vec3 found = k.groundAt(at);
        return found != null ? found : new Vec3(at.x(), fallback.y(), at.z());
    }
}
