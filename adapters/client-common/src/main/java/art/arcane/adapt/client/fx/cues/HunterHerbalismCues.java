package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Hunter leading Herbalism: Swarm Call's pollen streams from the plant to the attacker, Bramble Ground's roots curling
 * up a creature's legs, and Hunter's Larder's heart on a healing bite. Leaf, root and pollen are the partner's
 * material, blood the hunter's accent.
 */
final class HunterHerbalismCues {
    private static final int LEAF = SkillMaterial.HERBALISM_LEAF.packed();
    private static final int ROOT = SkillMaterial.HERBALISM_ROOT.packed();
    private static final int POLLEN = SkillMaterial.HERBALISM_POLLEN.packed();
    private static final Id GRASS = Id.minecraft("grass_block");
    static final int SWARM_TICKS = 14;
    static final int BITE_TICKS = 10;
    static final int ROOT_FALLBACK_TICKS = 30;
    private static final int STREAMS = 3;
    private static final int STREAM_POINTS = 5;
    private static final int STREAM_REACH_TICKS = 8;
    private static final int ROOTS = 6;
    private static final int ROOT_RISE_TICKS = 4;
    private static final int ROOT_SINK_TICKS = 5;
    private static final double ROOT_RING = 0.5D;
    private static final double ROOT_HEIGHT = 0.9D;
    private static final double ARCH = 0.6D;

    private HunterHerbalismCues() {
    }

    static void register(CueSet cues) {
        cues.cue("swarm_call", SWARM_TICKS, HunterHerbalismCues::swarmCall);
        cues.timed("bramble_ground", ROOT_FALLBACK_TICKS, HunterHerbalismCues::brambleGround);
        cues.cue("hunters_larder", BITE_TICKS, HunterHerbalismCues::huntersLarder);
    }

    private static double in(int age, int ticks) {
        return Math.min(1.0D, (age + 1.0D) / ticks);
    }

    /** A ring of leaf opens on the plant while pollen streams arch from it to the attacker. */
    static void swarmCall(CueKit k) {
        Vec3 plant = k.anchor();
        Vec3 to = k.vector("to", plant.add(0.0D, 1.0D, 1.0D)).subtract(plant);
        int bees = Math.max(1, Math.min(STREAMS, k.integer("bees", STREAMS)));
        double alpha = 0.7D * in(k.age(), 3) * HunterArt.fadeAfter(k.age(), 8, SWARM_TICKS);
        if (alpha > 0.0D) {
            double grow = Shells.ease(in(k.age(), 6));
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, plant, 0.2D + 0.5D * grow, -0.05D, 0.1D).tint(LEAF).alpha(alpha * 0.7D));
            double reach = Shells.ease(in(k.age(), STREAM_REACH_TICKS));
            Vec3 side = to.cross(Vec3.UP);
            Vec3 across = side.lengthSquared() < 1.0E-6D ? new Vec3(1.0D, 0.0D, 0.0D) : side.normalize();
            for (int stream = 0; stream < bees; stream++) {
                double lean = (stream - (bees - 1) / 2.0D) * 0.35D;
                Vec3[] path = new Vec3[STREAM_POINTS];
                double[] widths = new double[STREAM_POINTS];
                for (int i = 0; i < STREAM_POINTS; i++) {
                    double along = reach * i / (STREAM_POINTS - 1.0D);
                    double lift = Math.sin(Math.PI * along) * ARCH;
                    path[i] = to.multiply(along).add(across.multiply(lean * Math.sin(Math.PI * along))).add(0.0D, lift, 0.0D);
                    widths[i] = 0.05D * (1.0D - 0.6D * i / (STREAM_POINTS - 1.0D));
                }
                k.mesh(1 + stream, WorldMeshes.ribbon(MeshArt.BAND, plant, path, widths).tint(POLLEN).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.scatter(k.brush("adapt:pollen", "minecraft:angry_villager").tint(SkillMaterial.HERBALISM_POLLEN), plant.add(0.0D, 0.5D, 0.0D), 6, 0.3D, 0.05D);
            k.sound("minecraft:entity.bee.loop_aggressive", 0.7D, 1.1D);
        }
    }

    /** Six roots rise from the plant and curl up the creature's legs, then sink back as the hold ends. */
    static void brambleGround(CueKit k) {
        int total = k.integer("ticks", ROOT_FALLBACK_TICKS);
        Vec3 floor = k.anchor().add(0.0D, 0.02D, 0.0D);
        double rise = Shells.ease(in(k.age(), ROOT_RISE_TICKS));
        double sink = HunterArt.fadeAfter(k.age(), total - ROOT_SINK_TICKS, total);
        double height = ROOT_HEIGHT * rise * sink;
        double alpha = 0.85D * in(k.age(), 3);
        if (height > 0.01D) {
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, floor, ROOT_RING + 0.1D, 0.0D, 0.04D).tint(LEAF).alpha(alpha * 0.6D));
            for (int root = 0; root < ROOTS; root++) {
                double turn = Math.PI * 2.0D * root / ROOTS;
                Vec3[] path = new Vec3[4];
                double[] widths = new double[4];
                for (int i = 0; i < path.length; i++) {
                    double along = i / (path.length - 1.0D);
                    double angle = turn + along * 1.2D;
                    double radius = ROOT_RING * (1.0D - 0.35D * along);
                    path[i] = new Vec3(Math.cos(angle) * radius, height * along, Math.sin(angle) * radius);
                    widths[i] = 0.09D * (1.0D - 0.75D * along);
                }
                k.mesh(1 + root, WorldMeshes.ribbon(MeshArt.BAND, floor, path, widths).tint(ROOT).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.scatter(k.item(k.id("block", GRASS)), floor, 5, ROOT_RING, 0.05D);
            k.scatter(k.brush("adapt:pollen", "minecraft:spore_blossom_air").tint(SkillMaterial.HERBALISM_POLLEN), floor.add(0.0D, 0.4D, 0.0D), 3, 0.3D, 0.01D);
            k.sound("minecraft:block.roots.place", 0.7D, 0.8D);
            k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.5D, 0.6D);
        }
    }

    /** A heart for every two health healed rises from the bite, with the eating sound and a soft burp. */
    static void huntersLarder(CueKit k) {
        if (k.at(0)) {
            int hearts = Math.max(1, Math.min(3, (int) Math.ceil(k.number("heal", 2.0D) / 2.0D)));
            for (int heart = 0; heart < hearts; heart++) {
                k.point(k.brush("adapt:bark", "minecraft:heart"), k.at(0.18D * (heart - (hearts - 1) / 2.0D), 0.1D, 0.0D), new Vec3(0.0D, 0.06D, 0.0D));
            }
            k.sound("minecraft:entity.generic.eat", 0.5D, 1.0D);
        }
        if (k.at(6)) {
            k.sound("minecraft:entity.player.burp", 0.2D, 1.4D);
        }
    }
}
