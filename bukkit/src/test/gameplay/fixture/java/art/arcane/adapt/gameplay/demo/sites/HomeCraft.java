package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Scaffolding;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;

/**
 * Small building kit for the home-lane dressers (farm, workshop, lot): village-style walls, slabs, stairs, lanterns
 * and scaffolding, all anchor-relative through {@link SiteShaping}. Fences, panes and stairs are placed without physics
 * and connected in one pass at the end ({@link #connect}), so the result never depends on placement order.
 */
final class HomeCraft {
    /** Blocks that kill the grass under them without being full cubes: water, water plants, paths and farmland. */
    private static final Set<Material> COVERS = Set.of(Material.WATER, Material.KELP, Material.KELP_PLANT, Material.SEAGRASS,
            Material.TALL_SEAGRASS, Material.SEA_PICKLE, Material.BUBBLE_COLUMN, Material.DIRT_PATH, Material.FARMLAND);

    private final SiteShaping shape;
    private final List<int[]> joints = new ArrayList<>();

    HomeCraft(SiteShaping shape) {
        this.shape = shape;
    }

    SiteShaping shape() {
        return shape;
    }

    /**
     * Takes every soil or path column of the mask whose ground is one block above {@code level} down to it, keeping its
     * top block, so the riser left by a cut moves out to the mask's wavy edge instead of running straight along the
     * pad. Columns under a block that is not a low plant, and every other material, stay as they are.
     */
    static void lowerStep(SiteShaping shape, SiteShaping.Mask mask, int level) {
        DemoSite.Rect bounds = mask.bounds();
        for (int x = bounds.x1(); x <= bounds.x2(); x++) {
            for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                if (!mask.contains(x, z) || shape.ground(x, z) != level + 1) {
                    continue;
                }
                Material cover = shape.block(x, level + 1, z).getType();
                Material plant = shape.block(x, level + 2, z).getType();
                boolean soil = cover == Material.GRASS_BLOCK || cover == Material.DIRT || cover == Material.COARSE_DIRT || cover == Material.DIRT_PATH;
                if (!soil || !plant.isAir() && !SiteShaping.lowPlant(plant)) {
                    continue;
                }
                shape.set(x, level + 2, z, Material.AIR);
                if (shape.block(x, level + 3, z).getType() == Material.TALL_GRASS) {
                    shape.set(x, level + 3, z, Material.AIR);
                }
                shape.set(x, level + 1, z, Material.AIR);
                shape.set(x, level, z, cover == Material.DIRT_PATH ? Material.DIRT_PATH : Material.GRASS_BLOCK);
            }
        }
    }

    /**
     * Bends the contour lines of the natural ground in the rect: every soil column takes the height of the column a smooth
     * noise field displaces it to, up to {@code amplitude} columns away, so the long ruled one-block risers of plains
     * terraces wander, pinch and bulge like eroded banks. The displacement fades to nothing over the rect's border, so the
     * bent ground meets the untouched ground without a seam. Columns in {@code keepOut}, columns under anything but air or
     * a low plant, columns by water and every non-soil column stay as they are and are never sampled. A column moves by
     * at most {@code maxStep} blocks. Returns columns changed.
     */
    static int warp(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keepOut, double amplitude, double wavelength, int maxStep,
            long salt) {
        int grow = (int) Math.ceil(amplitude) + 1;
        DemoSite.Rect reach = rect.grow(grow);
        int width = reach.width();
        int depth = reach.depth();
        int[] heights = new int[width * depth];
        for (int x = reach.x1(); x <= reach.x2(); x++) {
            for (int z = reach.z1(); z <= reach.z2(); z++) {
                heights[(z - reach.z1()) * width + x - reach.x1()] = soilHeight(shape, x, z);
            }
        }
        long seed = shape.seed() ^ salt;
        double fade = Math.max(2.0, amplitude * 1.5);
        int changed = 0;
        List<int[]> moves = new ArrayList<>();
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                int own = heights[(z - reach.z1()) * width + x - reach.x1()];
                if (own == Integer.MIN_VALUE || inside(keepOut, x, z)) {
                    continue;
                }
                double edge = Math.min(Math.min(x - rect.x1(), rect.x2() - x), Math.min(z - rect.z1(), rect.z2() - z)) + 1;
                double weight = Math.min(1.0, edge / fade);
                double dx = (SiteShaping.noise(seed, x / wavelength + 0.37, z / wavelength + 0.11) * 2.0 - 1.0) * amplitude * weight;
                double dz = (SiteShaping.noise(seed ^ 0x5DEECE66DL, x / wavelength + 0.73, z / wavelength + 0.29) * 2.0 - 1.0) * amplitude * weight;
                int sx = (int) Math.round(x + dx);
                int sz = (int) Math.round(z + dz);
                int source = heights[(sz - reach.z1()) * width + sx - reach.x1()];
                if (source == Integer.MIN_VALUE || inside(keepOut, sx, sz)) {
                    continue;
                }
                int target = Math.max(own - maxStep, Math.min(own + maxStep, source));
                if (target != own) {
                    moves.add(new int[] {x, z, own, target});
                }
            }
        }
        BlockData dirt = Material.DIRT.createBlockData();
        BlockData air = Material.AIR.createBlockData();
        for (int[] move : moves) {
            int x = move[0];
            int z = move[1];
            int own = move[2];
            int target = move[3];
            Material top = shape.block(x, own, z).getType();
            clearPlant(shape, x, own + 1, z);
            if (target > own) {
                for (int y = own; y < target; y++) {
                    shape.set(x, y, z, dirt);
                }
            } else {
                for (int y = own; y > target; y--) {
                    shape.set(x, y, z, air);
                }
            }
            shape.set(x, target, z, top == Material.DIRT_PATH || top == Material.COARSE_DIRT ? top : Material.GRASS_BLOCK);
            changed++;
        }
        return changed;
    }

    /** The ground height of a soil column open to the sky (air or a low plant above, no water beside), else MIN_VALUE. */
    private static int soilHeight(SiteShaping shape, int x, int z) {
        int ground = shape.ground(x, z);
        Material top = shape.block(x, ground, z).getType();
        if (top != Material.GRASS_BLOCK && top != Material.DIRT && top != Material.COARSE_DIRT && top != Material.DIRT_PATH
                && top != Material.PODZOL) {
            return Integer.MIN_VALUE;
        }
        Material above = shape.block(x, ground + 1, z).getType();
        if (!above.isAir() && !SiteShaping.lowPlant(above) && above != Material.TALL_GRASS) {
            return Integer.MIN_VALUE;
        }
        for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            for (int dy = -1; dy <= 1; dy++) {
                if (shape.block(x + side[0], ground + dy, z + side[1]).isLiquid()) {
                    return Integer.MIN_VALUE;
                }
            }
        }
        return ground;
    }

    static boolean inside(List<DemoSite.Rect> rects, int x, int z) {
        for (DemoSite.Rect rect : rects) {
            if (rect.contains(x, z)) {
                return true;
            }
        }
        return false;
    }

    /** Removes a plant (both halves of a tall one) standing in the cell. */
    static void clearPlant(SiteShaping shape, int x, int y, int z) {
        Block block = shape.block(x, y, z);
        if (!SiteShaping.vegetation(block.getType()) && block.getType() != Material.TALL_GRASS) {
            return;
        }
        if (block.getBlockData() instanceof Bisected) {
            Block upper = shape.block(x, y + 1, z);
            if (upper.getType() == block.getType()) {
                upper.setType(Material.AIR, false);
            }
        }
        block.setType(Material.AIR, false);
    }

    /**
     * Strips plants taller than short grass from the ground between every camera band and its viewpoint start (the rect
     * spanning both), so no tall grass or flower stands in front of a band lens.
     */
    static void clearSightLines(SiteShaping shape) {
        DemoSite site = shape.site();
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            int vx = viewpoint.at().x();
            int vz = viewpoint.at().z();
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                DemoSite.Rect line = new DemoSite.Rect(Math.min(vx, band.rect().x1()), Math.min(vz, band.rect().z1()),
                        Math.max(vx, band.rect().x2()), Math.max(vz, band.rect().z2()));
                for (int x = line.x1(); x <= line.x2(); x++) {
                    for (int z = line.z1(); z <= line.z2(); z++) {
                        int ground = shape.ground(x, z);
                        Material plant = shape.block(x, ground + 1, z).getType();
                        if (plant != Material.SHORT_GRASS && (SiteShaping.vegetation(plant) || plant == Material.TALL_GRASS)
                                && !Tag.LOGS.isTagged(plant) && !Tag.LEAVES.isTagged(plant)) {
                            clearPlant(shape, x, ground + 1, z);
                        }
                    }
                }
            }
        }
    }

    void set(int x, int y, int z, BlockData data) {
        shape.set(x, y, z, data);
        if (data.getMaterial().name().endsWith("_FENCE") || data.getMaterial().name().endsWith("_PANE")
                || data.getMaterial().name().endsWith("_STAIRS") || data.getMaterial() == Material.IRON_BARS) {
            joints.add(new int[] {x, y, z});
        }
    }

    void set(int x, int y, int z, Material material) {
        set(x, y, z, material.createBlockData());
    }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockData data) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    set(x, y, z, data);
                }
            }
        }
    }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, Material material) {
        fill(x1, y1, z1, x2, y2, z2, material.createBlockData());
    }

    /** Re-applies every fence, pane and stair with physics so each takes its connections from its finished neighbours. */
    void connect() {
        for (int[] cell : joints) {
            Block block = shape.block(cell[0], cell[1], cell[2]);
            block.setBlockData(block.getBlockData(), true);
        }
        joints.clear();
    }

    /**
     * Seals water that cutting left open: every air cell beside or under water in the site volume becomes ground, so no
     * block update during a take lets a pond spill into a cut. Run before {@link #settleGround}.
     */
    void settleWater() {
        DemoSite site = shape.site();
        int grow = site.margin() + 2;
        BlockData dirt = Material.DIRT.createBlockData();
        BlockData grass = Material.GRASS_BLOCK.createBlockData();
        int[][] sides = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};
        for (int y = site.box().y2() + 5; y >= site.box().y1() - 5; y--) {
            for (int x = site.box().x1() - grow; x <= site.box().x2() + grow; x++) {
                for (int z = site.box().z1() - grow; z <= site.box().z2() + grow; z++) {
                    if (!shape.block(x, y, z).getType().isAir()) {
                        continue;
                    }
                    for (int[] side : sides) {
                        if (shape.block(x + side[0], y + side[1], z + side[2]).getType() == Material.WATER) {
                            shape.set(x, y, z, shape.block(x, y + 1, z).getType().isAir() ? grass : dirt);
                            break;
                        }
                    }
                }
            }
        }
    }

    /**
     * Settles the ground of the site volume so random ticks find nothing to change: grass under a block that shades it
     * (a full block, slab, stairs or water, as buried by fill or by village builders) becomes dirt now instead of during a
     * take, and uncovered plain dirt becomes coarse dirt, which grass never spreads onto.
     */
    void settleGround() {
        DemoSite site = shape.site();
        int grow = site.margin() + 2;
        BlockData dirt = Material.DIRT.createBlockData();
        BlockData coarse = Material.COARSE_DIRT.createBlockData();
        for (int x = site.box().x1() - grow; x <= site.box().x2() + grow; x++) {
            for (int z = site.box().z1() - grow; z <= site.box().z2() + grow; z++) {
                for (int y = site.box().y1() - 5; y <= site.box().y2() + 5; y++) {
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    if (type != Material.GRASS_BLOCK && type != Material.DIRT) {
                        continue;
                    }
                    Block above = shape.block(x, y + 1, z);
                    BlockData over = above.getBlockData();
                    boolean shaded = above.getType().isOccluding() || over instanceof Slab || over instanceof Stairs
                            || COVERS.contains(above.getType()) || over instanceof org.bukkit.block.data.Waterlogged logged && logged.isWaterlogged();
                    if (type == Material.GRASS_BLOCK && shaded) {
                        block.setBlockData(dirt, false);
                    } else if (type == Material.DIRT && !shaded && !above.getType().isSolid()) {
                        block.setBlockData(coarse, false);
                    }
                }
            }
        }
    }

    /**
     * Settles the leaves of the site volume after trees were cut: leaves more than six steps from any log would decay on
     * random ticks and change the template under the takes, so they are removed now, and every leaf that stays is made
     * persistent. Runs over the site box grown by its margin plus the reach of a leaf.
     */
    void settleLeaves() {
        DemoSite site = shape.site();
        int grow = site.margin() + 7;
        int x1 = site.box().x1() - grow;
        int x2 = site.box().x2() + grow;
        int z1 = site.box().z1() - grow;
        int z2 = site.box().z2() + grow;
        int y1 = site.box().y1() - 4;
        int y2 = site.box().y2() + 12;
        int sx = x2 - x1 + 1;
        int sy = y2 - y1 + 1;
        int sz = z2 - z1 + 1;
        byte[] state = new byte[sx * sy * sz];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int[] depth = new int[state.length];
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    Material type = shape.block(x, y, z).getType();
                    int index = ((x - x1) * sy + (y - y1)) * sz + (z - z1);
                    if (Tag.LOGS.isTagged(type)) {
                        state[index] = 2;
                        queue.add(index);
                    } else if (Tag.LEAVES.isTagged(type)) {
                        state[index] = 1;
                    }
                }
            }
        }
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int index = queue.poll();
            if (depth[index] >= 6) {
                continue;
            }
            int cx = index / (sy * sz);
            int cy = index / sz % sy;
            int cz = index % sz;
            for (int[] step : steps) {
                int nx = cx + step[0];
                int ny = cy + step[1];
                int nz = cz + step[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= sx || ny >= sy || nz >= sz) {
                    continue;
                }
                int next = (nx * sy + ny) * sz + nz;
                if (state[next] == 1) {
                    state[next] = 3;
                    depth[next] = depth[index] + 1;
                    queue.add(next);
                }
            }
        }
        BlockData air = Material.AIR.createBlockData();
        for (int index = 0; index < state.length; index++) {
            if (state[index] != 1 && state[index] != 3) {
                continue;
            }
            int x = x1 + index / (sy * sz);
            int y = y1 + index / sz % sy;
            int z = z1 + index % sz;
            Block block = shape.block(x, y, z);
            if (state[index] == 1) {
                block.setBlockData(air, false);
            } else if (block.getBlockData() instanceof Leaves leaves && !leaves.isPersistent()) {
                leaves.setPersistent(true);
                block.setBlockData(leaves, false);
            }
        }
    }

    static BlockData stairs(Material material, BlockFace facing, boolean upsideDown) {
        Stairs stairs = (Stairs) material.createBlockData();
        stairs.setFacing(facing);
        stairs.setHalf(upsideDown ? Bisected.Half.TOP : Bisected.Half.BOTTOM);
        return stairs;
    }

    static BlockData slab(Material material, boolean top) {
        Slab slab = (Slab) material.createBlockData();
        slab.setType(top ? Slab.Type.TOP : Slab.Type.BOTTOM);
        return slab;
    }

    static BlockData log(Material material, org.bukkit.Axis axis) {
        Orientable log = (Orientable) material.createBlockData();
        log.setAxis(axis);
        return log;
    }

    static BlockData facing(Material material, BlockFace facing) {
        Directional data = (Directional) material.createBlockData();
        data.setFacing(facing);
        return data;
    }

    static BlockData lantern(boolean hanging) {
        Lantern lantern = (Lantern) Material.LANTERN.createBlockData();
        lantern.setHanging(hanging);
        return lantern;
    }

    static BlockData crop(Material material, int age) {
        Ageable crop = (Ageable) material.createBlockData();
        crop.setAge(Math.min(age, crop.getMaximumAge()));
        return crop;
    }

    static BlockData wetFarmland() {
        Farmland farmland = (Farmland) Material.FARMLAND.createBlockData();
        farmland.setMoisture(farmland.getMaximumMoisture());
        return farmland;
    }

    /** Walls on the border of the rect from y1 to y2 (corners included). */
    void walls(int x1, int z1, int x2, int z2, int y1, int y2, BlockData data) {
        for (int y = y1; y <= y2; y++) {
            for (int x = x1; x <= x2; x++) {
                set(x, y, z1, data);
                set(x, y, z2, data);
            }
            for (int z = z1; z <= z2; z++) {
                set(x1, y, z, data);
                set(x2, y, z, data);
            }
        }
    }

    /** A vertical scaffolding column from y1 to y2 standing on the ground (distance 0). */
    void scaffoldColumn(int x, int z, int y1, int y2) {
        for (int y = y1; y <= y2; y++) {
            Scaffolding scaffold = (Scaffolding) Material.SCAFFOLDING.createBlockData();
            scaffold.setDistance(0);
            scaffold.setBottom(false);
            shape.set(x, y, z, scaffold);
        }
    }

    /** One scaffolding block of a platform, {@code distance} steps from the nearest column, drawn with its bottom frame. */
    void scaffoldDeck(int x, int y, int z, int distance) {
        Scaffolding scaffold = (Scaffolding) Material.SCAFFOLDING.createBlockData();
        scaffold.setDistance(Math.min(distance, scaffold.getMaximumDistance()));
        scaffold.setBottom(true);
        shape.set(x, y, z, scaffold);
    }
}
