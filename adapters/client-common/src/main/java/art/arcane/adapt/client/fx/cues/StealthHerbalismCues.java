package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Stealth leading Herbalism: Stealth's smoke carries the action, Herbalism's leaf carries the result. Tall Grass parts
 * and sprouts blades at the feet, Greenstep bursts leaves at both ends of the step and leaves the grass swaying where
 * it lands, Reaping sweeps a pale crescent of chaff and puffs cut growth off every creature it takes.
 */
final class StealthHerbalismCues {
    static final int SPROUT_TICKS = 8;
    static final int STEP_TICKS = 10;
    static final int REAP_TICKS = 12;
    private static final int LEAF = SkillMaterial.HERBALISM_LEAF.packed();
    private static final int CHAFF = StealthArt.mix(SkillMaterial.HERBALISM_POLLEN.packed(), 0xFFFFFF, 0.4D);
    private static final Id LEAVES = Id.minecraft("oak_leaves");
    private static final Id MOSS = Id.minecraft("moss_block");
    private static final Id SHORT = Id.minecraft("short_grass");
    private static final Id TALL = Id.minecraft("tall_grass");
    private static final double SHORT_BLADE = 0.55D;
    private static final double TALL_BLADE = 0.95D;
    private static final int PHASE_ARRIVE = 1;
    private static final int SPROUT_GROW_TICKS = 6;
    private static final int STEP_GROW_TICKS = 5;
    private static final int CRESCENT_TICKS = 4;
    private static final double STEP_RADIUS = 1.4D;
    private static final double CRESCENT_RADIUS = 1.5D;
    private static final double CRESCENT_SWEEP = 200.0D;

    private StealthHerbalismCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tall_grass", SPROUT_TICKS, StealthHerbalismCues::tallGrass);
        cues.cue("greenstep", STEP_TICKS, StealthHerbalismCues::greenstep);
        cues.cue("reaping", REAP_TICKS, StealthHerbalismCues::reaping);
    }

    /**
     * Tall Grass: a step through cover bends two blades away from the walker; a sprout raises three blades from the
     * ground over six ticks with a green glint.
     */
    static void tallGrass(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        if (k.flag("sprout")) {
            double grown = Shells.ease(Math.min(1.0D, (age + 1.0D) / SPROUT_GROW_TICKS));
            double alpha = 0.85D * k.envelope(2, 4);
            double length = TALL.equals(k.id("plant", SHORT)) ? TALL_BLADE : SHORT_BLADE;
            for (int blade = 0; blade < 3; blade++) {
                double angle = blade * 120.0D + 20.0D;
                Vec3 out = HerbalismArt.round(angle);
                Vec3 axis = Vec3.UP.add(out.multiply(0.25D)).normalize();
                k.mesh(blade, HerbalismArt.leaf(at.add(out.multiply(0.1D)), axis, HerbalismArt.round(angle + 90.0D),
                        length * grown, LEAF, alpha));
            }
            if (k.at(0)) {
                k.scatter(k.brush("minecraft:happy_villager"), at.add(0.0D, 0.2D, 0.0D), 3, 0.25D, 0.0D);
                k.sound(Id.minecraft("block.grass.place"), at, 0.3D, 1.2D);
            }
            return;
        }
        Vec3 heading = CueKit.flat(k.motion());
        Vec3 away = heading.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : heading.normalize();
        double lean = Math.sin(Math.PI * Math.min(1.0D, (age + 1.0D) / SPROUT_TICKS)) * 0.6D;
        double alpha = 0.7D * k.envelope(2, 4);
        for (int side = -1; side <= 1; side += 2) {
            Vec3 out = CueKit.side(away).multiply(side * 0.2D);
            Vec3 axis = Vec3.UP.add(CueKit.side(away).multiply(side * lean)).normalize();
            k.mesh(side < 0 ? 0 : 1, HerbalismArt.leaf(at.add(out), axis, away, 0.45D, LEAF, alpha));
        }
    }

    /**
     * Greenstep. Leaving: a smoke ring opens at the body and leaves burst out of it. Arriving: a ring of leaf opens in
     * the same five ticks and four blades stand round the feet, swaying as they settle.
     */
    static void greenstep(CueKit k) {
        Vec3 at = k.anchor();
        boolean arriving = k.integer("phase", 0) == PHASE_ARRIVE;
        int age = k.age();
        double reach = STEP_RADIUS * Shells.ease(Math.min(1.0D, (age + 1.0D) / STEP_GROW_TICKS));
        double alpha = 0.7D * k.envelope(3, 5);
        double spin = age * 60.0D;
        int main = arriving ? LEAF : StealthArt.SMOKE;
        int edge = arriving ? StealthArt.SMOKE_DARK : LEAF;
        StealthArt.curl(k, 0, at.add(0.0D, -0.3D, 0.0D), reach, spin, 360.0D, 0.18D, main, alpha);
        StealthArt.curl(k, 1, at.add(0.0D, -0.3D, 0.0D), reach * 0.85D, -spin, 300.0D, 0.08D, edge, 0.5D * alpha);
        Vec3 floor = k.groundAt(at);
        double floorY = floor == null ? at.y() - 1.0D : floor.y();
        StealthArt.pieces(k, 2, at, Vec3.UP, LEAVES, 6, 0.09D, 0.07D, floorY, age, STEP_TICKS);
        if (arriving) {
            double sway = Math.sin(age * 0.9D) * 0.25D * (1.0D - age / (double) STEP_TICKS);
            for (int blade = 0; blade < 4; blade++) {
                double angle = blade * 90.0D + 45.0D;
                Vec3 out = HerbalismArt.round(angle);
                Vec3 axis = Vec3.UP.add(out.multiply(0.2D + sway)).normalize();
                k.mesh(8 + blade, HerbalismArt.leaf(new Vec3(at.x(), floorY, at.z()).add(out.multiply(0.5D)), axis,
                        HerbalismArt.round(angle + 90.0D), 0.7D, LEAF, alpha));
            }
        }
        if (k.at(0)) {
            k.sound(Id.minecraft(arriving ? "block.azalea_leaves.place" : "block.azalea_leaves.break"), at, 0.6D,
                    arriving ? 1.1D : 0.9D);
        }
    }

    /**
     * Reaping: on the struck creature a pale crescent of chaff sweeps round from the swing in four ticks; on every
     * creature taken, a puff of cut growth flies off.
     */
    static void reaping(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        Vec3 floor = k.groundAt(at);
        double floorY = floor == null ? at.y() - 1.0D : floor.y();
        StealthArt.pieces(k, 4, at, Vec3.UP, MOSS, 4, 0.06D, 0.05D, floorY, age, REAP_TICKS);
        if (!k.flag("primary")) {
            return;
        }
        Vec3 from = k.vector("from", at.add(0.0D, 0.0D, -2.0D));
        Vec3 toward = CueKit.flat(at.subtract(from));
        Vec3 way = toward.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : toward.normalize();
        double heading = Math.toDegrees(Math.atan2(way.z(), way.x()));
        double swept = CRESCENT_SWEEP * Shells.ease(Math.min(1.0D, (age + 1.0D) / CRESCENT_TICKS));
        double alpha = 0.75D * k.envelope(2, 6);
        StealthArt.curl(k, 0, from.add(0.0D, -0.2D, 0.0D), CRESCENT_RADIUS, heading - CRESCENT_SWEEP / 2.0D, swept,
                0.16D, CHAFF, alpha);
        StealthArt.curl(k, 1, from.add(0.0D, -0.2D, 0.0D), CRESCENT_RADIUS * 0.9D, heading - CRESCENT_SWEEP / 2.0D,
                swept * 0.8D, 0.06D, StealthArt.SMOKE_DARK, 0.5D * alpha);
        if (k.at(0)) {
            k.sound(Id.minecraft("entity.player.attack.sweep"), at, 0.6D, 0.9D);
            k.sound(Id.minecraft("block.grass.break"), at, 0.7D, 0.8D);
        }
    }
}
