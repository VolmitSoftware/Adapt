package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Chronos leads with Golemancy: Clockwork Guard's stop and Golem Hourglass. */
final class ChronosGolemPairCues {
    static final int GUARD_TICKS = 20;
    static final int HOURGLASS_TICKS = 40;
    static final int REVIVE_TICKS = 30;
    private static final double SHIMMER = 0.45D;
    private static final double BOB = 0.06D;
    private static final int RING_POINTS = 10;

    private ChronosGolemPairCues() {
    }

    static void register(CueSet cues) {
        cues.timed("clockwork_guard", GUARD_TICKS, ChronosGolemPairCues::clockworkGuard);
        cues.timed("golem_hourglass", HOURGLASS_TICKS, ChronosGolemPairCues::golemHourglass);
        cues.timed("golem_hourglass_revive", REVIVE_TICKS, ChronosGolemPairCues::golemRevive);
    }

    /**
     * Clockwork Guard: a brass clock face lies over the stopped mob's head with its hands ticking, fading in and out
     * for as long as the mob is held, and one quiet anvil strike marks the stop.
     */
    static void clockworkGuard(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.9D));
        double width = Math.max(0.3D, k.number("width", 0.6D));
        double radius = Math.max(0.3D, Math.min(0.9D, 0.55D * width + 0.1D));
        Vec3 face = k.anchor().add(0.0D, height + 0.3D, 0.0D);
        double strength = k.envelope(3, 5) * (0.8D + 0.2D * Math.sin(k.age() * SHIMMER));
        ChronosArt.heldDial(k, 0, face, radius, strength);
        ChronosArt.hands(k, face.add(0.0D, 0.04D, 0.0D), radius * 0.8D, 2, k.age() * 18.0D);
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), face, 4, 0.2D, 0.01D);
            k.sound("minecraft:block.anvil.land", 0.12D, 1.8D);
        }
    }

    /**
     * Golem Hourglass, standing: a brass and glass hourglass floats where the golem fell, bobbing slowly, with sand in
     * the golem's frame colour running through its neck until the hour is up, and a dial laid on the ground below.
     */
    static void golemHourglass(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 2.7D));
        double width = Math.max(0.3D, k.number("width", 1.4D));
        int ticks = Math.max(1, k.integer("ticks", HOURGLASS_TICKS));
        Rgb tint = tint(k);
        double half = 0.2D * height;
        double bulb = Math.min(0.15D * height, 0.35D * width);
        Vec3 center = k.anchor().add(0.0D, 0.5D * height + BOB * Math.sin(k.age() * 0.1D), 0.0D);
        k.mesh(0, ChronosArt.hourglassMesh(center, Vec3.UP, half, bulb).alpha(0.85D));
        double left = Math.max(0.0D, 1.0D - k.age() / (double) ticks);
        if (k.every(3)) {
            k.point(k.dust(tint, 0.6F), center, new Vec3(0.0D, -0.05D, 0.0D));
            k.scatter(k.dust(tint, 0.5F), center.add(0.0D, -0.6D * half * (1.0D - left), 0.0D), 1, 0.4D * bulb, 0.0D);
        }
        ChronosArt.heldDial(k, 1, k.ground(), Math.max(0.5D, 0.5D * width), 0.5D * k.envelope(6, 0));
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.5D, 0.8D);
        }
    }

    /**
     * Golem Hourglass, revived: sand runs upward and the golem is rebuilt from the feet up in a rising ring of its frame
     * colour, a dial closing on the ground; a repair clank opens it and a bell closes it.
     */
    static void golemRevive(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 2.7D));
        double width = Math.max(0.3D, k.number("width", 1.4D));
        Rgb tint = tint(k);
        Vec3 feet = k.anchor();
        double reach = height * Math.min(1.0D, k.progress());
        if (k.at(0)) {
            ChronosArt.closing(k, k.ground(), Math.max(0.6D, 0.9D * width), RING_POINTS, 0.04D);
            k.sound("minecraft:entity.iron_golem.repair", 0.8D, 1.0D);
        }
        k.ring(k.dust(tint, 0.8F), feet.add(0.0D, reach, 0.0D), 0.5D * width, RING_POINTS, 0.0D, 0.0D);
        k.scatter(k.brush(ChronosArt.SAND), feet.add(0.0D, 0.5D * reach, 0.0D), k.count(2), 0.4D * width, 0.0D);
        k.point(k.brush(ChronosArt.SAND), feet.add(0.0D, 0.3D * height, 0.0D), new Vec3(0.0D, 0.12D, 0.0D));
        if (k.at(REVIVE_TICKS - 6)) {
            k.sound("minecraft:block.bell.use", 0.6D, 1.0D);
        }
    }

    private static Rgb tint(CueKit k) {
        return Rgb.of(k.integer("tint", SkillMaterial.GOLEMANCY_IRON.packed()) & 0xFFFFFF);
    }
}
