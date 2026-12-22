package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Nether leading Axes: Brand Cleave's soul flame sweep, Hellfire Axe's burning ground and Splitting Heat's ember fan. */
final class NetherPairCuesC {
    static final int SWEEP_TICKS = 8;
    static final int SEARED_TICKS = 10;
    static final int FIELD_TICKS = 100;
    static final int FAN_TICKS = 10;
    private static final double WAIST = 0.9D;
    private static final int FIELD_OUT = 5;
    /** Each player's newest field by owner, so an older field fades out at once when a new one lands. */
    private static final Map<String, String> NEWEST_FIELD = new ConcurrentHashMap<>();
    /** The age at which a replaced field started fading, by owner and place. */
    private static final Map<String, Integer> REPLACED_AT = new ConcurrentHashMap<>();

    private NetherPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.cue("brand_cleave", SWEEP_TICKS, NetherPairCuesC::brandCleave);
        cues.timed("hellfire_axe", FIELD_TICKS, NetherPairCuesC::hellfireAxe);
        cues.cue("splitting_heat", FAN_TICKS, NetherPairCuesC::splittingHeat);
    }

    /**
     * Brand Cleave. A soul flame band trails the outer edge of the cleave's swing with low flame tongues along it; on a
     * struck creature, a small ring of soul flame at its feet and embers lifting off it.
     */
    static void brandCleave(CueKit k) {
        if (k.flag("seared")) {
            seared(k);
            return;
        }
        double reach = Math.max(2.0D, Math.min(6.0D, k.number("reach", 3.0D)));
        double span = Math.max(30.0D, Math.min(160.0D, k.number("span", 90.0D)));
        double yaw = k.number("yaw", 0.0D);
        boolean left = k.flag("left");
        Vec3 center = k.at(0.0D, WAIST, 0.0D);
        Vec3 look = AxesArt.yawLook(yaw);
        double inner = Math.max(1.0D, 0.6D * reach);
        double fade = k.firstPersonActor() ? k.nearCamera(center.add(look.multiply(inner))) : 1.0D;
        AxesArt.swingBand(k, 0, SkillMaterial.NETHER_SOUL.packed(), 0.9D * fade, center, yaw, left, inner, reach + 0.4D, span,
                0.0D, 1.0D, 1, SWEEP_TICKS - 2);
        double strength = k.envelope(2, 4) * fade;
        Vec3 side = AxesArt.mainSide(look, left);
        int hits = Math.max(1, Math.min(4, k.integer("hits", 1)));
        for (int tongue = 0; tongue < hits; tongue++) {
            double degrees = span * (tongue + 0.5D) / hits;
            Vec3 along = AxesArt.acrossCone(look, side, span, degrees);
            ElementLooks.flames(k, 2 + tongue, k.groundAt(center.add(along.multiply(reach * 0.8D))), 0.25D, 0.4D * strength,
                    strength, true);
        }
        if (k.at(1)) {
            Vec3 head = AxesArt.acrossCone(look, side, span, span);
            k.cone(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), center.add(head.multiply(reach)), head, 30.0D,
                    k.count(4), 0.03D, 0.08D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.axe.strip", 0.6D, 0.6D);
            k.sound("minecraft:entity.blaze.burn", 0.25D, 1.2D);
        }
    }

    private static void seared(CueKit k) {
        double strength = k.envelope(3, 5);
        ElementLooks.flames(k, 0, k.ground(), 0.3D, 0.35D * strength, strength, true);
        if (k.every(3) && strength > 0.2D) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame").tint(SkillMaterial.NETHER_EMBER),
                    k.at(k.gauss(0.2D), 0.7D, k.gauss(0.2D)), new Vec3(0.0D, 0.04D, 0.0D));
        }
    }

    /**
     * Hellfire Axe. A scorched ring the size of the field with soul flame tongues standing in it, ash lifting off the hot
     * ground and an occasional lava pop. A field the same player replaced fades out at once.
     */
    static void hellfireAxe(CueKit k) {
        if (k.flag("seared")) {
            seared(k);
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        double strength = k.envelope(4, FIELD_OUT) * replacedFade(k);
        if (strength <= 0.0D) {
            return;
        }
        Vec3 floor = k.ground();
        double fade = strength * k.firstPersonFade(floor);
        ElementLooks.scorch(k, 0, floor, radius, Math.min(1.2D, radius * 0.25D), fade);
        ElementLooks.flames(k, 1, floor, radius * 0.92D, 0.6D * fade, fade, true);
        ElementLooks.flames(k, 2, floor, radius * 0.45D, 0.35D * fade, fade * 0.8D, true);
        if (k.every(5)) {
            for (int mote = 0; mote < k.count(2, strength); mote++) {
                k.point(k.brush("adapt:ash_fall", "minecraft:white_ash"),
                        floor.add(k.gauss(radius * 0.4D), 0.2D, k.gauss(radius * 0.4D)), new Vec3(0.0D, 0.06D, 0.0D));
            }
        }
        if (k.every(20) && strength > 0.5D) {
            k.point(k.brush("minecraft:lava"), floor.add(k.gauss(radius * 0.35D), 0.1D, k.gauss(radius * 0.35D)), Vec3.ZERO);
            k.sound("minecraft:block.lava.pop", 0.3D, 1.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.ambient", 0.6D, 0.8D);
        }
    }

    /** 1 while this field is its owner's newest, then falling to 0 over the fade-out ticks after a newer one landed. */
    private static double replacedFade(CueKit k) {
        String owner = k.args().text("owner", "");
        if (owner.isEmpty()) {
            return 1.0D;
        }
        Vec3 at = k.anchor();
        String field = owner + '@' + Math.round(at.x() * 4.0D) + ',' + Math.round(at.y() * 4.0D) + ',' + Math.round(at.z() * 4.0D);
        if (k.age() >= k.lifetime() - 1) {
            NEWEST_FIELD.remove(owner, field);
            REPLACED_AT.remove(field);
            return 0.0D;
        }
        if (k.at(0)) {
            NEWEST_FIELD.put(owner, field);
            REPLACED_AT.remove(field);
            return 1.0D;
        }
        String newest = NEWEST_FIELD.get(owner);
        if (newest == null || newest.equals(field)) {
            return 1.0D;
        }
        int since = k.age() - REPLACED_AT.computeIfAbsent(field, (String id) -> k.age());
        return Math.max(0.0D, 1.0D - (since + 1.0D) / FIELD_OUT);
    }

    /**
     * Splitting Heat. A steel chop band cuts the shot where it was caught, then ember streaks fan out ahead across the
     * cone and burn out, with flame and smoke thrown along them.
     */
    static void splittingHeat(CueKit k) {
        Vec3 direction = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 facing = direction.lengthSquared() > 1.0E-6D ? direction.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double range = Math.max(1.0D, k.number("range", 6.0D));
        double arc = Math.max(10.0D, Math.min(180.0D, k.number("arc", 90.0D)));
        int hits = Math.max(0, k.integer("hits", 0));
        Vec3 cut = k.anchor();
        if (k.age() <= 3) {
            double band = k.age() < 2 ? 1.0D : (4.0D - k.age()) / 2.5D;
            double sweep = Math.toRadians(100.0D) * ((k.age() + 1.0D) / 4.0D - 0.5D);
            ElementLooks.slash(k, 0, cut, Vec3.UP, facing, 0.9D, 0.2D, sweep, band, SkillMaterial.AXES_STEEL.packed());
        }
        double run = Shells.ease((k.age() + 1.0D) / 5.0D);
        double fade = k.envelope(1, 5);
        int streaks = 5;
        for (int streak = 0; streak < streaks; streak++) {
            Vec3 ray = CueKit.turn(facing, -arc / 2.0D + arc * streak / (streaks - 1.0D));
            Vec3 tip = cut.add(ray.multiply(range * run));
            Looks.tether(k, 1 + streak, cut.add(ray.multiply(range * run * 0.4D)), tip, 0.07D, fade * k.firstPersonFade(tip),
                    SkillMaterial.NETHER_EMBER.packed());
        }
        if (k.at(0)) {
            k.cone(k.brush("adapt:ember", "minecraft:flame"), cut, facing, arc / 2.0D, k.count(8 + 2 * Math.min(4, hits)), 0.25D,
                    0.5D);
            k.scatter(k.brush("adapt:ash_fall", "minecraft:smoke"), cut, k.count(4), 0.3D, 0.03D);
            k.sound("minecraft:item.axe.strip", 0.8D, 0.8D);
            k.sound("minecraft:entity.blaze.shoot", 0.5D, 1.1D);
        }
    }
}
