package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter leading Blocking: Cornered Quarry's shield spark, Braced Fury's guard ring, Snaring Wall's strands. */
final class HunterPairCuesD {
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int BONE = SkillMaterial.HUNTER_BONE.packed();
    static final int SPARK_TICKS = 8;
    static final double OWN_SPARK_REACH = 1.15D;
    static final int RING_TICKS = 10;
    static final int STRAND_TICKS = 16;
    static final int PLANT_TICKS = 24;
    private static final int RING_POINTS = 12;
    private static final double RING_RADIUS = 0.42D;
    /** Heights above the wall's base its two planted strands run at. */
    private static final double[] PLANT_HEIGHTS = {0.45D, 1.35D};
    /** Heights above the creature's feet its three caught strands run at. */
    private static final double[] CATCH_HEIGHTS = {0.3D, 0.9D, 1.5D};

    private HunterPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.cue("cornered_quarry", SPARK_TICKS, HunterPairCuesD::corneredQuarry);
        cues.cue("braced_fury", RING_TICKS, HunterPairCuesD::bracedFury);
        cues.cue("snaring_wall", PLANT_TICKS, HunterPairCuesD::snaringWall);
    }

    /** A small spray of steel and crit sparks off the shield's face toward the attacker; the shield's own sound is played by the block. */
    static void corneredQuarry(CueKit k) {
        Vec3 face = HunterArt.level(k.vector("direction", null), k.heading());
        if (k.at(0)) {
            boolean ownEyes = k.firstPersonActor();
            // Particles within NEAR_CAMERA of the defender's own eye are never drawn.
            Vec3 at = k.anchor().add(face.multiply(ownEyes ? OWN_SPARK_REACH : 0.3D));
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), at, ownEyes ? Vec3.UP : face, ownEyes ? 80.0D : 45.0D, 5, 0.2D, 0.4D);
            k.scatter(k.brush("minecraft:crit"), at, 3, ownEyes ? 0.05D : 0.12D, 0.04D);
        }
    }

    /** A blood-red ring blooms on the shield face toward the attacker and fades; a frenzy that took hold adds a second pulse of dust. */
    static void bracedFury(CueKit k) {
        Vec3 face = HunterArt.level(k.vector("direction", null), k.heading());
        boolean ownEyes = k.firstPersonActor();
        double radius = ownEyes ? RING_RADIUS * 0.4D : RING_RADIUS;
        Vec3 centre = ownEyes ? BlockingCues.innerRim(k) : k.anchor().add(face.multiply(0.25D));
        Vec3 side = CueKit.side(face);
        double alpha = 0.8D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), RING_TICKS - 5, RING_TICKS);
        if (alpha > 0.0D) {
            Vec3[] loop = new Vec3[RING_POINTS + 1];
            double[] widths = new double[RING_POINTS + 1];
            for (int i = 0; i <= RING_POINTS; i++) {
                double turn = Math.PI * 2.0D * i / RING_POINTS;
                loop[i] = side.multiply(Math.cos(turn) * radius).add(Vec3.UP.multiply(Math.sin(turn) * radius));
                widths[i] = ownEyes ? 0.025D : 0.04D;
            }
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, centre, loop, widths).tint(BLOOD).alpha(alpha));
        }
        // Particles within NEAR_CAMERA of the blocker's own eye are never drawn.
        if (ownEyes) {
            return;
        }
        if (k.at(0)) {
            k.disc(k.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), centre, face, RING_RADIUS, 10, 0.0D, 0.0D);
        }
        if (k.at(2) && k.flag("frenzied")) {
            k.disc(k.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), centre, face, RING_RADIUS * 1.4D, 12, 0.02D, 0.0D);
        }
    }

    /**
     * Without {@code plant}: string-pale strands draw tight from the wall at {@code from} to the creature at the anchor,
     * with the tripwire click as it is caught. With {@code plant}: two strands run along {@code width} blocks of the wall
     * on each face, at the wall's base centre, along {@code along} and out of {@code direction}.
     */
    static void snaringWall(CueKit k) {
        if (k.flag("plant")) {
            planted(k);
            return;
        }
        Vec3 to = k.anchor();
        Vec3 from = k.vector("from", to);
        double alpha = 0.75D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), STRAND_TICKS - 5, STRAND_TICKS);
        if (alpha > 0.0D) {
            for (int i = 0; i < CATCH_HEIGHTS.length; i++) {
                Vec3 start = from.add(0.0D, CATCH_HEIGHTS[i], 0.0D);
                Vec3 end = to.add(0.0D, CATCH_HEIGHTS[i], 0.0D);
                Vec3 delta = end.subtract(start);
                Vec3[] path = {Vec3.ZERO, delta.multiply(0.5D).add(0.0D, -0.08D, 0.0D), delta};
                k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, start, path, new double[]{0.025D, 0.025D, 0.025D}).tint(BONE).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.HUNTER_BONE, 0.6F), to.add(0.0D, 0.9D, 0.0D), 4, 0.3D, 0.02D);
            k.sound("minecraft:block.tripwire.attach", 0.7D, 1.0D);
        }
    }

    private static void planted(CueKit k) {
        Vec3 along = HunterArt.level(k.vector("along", null), CueKit.side(k.heading()));
        Vec3 out = HunterArt.level(k.vector("direction", null), k.heading());
        double width = Math.max(1.0D, k.number("width", 5.0D));
        Vec3 base = k.anchor();
        double alpha = 0.6D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * HunterArt.fadeAfter(k.age(), PLANT_TICKS - 8, PLANT_TICKS);
        if (alpha > 0.0D) {
            int slot = 0;
            for (double face : new double[]{0.6D, -0.6D}) {
                for (double height : PLANT_HEIGHTS) {
                    Vec3 start = base.add(out.multiply(face)).add(along.multiply(-width * 0.5D)).add(0.0D, height, 0.0D);
                    Vec3[] path = {Vec3.ZERO, along.multiply(width * 0.5D), along.multiply(width)};
                    k.mesh(slot++, WorldMeshes.ribbon(MeshArt.BAND, start, path, new double[]{0.025D, 0.025D, 0.025D}).tint(BONE).alpha(alpha));
                }
            }
        }
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.HUNTER_BONE, 0.6F), base.add(0.0D, 0.9D, 0.0D), 6, width * 0.35D, 0.01D);
        }
    }
}
