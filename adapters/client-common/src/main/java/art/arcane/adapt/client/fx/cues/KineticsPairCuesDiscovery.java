package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Kinetics pair cues of the Discovery mutation: Sounding Slam, Studied Strike and Long Haul. */
final class KineticsPairCuesDiscovery {
    static final int SLAM_TICKS = 20;
    static final int STRIKE_TICKS = 8;
    static final int HAUL_TICKS = 12;
    /** The farthest the slam's ground ring is drawn; the scan itself reaches much farther. */
    static final double SLAM_RING_MAX = 12.0D;
    private static final int SLAM_ROLL = 14;
    private static final int SLAM_FADE = 6;
    private static final double CROSS_HALF = 0.22D;
    /** Speed share above which the wind starts to rush past. */
    private static final double WIND_FROM = 0.5D;

    private KineticsPairCuesDiscovery() {
    }

    static void register(CueSet cues) {
        cues.cue("sounding_slam", SLAM_TICKS, KineticsPairCuesDiscovery::soundingSlam);
        cues.cue("studied_strike", STRIKE_TICKS, KineticsPairCuesDiscovery::studiedStrike);
        cues.cue("long_haul", HAUL_TICKS, KineticsPairCuesDiscovery::longHaul);
    }

    /**
     * Sounding Slam, on the ground under the slam: a white ring of kicked-up dust rolls out along the ground over 14
     * ticks with a brass echo ring a tick behind it, both fading over 6 more; a deep note block bass on impact and the
     * sculk click every 4 ticks as the echo runs. The outlines themselves are private marks the server sends.
     */
    static void soundingSlam(CueKit k) {
        double radius = Math.min(SLAM_RING_MAX, Math.max(2.0D, k.number("radius", 32.0D) * 0.25D));
        Vec3 floor = k.ground().add(0.0D, 0.05D, 0.0D);
        Looks.wave(k, 0, floor, 0.4D, radius, 0, SLAM_ROLL, SLAM_FADE, SkillMaterial.KINETICS_AIR.packed());
        Looks.wave(k, 1, floor, 0.3D, radius * 0.9D, 1, SLAM_ROLL + 1, SLAM_FADE, SkillMaterial.DISCOVERY_BRASS.packed());
        if (k.age() <= SLAM_ROLL && k.every(2)) {
            double reach = 0.4D + (radius - 0.4D) * Math.min(1.0D, (k.age() + 1.0D) / SLAM_ROLL);
            k.ring(k.dust(SkillMaterial.KINETICS_AIR, 0.9F), floor, reach, k.count(16, 1.0D), 0.02D, 0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bass", 1.0D, 0.5D);
        }
        if (k.every(4) && k.age() <= SLAM_ROLL) {
            k.sound("minecraft:block.sculk_sensor.clicking", 0.5D, 0.7D + 0.05D * k.age());
        }
    }

    /**
     * Studied Strike, at the struck creature's chest: a small Discovery glint crosshair opens on the weak point, facing
     * the striker, and closes over 8 ticks; a book page turn on the hit.
     */
    static void studiedStrike(CueKit k) {
        Vec3 facing = k.vector("direction", k.heading());
        Vec3 normal = facing.lengthSquared() > 1.0E-6D ? facing.normalize() : Vec3.UP;
        Vec3 across = CueKit.side(normal);
        Vec3 up = normal.cross(across).normalize();
        double open = CROSS_HALF * Math.min(1.0D, (k.age() + 1.0D) / 2.0D) * k.envelope(1, 5);
        Vec3 center = k.anchor().subtract(normal.multiply(0.3D));
        CueKit.Brush glint = k.dust(SkillMaterial.DISCOVERY_GLINT, 0.4F);
        if (k.every(2)) {
            k.line(glint, center.subtract(across.multiply(open)), center.add(across.multiply(open)), 5, Vec3.ZERO);
            k.line(glint, center.subtract(up.multiply(open)), center.add(up.multiply(open)), 5, Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.8D, 1.2D);
        }
    }

    /**
     * Long Haul, on the skater each pulse: chips of the real ground kick off the heels and settle behind, more of them
     * and flung farther back as the speed share builds; above half speed the elytra wind rushes louder and higher.
     */
    static void longHaul(CueKit k) {
        double share = Math.max(0.0D, Math.min(1.0D, k.number("share", 0.0D)));
        Vec3 travel = KineticsGround.level(k.vector("direction", null), k.heading());
        Vec3 floor = k.ground();
        Vec3 heels = floor.subtract(travel.multiply(0.25D)).add(0.0D, 0.04D, 0.0D);
        TradeArt.Chips chips = haulChips(floor.y(), share);
        Vec3 kick = travel.multiply(-(0.08D + 0.12D * share)).add(0.0D, 0.12D, 0.0D);
        TradeArt.chipsOut(k, 0, heels, kick, k.id("block", Id.minecraft("grass_block")), chips, k.age(), HAUL_TICKS);
        if (share > WIND_FROM) {
            double rush = (share - WIND_FROM) / (1.0D - WIND_FROM);
            k.loop("minecraft:item.elytra.flying", 0.08D + 0.25D * rush, 0.8D + 0.4D * rush);
        }
    }

    /** Three to seven small chips, by speed share, that fall and rest on the floor at {@code floorY}. */
    static TradeArt.Chips haulChips(double floorY, double share) {
        int count = 3 + (int) Math.round(4.0D * share);
        return TradeArt.Chips.thrown(count, 0.144D + 0.1D * share).spread(25.0D).size(0.06D, 0.08D).gravity(0.04D)
                .floor(floorY).bounce(0.25D);
    }
}
