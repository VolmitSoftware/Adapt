package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Shapes the axe draws: its swing band, the bark splinters it throws and flakes of the struck creature's own armour. */
final class AxesArt {
    static final int BARK = SkillMaterial.AXES_BARK.packed();
    static final int STEEL = SkillMaterial.AXES_STEEL.packed();
    static final int AMBER = SkillMaterial.AXES_AMBER.packed();
    static final int MAX_FLAKES = 6;
    static final int HIDE = 0x7A7A70;
    /** How high up the body a flake leaves, as a share of its height, and how far it sits toward the striker. */
    static final double STRUCK_HEIGHT = 0.6D;
    static final double STRUCK_REACH = 0.3D;
    /** Most a swing band rises or drops from one end of its cone to the other, in blocks. */
    static final double BAND_RISE = 0.4D;
    private static final double MAX_LEAN = 8.0D;
    /** Share of a swing's window over which its head crosses the cone. */
    private static final double GROW_SHARE = 0.6D;
    private static final double GROW_FROM = 0.35D;
    private static final int FADE_FROM = 8;
    private static final int GONE_AT = 14;
    private static final double FLAKE = 0.125D;
    private static final double FLAKE_DEPTH = 0.0625D;
    private static final double FLING = 0.16D;
    private static final double LIFT = 0.05D;
    private static final double CONE = 50.0D;
    private static final double BOUNCE = 0.3D;
    private static final double GROUNDED = 0.01D;
    private static final Vec3 SPLINTER = new Vec3(0.125D, 0.0625D, 0.25D);

    private AxesArt() {
    }

    /** The level look of Minecraft yaw {@code degrees}. */
    static Vec3 yawLook(double degrees) {
        double radians = Math.toRadians(degrees);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    /** Level unit vector toward the main hand of someone looking along {@code look}; mirrored for a left main arm. */
    static Vec3 mainSide(Vec3 look, boolean leftHanded) {
        Vec3 side = CueKit.side(look);
        return leftHanded ? side.multiply(-1.0D) : side;
    }

    /** Degrees a swing band's axis leans toward the main hand so the band rises {@link #BAND_RISE} across its cone. */
    static double swingLean(double outer, double span) {
        double reach = Math.max(0.1D, outer * Math.sin(Math.toRadians(Math.min(90.0D, span / 2.0D))));
        return Math.min(MAX_LEAN, Math.toDegrees(Math.atan(BAND_RISE / 2.0D / reach)));
    }

    /** The direction {@code degrees} round from the main-hand end of a cone of {@code span} centred on {@code look}. */
    static Vec3 acrossCone(Vec3 look, Vec3 mainSide, double span, double degrees) {
        double off = Math.toRadians(degrees - span / 2.0D);
        return look.multiply(Math.cos(off)).subtract(mainSide.multiply(Math.sin(off)));
    }

    /**
     * One swing band of {@code span} degrees centred on {@code lookYaw}, round {@code center} from {@code inner} to
     * {@code outer}. Its trailing end stays on the main-hand side and its head crosses to the off-hand side over the first
     * 60 percent of ticks {@code start} to {@code start + length - 1}; {@code from} and {@code to} keep only that share
     * of the cone, counted from the main-hand end. Alpha flares over the window.
     */
    static void swingBand(CueKit k, int slot, int tint, double alpha, Vec3 center, double lookYaw, boolean leftHanded,
                          double inner, double outer, double span, double from, double to, int start, int length) {
        double share = GearMeshes.window(k, start, length);
        if (share < 0.0D || alpha <= 0.0D) {
            return;
        }
        Vec3 look = yawLook(lookYaw);
        Vec3 main = mainSide(look, leftHanded);
        double lean = Math.toRadians(swingLean(outer, span));
        Vec3 axis = Vec3.UP.multiply(Math.cos(lean)).add(main.multiply(Math.sin(lean)));
        double grown = span * Math.min(1.0D, GROW_FROM + (1.0D - GROW_FROM) * share / GROW_SHARE);
        double first = span * Math.max(0.0D, from);
        double last = Math.min(grown, span * Math.min(1.0D, to));
        if (last - first < 1.0D) {
            return;
        }
        double base = GearMeshes.angle(axis, acrossCone(look, main, span, 0.0D));
        double toward = GearMeshes.angle(axis, acrossCone(look, main, span, Math.min(30.0D, span / 2.0D)));
        double sign = Math.sin(toward - base) >= 0.0D ? 1.0D : -1.0D;
        double length2 = Math.toRadians(last - first);
        double turn = sign > 0.0D ? base + Math.toRadians(first) : base - Math.toRadians(last);
        boolean headAtEnd = sign > 0.0D;
        k.mesh(slot, WorldMeshes.disc(GearMeshes.SLASH, center, inner, outer).axis(axis).sweep(0.0D, length2).turn(turn)
                .segments(18).ends(headAtEnd ? 0.36D : 0.06D, headAtEnd ? 0.06D : 0.36D).tint(tint)
                .alpha(alpha * GearMeshes.flare(share)));
    }

    /**
     * {@code count} bark splinters thrown from {@code at} along {@code normal} on tick {@code start}; they fall, rest on
     * the ground under the anchor and fade over ticks {@code fadeFrom} to {@code goneAt}. Slots {@code slot} onward.
     */
    static void splinters(CueKit k, int slot, Vec3 at, Vec3 normal, int count, int colour, double speed, int start,
                          int fadeFrom, int goneAt) {
        pieces(k, slot, at, normal, count, FxPiece.SHARD, SPLINTER, colour, speed, LIFT, 40.0D, start, fadeFrom, goneAt, 1.0D);
    }

    /**
     * {@code count} pieces of {@code piece} at {@code scale} thrown from {@code at} within {@code spread} degrees of
     * {@code normal} on tick {@code start}, falling, bouncing once and lying flat on the ground under the anchor, then
     * fading over ticks {@code fadeFrom} to {@code goneAt}. Alpha is scaled by {@code strength}.
     */
    static void pieces(CueKit k, int slot, Vec3 at, @Nullable Vec3 normal, int count, FxPiece piece, Vec3 scale, int colour,
                       double speed, double lift, double spread, int start, int fadeFrom, int goneAt, double strength) {
        int age = k.age() - start;
        if (count <= 0 || age < 0 || k.age() >= goneAt || strength <= 0.0D) {
            return;
        }
        double floor = k.ground().y();
        TradeArt.Chips spec = TradeArt.Chips.thrown(count, speed).spread(spread).rise(lift).floor(floor).bounce(BOUNCE);
        List<TradeArt.Chip> flown = TradeArt.flight(spec, at, normal, age, goneAt - start + 1);
        double alpha = strength * (k.age() < fadeFrom ? 1.0D : (goneAt - k.age()) / (double) Math.max(1, goneAt - fadeFrom));
        for (int index = 0; index < flown.size(); index++) {
            TradeArt.Chip chip = flown.get(index);
            Quat turn = chip.at().y() <= floor + GROUNDED ? lying(chip.spin())
                    : Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) chip.spin());
            k.mesh(slot + index, WorldMeshes.piece(chip.at(), piece, new Transform(Vec3.ZERO, turn, scale, Quat.IDENTITY))
                    .tint(colour).alpha(alpha));
        }
    }

    /**
     * A flat strip {@code length} along {@code along} and {@code width} along {@code across}, centred on {@code at}, in
     * {@code tint}.
     */
    static void strip(CueKit k, int slot, Vec3 at, Vec3 along, Vec3 across, double length, double width, int tint,
                      double alpha) {
        if (length < 0.005D || alpha <= 0.0D) {
            return;
        }
        Vec3 axis = GearMeshes.unit(along, Vec3.UP);
        double half = width * 0.5D;
        k.mesh(slot, WorldMeshes.card(MeshArt.BAND, at.subtract(axis.multiply(length * 0.5D)), new double[]{half, half},
                new double[]{length, 0.0D}).axis(axis).across(across).tint(tint).alpha(alpha));
    }

    /**
     * {@code 2 + min(gained, 4)} plate flakes in {@code armor}'s colour leave {@code at} on the side facing
     * {@code from}, fly sideways and a little up, bounce once on the ground and rest, fading over ticks 8 to 14. They
     * fill surfaces {@code slot} to {@code slot + 5}; draw nothing for {@code gained} 0.
     */
    static void armorFlakes(CueKit k, int slot, Vec3 at, @Nullable Id armor, Vec3 from, int gained) {
        Vec3 out = new Vec3(from.x() - at.x(), 0.0D, from.z() - at.z());
        Vec3 normal = out.lengthSquared() < 1.0E-6D ? k.heading().multiply(-1.0D) : out.normalize();
        pieces(k, slot, at, normal, flakeCount(gained), FxPiece.PLATE, new Vec3(FLAKE, FLAKE, FLAKE_DEPTH), flakeColour(armor),
                FLING, LIFT, CONE, 0, FADE_FROM, GONE_AT, 1.0D);
    }

    /** A piece on the ground lies flat, its thin side up, turned {@code yaw} about the vertical. */
    private static Quat lying(double yaw) {
        double half = yaw / 2.0D;
        double tilt = Math.PI / 4.0D;
        return new Quat((float) (Math.cos(half) * Math.sin(tilt)), (float) (Math.sin(half) * Math.cos(tilt)),
                (float) (-Math.sin(half) * Math.sin(tilt)), (float) (Math.cos(half) * Math.cos(tilt)));
    }

    /** Where flakes leave a body standing at {@code feet}, {@code height} tall, struck from {@code from}. */
    static Vec3 struckPoint(Vec3 feet, double height, Vec3 from) {
        Vec3 out = new Vec3(from.x() - feet.x(), 0.0D, from.z() - feet.z());
        Vec3 toward = out.lengthSquared() < 1.0E-6D ? Vec3.ZERO : out.normalize().multiply(STRUCK_REACH);
        return feet.add(toward).add(0.0D, height * STRUCK_HEIGHT, 0.0D);
    }

    static int flakeCount(int gained) {
        return gained <= 0 ? 0 : Math.min(MAX_FLAKES, 2 + gained);
    }

    /** Whether {@code armor} is a metal or gem piece, which clinks when it flakes; leather, turtle and hide do not. */
    static boolean metal(@Nullable Id armor) {
        if (armor == null) {
            return false;
        }
        String path = armor.path();
        return path.startsWith("iron_") || path.startsWith("chainmail_") || path.startsWith("golden_")
                || path.startsWith("diamond_") || path.startsWith("netherite_") || path.startsWith("copper_");
    }

    /** The colour of a flake of {@code armor}, by its material; hide grey for none or an unknown piece. */
    static int flakeColour(@Nullable Id armor) {
        if (armor == null) {
            return HIDE;
        }
        String path = armor.path();
        if (path.startsWith("iron_")) {
            return 0xC8CCD0;
        }
        if (path.startsWith("chainmail_")) {
            return 0x9A9EA4;
        }
        if (path.startsWith("golden_")) {
            return 0xE8C04A;
        }
        if (path.startsWith("diamond_")) {
            return 0x5FD6D0;
        }
        if (path.startsWith("netherite_")) {
            return 0x4A4448;
        }
        if (path.startsWith("copper_")) {
            return 0xC47A48;
        }
        if (path.startsWith("leather_")) {
            return 0x8A6A4A;
        }
        if (path.startsWith("turtle_")) {
            return 0x4A8A4A;
        }
        return HIDE;
    }

    /** The flake burst and its clink for one hit that added {@code gained} stacks, read from the shred cue's args. */
    static void shred(CueKit k, int slot) {
        Vec3 from = k.vector("from", k.anchor().add(k.heading()));
        Id armor = k.id("armor", null);
        int gained = k.integer("gained", 1);
        if (gained <= 0) {
            return;
        }
        Vec3 at = k.anchor();
        armorFlakes(k, slot, at, armor, from, gained);
        if (k.at(0)) {
            Vec3 out = GearMeshes.unit(CueKit.flat(from.subtract(at)), k.heading().multiply(-1.0D));
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), at, out, 50.0D, 3, 0.1D, 0.2D);
            if (k.flag("sound")) {
                if (metal(armor)) {
                    k.sound("minecraft:block.chain.break", 0.4D, 0.9D);
                } else {
                    k.sound("minecraft:item.axe.strip", 0.4D, 1.2D);
                }
            }
        }
    }
}
