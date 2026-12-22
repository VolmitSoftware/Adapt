package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.List;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Lantern;

/**
 * Ground wear, field props and night light for the field sites (paddock, range, meadow-plains, road). Each light is the
 * kind of thing a player puts up at that spot: a torch on a stake, a lantern on a barrel or a stump, a scarecrow with a
 * jack o'lantern head, a lantern on a field-stone marker. No fence-and-lantern lamp posts.
 */
final class FieldProps {
    private static final BlockData AIR = Material.AIR.createBlockData();

    private FieldProps() {
    }

    // ---- wear ----

    /** Replaces a soil top with {@code type} and takes the plant off it. Other tops stay. */
    static boolean wear(SiteShaping shape, int x, int z, Material type) {
        int ground = shape.ground(x, z);
        Block top = shape.block(x, ground, z);
        Material was = top.getType();
        if (was != Material.GRASS_BLOCK && was != Material.DIRT && was != Material.COARSE_DIRT && was != Material.DIRT_PATH
                && was != Material.ROOTED_DIRT && was != Material.PODZOL) {
            return false;
        }
        Block above = shape.block(x, ground + 1, z);
        if (!above.getType().isAir() && !SiteShaping.vegetation(above.getType())) {
            return false;
        }
        clearPlant(shape, x, ground + 1, z);
        top.setBlockData(type.createBlockData(), false);
        return true;
    }

    /**
     * A cart road along the spine: dirt path whose half-width wanders between {@code narrow} and {@code wide} over
     * tens of columns, a ragged edge where grass pushes in, a few potholes of coarse dirt and gravel, and an odd patch of
     * coarse dirt off the edge rather than a shoulder. Returns columns worn.
     */
    static int road(SiteShaping shape, List<SiteShaping.Point> spine, double narrow, double wide, long seed) {
        int worn = 0;
        double along = 0;
        SiteShaping.Point last = spine.getFirst();
        int reach = (int) Math.ceil(wide) + 2;
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (SiteShaping.Point point : spine) {
            along += Math.hypot(point.x() - last.x(), point.z() - last.z());
            last = point;
            double half = narrow + (wide - narrow) * SiteShaping.noise(seed, along / 17.0 + 0.5, 0.31);
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    int x = point.x() + dx;
                    int z = point.z() + dz;
                    long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
                    double distance = Math.hypot(dx, dz);
                    double edge = half + (SiteShaping.noise(seed ^ 0xED6EL, x / 2.1 + 0.5, z / 2.1 + 0.5) - 0.5) * 1.4;
                    if (distance > edge + 1.2 || done.contains(key)) {
                        continue;
                    }
                    double pothole = SiteShaping.noise(seed ^ 0x9071L, x / 2.6 + 0.5, z / 2.6 + 0.5);
                    if (distance <= edge) {
                        done.add(key);
                        Material type = pothole > 0.86 ? Material.GRAVEL : pothole > 0.78 ? Material.COARSE_DIRT : Material.DIRT_PATH;
                        worn += wear(shape, x, z, type) ? 1 : 0;
                    } else if (pothole < 0.05) {
                        done.add(key);
                        worn += wear(shape, x, z, Material.COARSE_DIRT) ? 1 : 0;
                    }
                }
            }
        }
        return worn;
    }

    /**
     * A farm track: two wheel ruts of dirt path a column wide, {@code gauge} apart, with grass between them, broken
     * where the grass has grown back. Returns columns worn.
     */
    static int ruts(SiteShaping shape, List<SiteShaping.Point> spine, int gauge, long seed) {
        int worn = 0;
        for (int index = 0; index < spine.size(); index++) {
            SiteShaping.Point point = spine.get(index);
            SiteShaping.Point next = spine.get(Math.min(spine.size() - 1, index + 1));
            SiteShaping.Point previous = spine.get(Math.max(0, index - 1));
            double dx = next.x() - previous.x();
            double dz = next.z() - previous.z();
            double length = Math.max(1e-6, Math.hypot(dx, dz));
            double nx = -dz / length;
            double nz = dx / length;
            for (int side : new int[] {-1, 1}) {
                double offset = side * gauge / 2.0;
                int x = (int) Math.round(point.x() + nx * offset);
                int z = (int) Math.round(point.z() + nz * offset);
                double roll = SiteShaping.noise(seed ^ (side * 0x51L), x / 3.0 + 0.5, z / 3.0 + 0.5);
                if (roll < 0.18) {
                    continue;
                }
                worn += wear(shape, x, z, roll > 0.8 ? Material.COARSE_DIRT : Material.DIRT_PATH) ? 1 : 0;
            }
        }
        return worn;
    }

    /**
     * A single-file trail of hooves or feet: dirt path on the spine where it is used most, coarse dirt where it thins,
     * gaps where grass has come back, and now and then a step off to one side. Returns columns worn.
     */
    static int trail(SiteShaping shape, List<SiteShaping.Point> spine, long seed) {
        int worn = 0;
        for (SiteShaping.Point point : spine) {
            double roll = SiteShaping.noise(seed, point.x() / 3.3 + 0.5, point.z() / 3.3 + 0.5);
            if (roll < 0.22) {
                continue;
            }
            worn += wear(shape, point.x(), point.z(), roll > 0.4 ? Material.DIRT_PATH : Material.COARSE_DIRT) ? 1 : 0;
            double side = NaturalPlan.hash(seed ^ 0x5DEL, point.x(), point.z());
            if (side > 0.86) {
                worn += wear(shape, point.x() + (side > 0.93 ? 1 : -1), point.z(), Material.COARSE_DIRT) ? 1 : 0;
            }
        }
        return worn;
    }

    // ---- props ----

    /**
     * A field boulder: a lumpy pile of andesite, stone, cobble and mossy cobble about {@code radius} across, sunk a block
     * into the ground, tallest off its middle.
     */
    static void boulder(SiteShaping shape, int x, int z, double radius, long seed) {
        Material[] stones = {Material.ANDESITE, Material.STONE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.ANDESITE,
                Material.TUFF};
        int reach = (int) Math.ceil(radius);
        double peakX = x + (NaturalPlan.hash(seed, x, z) - 0.5) * radius;
        double peakZ = z + (NaturalPlan.hash(seed ^ 1L, x, z) - 0.5) * radius;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double distance = Math.hypot(x + dx - peakX, z + dz - peakZ);
                double lump = radius + (NaturalPlan.hash(seed ^ 2L, x + dx, z + dz) - 0.5) * 0.9;
                if (distance > lump) {
                    continue;
                }
                int height = (int) Math.round((1.0 - distance / Math.max(0.5, lump)) * (radius + 0.6));
                int ground = shape.ground(x + dx, z + dz);
                clearPlant(shape, x + dx, ground + 1, z + dz);
                for (int dy = 0; dy <= height; dy++) {
                    int pick = (int) (NaturalPlan.hash(seed ^ (dy * 31L), x + dx, z + dz) * stones.length);
                    Material stone = dy == height && dy > 0 && NaturalPlan.hash(seed ^ 9L, x + dx, z + dz) < 0.45
                            ? Material.MOSSY_COBBLESTONE : stones[pick];
                    shape.set(x + dx, ground + dy, z + dz, stone);
                }
            }
        }
    }

    /** A fallen trunk lying along {@code axis}, half sunk where the ground rises, with moss and a mushroom on it. */
    static void fallenLog(SiteShaping shape, int x, int z, int length, Axis axis, Material log, long seed) {
        BlockData lying = FieldWork.axis(log, axis);
        for (int step = 0; step < length; step++) {
            int cx = axis == Axis.X ? x + step : x;
            int cz = axis == Axis.Z ? z + step : z;
            int ground = shape.ground(cx, cz);
            clearPlant(shape, cx, ground + 1, cz);
            shape.set(cx, ground + 1, cz, lying);
            double roll = NaturalPlan.hash(seed, cx, cz);
            Block above = shape.block(cx, ground + 2, cz);
            if (above.getType().isAir() || SiteShaping.vegetation(above.getType())) {
                clearPlant(shape, cx, ground + 2, cz);
                if (roll < 0.35) {
                    shape.set(cx, ground + 2, cz, Material.MOSS_CARPET);
                } else if (roll > 0.88) {
                    shape.set(cx, ground + 2, cz, Material.BROWN_MUSHROOM);
                }
            }
        }
    }

    /** A pile of hay bales, {@code count} of them, lying every which way on the ground around (x, z). */
    static void hayPile(SiteShaping shape, int x, int z, int count, long seed) {
        int[][] spots = {{0, 0}, {1, 0}, {-1, 1}, {0, 0}, {2, -1}, {1, 1}, {-1, -1}};
        Axis[] axes = {Axis.X, Axis.Y, Axis.Z};
        for (int index = 0; index < Math.min(count, spots.length); index++) {
            int cx = x + spots[index][0];
            int cz = z + spots[index][1];
            int ground = shape.ground(cx, cz);
            int y = ground + 1;
            while (shape.block(cx, y, cz).getType() == Material.HAY_BLOCK) {
                y++;
            }
            clearPlant(shape, cx, y, cz);
            shape.set(cx, y, cz, FieldWork.axis(Material.HAY_BLOCK, axes[(int) (NaturalPlan.hash(seed, cx, cz + index) * 3)]));
        }
    }

    // ---- light ----

    /** A torch on top of a single fence stake. */
    static void stakeTorch(SiteShaping shape, int x, int z, Material fence) {
        int y = shape.ground(x, z) + 1;
        clearPlant(shape, x, y, z);
        clearPlant(shape, x, y + 1, z);
        shape.set(x, y, z, fence);
        shape.set(x, y + 1, z, Material.TORCH);
    }

    /** A lantern standing on top of a block set on the ground (a barrel, a stump, a hay bale, a field stone). */
    static void lanternOn(SiteShaping shape, int x, int z, BlockData base) {
        int y = shape.ground(x, z) + 1;
        clearPlant(shape, x, y, z);
        clearPlant(shape, x, y + 1, z);
        shape.set(x, y, z, base);
        Lantern lantern = (Lantern) Material.LANTERN.createBlockData();
        lantern.setHanging(false);
        shape.set(x, y + 1, z, lantern);
    }

    /** A lantern standing on the ground itself, where someone set it down. */
    static void groundLantern(SiteShaping shape, int x, int z) {
        int y = shape.ground(x, z) + 1;
        clearPlant(shape, x, y, z);
        Lantern lantern = (Lantern) Material.LANTERN.createBlockData();
        lantern.setHanging(false);
        shape.set(x, y, z, lantern);
    }

    /** A scarecrow: a fence post, a hay bale body and a jack o'lantern head facing {@code facing}. */
    static void scarecrow(SiteShaping shape, int x, int z, BlockFace facing) {
        int y = shape.ground(x, z) + 1;
        for (int dy = 0; dy < 3; dy++) {
            clearPlant(shape, x, y + dy, z);
        }
        shape.set(x, y, z, Material.OAK_FENCE);
        shape.set(x, y + 1, z, FieldWork.axis(Material.HAY_BLOCK, Axis.Y));
        Directional head = (Directional) Material.JACK_O_LANTERN.createBlockData();
        head.setFacing(facing);
        shape.set(x, y + 2, z, head);
    }

    static void clearPlant(SiteShaping shape, int x, int y, int z) {
        Block block = shape.block(x, y, z);
        if (!SiteShaping.vegetation(block.getType())) {
            return;
        }
        if (block.getBlockData() instanceof Bisected) {
            Block upper = shape.block(x, y + 1, z);
            if (upper.getType() == block.getType()) {
                upper.setBlockData(AIR, false);
            }
            Block lower = shape.block(x, y - 1, z);
            if (lower.getType() == block.getType()) {
                lower.setBlockData(AIR, false);
            }
        }
        block.setBlockData(AIR, false);
    }
}
