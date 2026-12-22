package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Shaping shared by the field lane's dressers (meadow-plains, road, range, paddock): whole-tree removal, ground caps,
 * fences that follow the ground, small timber parts and a log of the acceptance numbers. Pads, paths and lamps are in
 * {@link art.arcane.adapt.gameplay.demo.Nature}. Coordinates are
 * anchor-relative; every random choice comes from the shaping's seeded random or from {@link SiteShaping#noise}.
 */
final class FieldWork {
    private static final Logger LOG = Bukkit.getLogger();
    private static final int TREE_SEARCH = 9;
    private static final int TREE_DOWN = 6;
    private static final int TREE_UP = 24;
    private static final double RAY_REACH = 190.0;
    private static final int RAY_MISS = 191;

    private FieldWork() {
    }

    // ---- trees ----

    /**
     * Removes every tree with a log or one of its own leaves inside the rect between y1 and y2: the whole trunk and the
     * leaves that belong to it (assigned by a breadth-first walk from every log, as leaf decay does), so no half canopy is
     * left floating. Grass comes back where a trunk stood. Returns blocks removed.
     */
    static int removeTrees(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        DemoSite.Rect search = rect.grow(TREE_SEARCH);
        int bottom = y1 - TREE_DOWN;
        int top = y2 + TREE_UP;
        int sizeX = search.width();
        int sizeZ = search.depth();
        int sizeY = top - bottom + 1;
        int[] owner = new int[sizeX * sizeY * sizeZ];
        Arrays.fill(owner, -1);
        List<List<int[]>> trees = new ArrayList<>();
        for (int x = search.x1(); x <= search.x2(); x++) {
            for (int z = search.z1(); z <= search.z2(); z++) {
                for (int y = bottom; y <= top; y++) {
                    int index = index(search, bottom, sizeY, x, y, z);
                    if (owner[index] >= 0 || !Tag.LOGS.isTagged(shape.block(x, y, z).getType())) {
                        continue;
                    }
                    trees.add(trunk(shape, search, bottom, top, owner, trees.size(), x, y, z));
                }
            }
        }
        Deque<int[]> frontier = new ArrayDeque<>();
        for (int tree = 0; tree < trees.size(); tree++) {
            frontier.addAll(trees.get(tree));
        }
        Map<Integer, List<int[]>> leaves = new HashMap<>();
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!frontier.isEmpty()) {
            int[] cell = frontier.poll();
            int tree = owner[index(search, bottom, sizeY, cell[0], cell[1], cell[2])];
            for (int[] step : steps) {
                int x = cell[0] + step[0];
                int y = cell[1] + step[1];
                int z = cell[2] + step[2];
                if (!search.contains(x, z) || y < bottom || y > top) {
                    continue;
                }
                int index = index(search, bottom, sizeY, x, y, z);
                if (owner[index] >= 0 || !Tag.LEAVES.isTagged(shape.block(x, y, z).getType())) {
                    continue;
                }
                owner[index] = tree;
                int[] leaf = {x, y, z};
                leaves.computeIfAbsent(tree, key -> new ArrayList<>()).add(leaf);
                frontier.add(leaf);
            }
        }
        int removed = 0;
        BlockData air = Material.AIR.createBlockData();
        for (int tree = 0; tree < trees.size(); tree++) {
            List<int[]> logs = trees.get(tree);
            List<int[]> own = leaves.getOrDefault(tree, List.of());
            if (!touches(logs, rect, y1, y2) && !touches(own, rect, y1, y2)) {
                continue;
            }
            for (int[] cell : own) {
                shape.set(cell[0], cell[1], cell[2], air);
                removed++;
            }
            for (int[] cell : logs) {
                shape.set(cell[0], cell[1], cell[2], air);
                removed++;
                Block below = shape.block(cell[0], cell[1] - 1, cell[2]);
                if (below.getType() == Material.DIRT || below.getType() == Material.ROOTED_DIRT) {
                    below.setType(Material.GRASS_BLOCK, false);
                }
            }
            for (int[] cell : logs) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        Block block = shape.block(cell[0] + dx, cell[1], cell[2] + dz);
                        Material type = block.getType();
                        if (type == Material.VINE || type == Material.COCOA || type == Material.BEE_NEST) {
                            block.setBlockData(air, false);
                        }
                    }
                }
            }
        }
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2 + TREE_UP; y++) {
                    Block block = shape.block(x, y, z);
                    if (Tag.LEAVES.isTagged(block.getType()) && owner[index(search, bottom, sizeY, x, y, z)] < 0) {
                        block.setBlockData(air, false);
                        removed++;
                    }
                }
            }
        }
        return removed;
    }

    private static List<int[]> trunk(SiteShaping shape, DemoSite.Rect search, int bottom, int top, int[] owner, int tree, int x0, int y0, int z0) {
        List<int[]> logs = new ArrayList<>();
        Deque<int[]> queue = new ArrayDeque<>();
        int sizeY = top - bottom + 1;
        owner[index(search, bottom, sizeY, x0, y0, z0)] = tree;
        queue.add(new int[] {x0, y0, z0});
        while (!queue.isEmpty()) {
            int[] cell = queue.poll();
            logs.add(cell);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int x = cell[0] + dx;
                        int y = cell[1] + dy;
                        int z = cell[2] + dz;
                        if (!search.contains(x, z) || y < bottom || y > top) {
                            continue;
                        }
                        int index = index(search, bottom, sizeY, x, y, z);
                        if (owner[index] < 0 && Tag.LOGS.isTagged(shape.block(x, y, z).getType())) {
                            owner[index] = tree;
                            queue.add(new int[] {x, y, z});
                        }
                    }
                }
            }
        }
        return logs;
    }

    private static boolean touches(List<int[]> cells, DemoSite.Rect rect, int y1, int y2) {
        for (int[] cell : cells) {
            if (rect.contains(cell[0], cell[2]) && cell[1] >= y1 && cell[1] <= y2) {
                return true;
            }
        }
        return false;
    }

    private static int index(DemoSite.Rect search, int bottom, int sizeY, int x, int y, int z) {
        return ((z - search.z1()) * search.width() + (x - search.x1())) * sizeY + (y - bottom);
    }

    // ---- ground ----

    /**
     * Lowers the rect to {@code top} like {@link #capGround}, and the columns around it to {@code top} plus their
     * noise-shifted distance, so the cut does not leave a straight wall along the rect's sides.
     */
    static int capSoft(SiteShaping shape, DemoSite.Rect rect, int top, int edge) {
        long seed = shape.seed();
        DemoSite.Rect reach = rect.grow(edge);
        return capGround(shape, SiteShaping.Mask.of(reach), (x, z) -> {
            double dx = Math.max(Math.max(rect.x1() - x, x - rect.x2()), 0);
            double dz = Math.max(Math.max(rect.z1() - z, z - rect.z2()), 0);
            if (dx == 0 && dz == 0) {
                return top;
            }
            double shift = SiteShaping.noise(seed ^ 0x1F83D9ABL, x / 5.0, z / 5.0) * 1.5;
            return top + (int) Math.floor(Math.sqrt(dx * dx + dz * dz) * 0.7 + shift);
        });
    }

    /** Lowers every column of the mask whose ground is above {@code cap(x, z)} to that height, keeping a grass top. */
    static int capGround(SiteShaping shape, SiteShaping.Mask mask, Cap cap) {
        int changed = 0;
        BlockData air = Material.AIR.createBlockData();
        for (SiteShaping.Point point : mask.points()) {
            int limit = cap.at(point.x(), point.z());
            int ground = shape.ground(point.x(), point.z());
            if (ground <= limit) {
                continue;
            }
            Material surface = shape.block(point.x(), ground, point.z()).getType();
            for (int y = limit + 1; y <= ground + 2; y++) {
                Block block = shape.block(point.x(), y, point.z());
                if (!block.getType().isAir() && !Tag.LOGS.isTagged(block.getType()) && !Tag.LEAVES.isTagged(block.getType())) {
                    block.setBlockData(air, false);
                    changed++;
                }
            }
            boolean soil = surface == Material.GRASS_BLOCK || surface == Material.DIRT || surface == Material.COARSE_DIRT || surface == Material.PODZOL;
            shape.set(point.x(), limit, point.z(), soil ? Material.GRASS_BLOCK : surface);
            changed++;
        }
        return changed;
    }

    /** A ground height limit per column. */
    @FunctionalInterface
    interface Cap {
        int at(int x, int z);
    }

    /**
     * Breaks up the long straight one-block risers of plains terraces in the rect: in seeded patches a grass column at
     * the foot of a riser is raised to the terrace above, and a column on a terrace edge with two lower neighbours is
     * cut down, so the riser wanders instead of running as a ruled line. Columns in {@code keepOut} and columns not
     * topped with grass or dirt stay as they are. Returns columns changed.
     */
    static int ragSteps(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keepOut, long salt) {
        int width = rect.width() + 2;
        int depth = rect.z2() - rect.z1() + 3;
        int[] heights = new int[width * depth];
        for (int x = rect.x1() - 1; x <= rect.x2() + 1; x++) {
            for (int z = rect.z1() - 1; z <= rect.z2() + 1; z++) {
                int ground = shape.ground(x, z);
                Material top = shape.block(x, ground, z).getType();
                boolean soil = top == Material.GRASS_BLOCK || top == Material.DIRT;
                heights[(z - rect.z1() + 1) * width + x - rect.x1() + 1] = soil ? ground : Integer.MIN_VALUE / 2;
            }
        }
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int changed = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                if (inside(keepOut, x, z)) {
                    continue;
                }
                int ground = heights[(z - rect.z1() + 1) * width + x - rect.x1() + 1];
                if (ground == Integer.MIN_VALUE / 2) {
                    continue;
                }
                int higher = 0;
                int lower = 0;
                for (int[] side : sides) {
                    int next = heights[(z + side[1] - rect.z1() + 1) * width + x + side[0] - rect.x1() + 1];
                    higher += next == ground + 1 ? 1 : 0;
                    lower += next == ground - 1 ? 1 : 0;
                }
                double roll = SiteShaping.noise(shape.seed() ^ salt, x / 2.3, z / 2.3);
                if (higher > 0 && roll > 0.56) {
                    clearPlant(shape, x, ground + 1, z);
                    shape.set(x, ground, z, Material.DIRT);
                    shape.set(x, ground + 1, z, Material.GRASS_BLOCK);
                    changed++;
                } else if (lower >= 2 && roll < 0.3) {
                    clearPlant(shape, x, ground + 1, z);
                    shape.set(x, ground, z, Material.AIR);
                    shape.set(x, ground - 1, z, Material.GRASS_BLOCK);
                    changed++;
                }
            }
        }
        return changed;
    }

    /**
     * Takes down lone soil columns standing above all four neighbours, which pad blends and riser breaking leave as
     * one-block pillars, to the highest neighbour. Columns in {@code keepOut} stay. Returns columns lowered.
     */
    static int despike(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keepOut) {
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        BlockData air = Material.AIR.createBlockData();
        int lowered = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                if (inside(keepOut, x, z)) {
                    continue;
                }
                int ground = shape.ground(x, z);
                Material top = shape.block(x, ground, z).getType();
                if (top != Material.GRASS_BLOCK && top != Material.DIRT && top != Material.COARSE_DIRT) {
                    continue;
                }
                int highest = Integer.MIN_VALUE;
                for (int[] side : sides) {
                    highest = Math.max(highest, shape.surface(x + side[0], z + side[1]));
                }
                if (highest >= ground) {
                    continue;
                }
                clearPlant(shape, x, ground + 1, z);
                for (int y = ground; y > highest; y--) {
                    shape.block(x, y, z).setBlockData(air, false);
                }
                shape.set(x, highest, z, Material.GRASS_BLOCK);
                lowered++;
            }
        }
        return lowered;
    }

    /**
     * Grows long grass, ferns and the odd bush at the foot of one-block risers in the rect, in seeded drifts, so the
     * bare dirt faces of plains terraces sit behind a fringe of growth rather than showing as ruled lines. Columns in
     * {@code keepOut} stay bare. Returns plants placed.
     */
    static int screenRisers(SiteShaping shape, DemoSite.Rect rect, List<DemoSite.Rect> keepOut, double share, long salt) {
        Bisected.Half[] halves = {Bisected.Half.BOTTOM, Bisected.Half.TOP};
        int[][] sides = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        int placed = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                if (inside(keepOut, x, z)) {
                    continue;
                }
                int ground = shape.ground(x, z);
                if (shape.block(x, ground, z).getType() != Material.GRASS_BLOCK) {
                    continue;
                }
                boolean foot = false;
                for (int[] side : sides) {
                    foot |= shape.ground(x + side[0], z + side[1]) == ground + 1;
                }
                double drift = SiteShaping.noise(shape.seed() ^ salt, x / 3.1, z / 3.1);
                if (!foot || drift > share || !shape.block(x, ground + 1, z).getType().isAir() && !SiteShaping.lowPlant(shape.block(x, ground + 1, z).getType())
                        || !shape.block(x, ground + 2, z).getType().isAir()) {
                    continue;
                }
                double pick = NaturalPlan.hash(shape.seed() ^ salt ^ 0x5EL, x, z);
                clearPlant(shape, x, ground + 1, z);
                Material plant = pick < 0.72 ? Material.TALL_GRASS : pick < 0.97 ? Material.LARGE_FERN : Material.ROSE_BUSH;
                for (int dy = 0; dy < 2; dy++) {
                    Bisected half = (Bisected) plant.createBlockData();
                    half.setHalf(halves[dy]);
                    shape.set(x, ground + 1 + dy, z, half);
                }
                placed++;
            }
        }
        return placed;
    }

    /**
     * For every camera band, the rect spanning the band and its viewpoint's start: the ground a band camera looks across
     * at the actor, where long grass would stand in front of the lens.
     */
    static List<DemoSite.Rect> sightLines(DemoSite site) {
        List<DemoSite.Rect> lines = new ArrayList<>();
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            int x = viewpoint.at().x();
            int z = viewpoint.at().z();
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                DemoSite.Rect rect = band.rect();
                lines.add(new DemoSite.Rect(Math.min(rect.x1(), x), Math.min(rect.z1(), z), Math.max(rect.x2(), x), Math.max(rect.z2(), z)));
            }
        }
        return lines;
    }

    private static boolean inside(List<DemoSite.Rect> rects, int x, int z) {
        for (DemoSite.Rect rect : rects) {
            if (rect.contains(x, z)) {
                return true;
            }
        }
        return false;
    }

    private static void clearPlant(SiteShaping shape, int x, int y, int z) {
        Block block = shape.block(x, y, z);
        if (SiteShaping.vegetation(block.getType())) {
            Block above = shape.block(x, y + 1, z);
            if (above.getBlockData() instanceof Bisected) {
                above.setType(Material.AIR, false);
            }
            block.setType(Material.AIR, false);
        }
    }

    // ---- fences and posts ----

    /**
     * A fence ring on a rect's border, one block above each column's ground, connected along the ring and stepping with
     * the ground. A gate goes at {@code gate} (a border cell) facing out of the side it sits on; null for none.
     */
    static int fenceRing(SiteShaping shape, DemoSite.Rect rect, Material fence, Material gateType, SiteShaping.Point gate) {
        List<SiteShaping.Point> ring = SiteShaping.ring(rect);
        for (SiteShaping.Point point : ring) {
            int y = shape.ground(point.x(), point.z()) + 1;
            clearPlant(shape, point.x(), y, point.z());
            clearPlant(shape, point.x(), y + 1, point.z());
            if (gate != null && gateType != null && point.equals(gate)) {
                Directional data = (Directional) gateType.createBlockData();
                data.setFacing(point.z() == rect.z2() ? BlockFace.SOUTH : point.z() == rect.z1() ? BlockFace.NORTH
                        : point.x() == rect.x1() ? BlockFace.WEST : BlockFace.EAST);
                shape.set(point.x(), y, point.z(), data);
                continue;
            }
            MultipleFacing data = (MultipleFacing) fence.createBlockData();
            boolean northSouth = point.x() == rect.x1() || point.x() == rect.x2();
            boolean eastWest = point.z() == rect.z1() || point.z() == rect.z2();
            data.setFace(BlockFace.WEST, eastWest && point.x() > rect.x1());
            data.setFace(BlockFace.EAST, eastWest && point.x() < rect.x2());
            data.setFace(BlockFace.NORTH, northSouth && point.z() > rect.z1());
            data.setFace(BlockFace.SOUTH, northSouth && point.z() < rect.z2());
            shape.set(point.x(), y, point.z(), data);
        }
        for (SiteShaping.Point point : ring) {
            connect(shape, point.x(), shape.ground(point.x(), point.z()) + 1, point.z(), fence);
        }
        return ring.size();
    }

    /**
     * The cells of a fence line through the corners (back to the first when {@code closed}), stepping only along x or z
     * so every post touches the next. Diagonal legs become a staircase of short runs, so a line drawn through a few
     * corners bends like a hand-built fence.
     */
    static List<SiteShaping.Point> fenceCells(List<SiteShaping.Point> corners, boolean closed) {
        List<SiteShaping.Point> cells = new ArrayList<>();
        int legs = closed ? corners.size() : corners.size() - 1;
        for (int index = 0; index < legs; index++) {
            SiteShaping.Point from = corners.get(index);
            SiteShaping.Point to = corners.get((index + 1) % corners.size());
            int x = from.x();
            int z = from.z();
            int dx = Math.abs(to.x() - x);
            int dz = Math.abs(to.z() - z);
            int sx = Integer.signum(to.x() - x);
            int sz = Integer.signum(to.z() - z);
            int error = dx - dz;
            while (x != to.x() || z != to.z()) {
                cells.add(new SiteShaping.Point(x, z));
                if (2 * error > -dz && x != to.x()) {
                    error -= dz;
                    x += sx;
                } else {
                    error += dx;
                    z += sz;
                }
            }
        }
        if (!closed) {
            cells.add(corners.get(corners.size() - 1));
        }
        return cells;
    }

    /**
     * A fence through the corners ({@link #fenceCells}), one block above each column's ground so it rides the ground,
     * with a gate at the line cell nearest each of {@code gates}, hung across the line. Returns the line cells.
     */
    static List<SiteShaping.Point> fenceLine(SiteShaping shape, List<SiteShaping.Point> corners, boolean closed, Material fence,
            Material gateType, List<SiteShaping.Point> gates) {
        List<SiteShaping.Point> cells = fenceCells(corners, closed);
        List<Integer> gateIndices = new ArrayList<>();
        for (SiteShaping.Point gate : gates) {
            int best = 0;
            for (int index = 1; index < cells.size(); index++) {
                SiteShaping.Point cell = cells.get(index);
                SiteShaping.Point current = cells.get(best);
                if (Math.hypot(cell.x() - gate.x(), cell.z() - gate.z()) < Math.hypot(current.x() - gate.x(), current.z() - gate.z())) {
                    best = index;
                }
            }
            gateIndices.add(best);
        }
        int[] heights = new int[cells.size()];
        for (int index = 0; index < cells.size(); index++) {
            SiteShaping.Point point = cells.get(index);
            int y = shape.ground(point.x(), point.z()) + 1;
            heights[index] = y;
            clearPlant(shape, point.x(), y, point.z());
            clearPlant(shape, point.x(), y + 1, point.z());
            if (gateIndices.contains(index)) {
                SiteShaping.Point before = cells.get(Math.floorMod(index - 1, cells.size()));
                SiteShaping.Point after = cells.get((index + 1) % cells.size());
                Directional data = (Directional) gateType.createBlockData();
                data.setFacing(before.z() == after.z() ? BlockFace.SOUTH : BlockFace.EAST);
                shape.set(point.x(), y, point.z(), data);
            } else {
                shape.set(point.x(), y, point.z(), fence.createBlockData());
            }
        }
        for (int index = 0; index < cells.size(); index++) {
            connect(shape, cells.get(index).x(), heights[index], cells.get(index).z(), fence);
        }
        return cells;
    }

    /** Recomputes a fence's faces from its four neighbours at the same height (fences, gates and full blocks connect). */
    static void connect(SiteShaping shape, int x, int y, int z, Material fence) {
        Block block = shape.block(x, y, z);
        if (!(block.getBlockData() instanceof MultipleFacing data) || block.getType() != fence) {
            return;
        }
        BlockFace[] faces = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        for (BlockFace face : faces) {
            Block next = shape.block(x + face.getModX(), y, z + face.getModZ());
            Material type = next.getType();
            boolean joins = type == fence || Tag.FENCE_GATES.isTagged(type) || type.isOccluding();
            data.setFace(face, joins);
        }
        block.setBlockData(data, false);
    }

    // ---- block data ----

    static BlockData axis(Material type, org.bukkit.Axis axis) {
        BlockData data = type.createBlockData();
        if (data instanceof Orientable orientable) {
            orientable.setAxis(axis);
        }
        return data;
    }

    static BlockData stairs(Material type, BlockFace facing, boolean upsideDown) {
        Stairs data = (Stairs) type.createBlockData();
        data.setFacing(facing);
        data.setHalf(upsideDown ? Bisected.Half.TOP : Bisected.Half.BOTTOM);
        return data;
    }

    static BlockData slab(Material type, boolean top) {
        Slab data = (Slab) type.createBlockData();
        data.setType(top ? Slab.Type.TOP : Slab.Type.BOTTOM);
        return data;
    }

    static BlockData hangingLantern() {
        Lantern lantern = (Lantern) Material.LANTERN.createBlockData();
        lantern.setHanging(true);
        return lantern;
    }

    static void fill(SiteShaping shape, int x1, int y1, int z1, int x2, int y2, int z2, BlockData data) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++) {
            for (int y = Math.min(y1, y2); y <= Math.max(y1, y2); y++) {
                for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) {
                    shape.set(x, y, z, data);
                }
            }
        }
    }

    // ---- acceptance numbers ----

    /**
     * Logs the field lane's measurements of the common checks that the dresser can see (S2, S4, S6, S7, S8 leftovers,
     * S14) as {@code FIELD_CHECK <site> <id> ...} lines, so a lane run can record them before the survey lane's checks land.
     */
    /** Swaps the ore in every work zone for stone, so the zones hold none whichever clean-out runs after the dresser. */
    static int clearOres(SiteShaping shape) {
        int changed = 0;
        for (DemoSite.Box zone : shape.site().workZones()) {
            changed += shape.replaceOres(zone, Material.STONE.createBlockData());
        }
        return changed;
    }

    static void report(SiteShaping shape) {
        DemoSite site = shape.site();
        String id = site.id();
        for (DemoSite.Pad pad : site.pads()) {
            int bad = 0;
            String first = "";
            for (int x = pad.rect().x1(); x <= pad.rect().x2(); x++) {
                for (int z = pad.rect().z1(); z <= pad.rect().z2(); z++) {
                    Block top = shape.block(x, pad.y() - 1, z);
                    boolean ok = top.getType().isSolid() && !Tag.LEAVES.isTagged(top.getType()) && !Tag.LOGS.isTagged(top.getType()) && !top.isLiquid();
                    for (int y = pad.y(); y < pad.y() + pad.clear() && ok; y++) {
                        Block cell = shape.block(x, y, z);
                        ok = cell.isPassable() && !cell.isLiquid();
                    }
                    if (!ok) {
                        bad++;
                        if (first.isEmpty()) {
                            first = x + "," + z + " top=" + top.getType().getKey().getKey();
                        }
                    }
                }
            }
            LOG.info("FIELD_CHECK " + id + " S2 bad=" + bad + (bad > 0 ? " first=" + first : ""));
        }
        int bandBad = 0;
        String bandFirst = "";
        for (DemoSite.CameraBand band : site.cameraBands()) {
            for (int x = band.rect().x1(); x <= band.rect().x2(); x++) {
                for (int z = band.rect().z1(); z <= band.rect().z2(); z++) {
                    for (int y = band.y1(); y <= band.y2(); y++) {
                        Material type = shape.block(x, y, z).getType();
                        boolean ok = type.isAir() || type == Material.WATER || y == band.y1() && (type == Material.SHORT_GRASS || type == Material.FERN || Tag.SMALL_FLOWERS.isTagged(type));
                        if (!ok) {
                            bandBad++;
                            if (bandFirst.isEmpty()) {
                                bandFirst = x + "," + y + "," + z + " " + type.getKey().getKey();
                            }
                        }
                    }
                }
            }
        }
        LOG.info("FIELD_CHECK " + id + " S4 bad=" + bandBad + (bandBad > 0 ? " first=" + bandFirst : ""));
        DemoSite.Pad home = site.homePad();
        double north = view(shape, 0.5, home.y() + 1.62, 0.5, 180);
        double west = view(shape, 10.5, home.y() + 2.4, 0.5, 90);
        LOG.info("FIELD_CHECK " + id + " S6 median=" + north + " want=" + site.views().north().min() + ".." + site.views().north().max()
                + " hits=" + hits(shape, 0.5, home.y() + 1.62, 0.5, 180));
        LOG.info("FIELD_CHECK " + id + " S7 median=" + west + " want=" + site.views().west().min() + ".." + site.views().west().max());
        int leftovers = 0;
        Map<String, Integer> kinds = new java.util.TreeMap<>();
        for (DemoSite.Box zone : site.workZones()) {
            for (int x = zone.x1(); x <= zone.x2(); x++) {
                for (int z = zone.z1(); z <= zone.z2(); z++) {
                    for (int y = zone.y1(); y <= zone.y2(); y++) {
                        Material type = shape.block(x, y, z).getType();
                        if (Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type) || SiteShaping.ore(type) || Tag.CROPS.isTagged(type) || type == Material.WATER || type == Material.LAVA) {
                            leftovers++;
                            kinds.merge(type.getKey().getKey() + "@" + x + "," + y + "," + z, 1, Integer::sum);
                        }
                    }
                }
            }
        }
        LOG.info("FIELD_CHECK " + id + " S8 leftovers=" + leftovers + " (the work-zone clean-out removes these) " + kinds.keySet().stream().limit(12).toList());
        int lights = 0;
        DemoSite.Box box = site.box();
        for (int x = box.x1() - 8; x <= box.x2() + 8; x++) {
            for (int z = box.z1() - 8; z <= box.z2() + 8; z++) {
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (type == Material.LANTERN || type == Material.TORCH || type == Material.WALL_TORCH || type == Material.CAMPFIRE) {
                        lights++;
                    }
                }
            }
        }
        LOG.info("FIELD_CHECK " + id + " S14 lights=" + lights + " night=" + (site.night() == null ? "none" : String.valueOf(site.night().lights()).toLowerCase(Locale.ROOT)));
        grid(shape, box.x1() - 30, box.z1() - 16, box.x2() + 30, box.z2() + 16);
    }

    /** Logs the dressed ground as rows of characters: 0..9 for heights, a..i for -1..-9, ~ for water, T under a tree. */
    private static void grid(SiteShaping shape, int x1, int z1, int x2, int z2) {
        String id = shape.site().id();
        for (int z = z1; z <= z2; z++) {
            StringBuilder row = new StringBuilder();
            for (int x = x1; x <= x2; x++) {
                int ground = shape.ground(x, z);
                int surface = shape.surface(x, z);
                Material above = shape.block(x, ground + 1, z).getType();
                char cell;
                if (surface > ground) {
                    cell = '~';
                } else if (Tag.LOGS.isTagged(above)) {
                    cell = 'T';
                } else if (ground >= 0) {
                    cell = ground > 9 ? '+' : (char) ('0' + ground);
                } else {
                    cell = ground < -9 ? '-' : (char) ('a' - 1 - ground);
                }
                row.append(cell);
            }
            LOG.info("FIELD_GRID " + id + " " + x1 + " " + z + " " + row);
        }
    }

    /** The first block each of the 13 backdrop rays hits, anchor-relative, as {@code distance:x,y,z:type}. */
    private static String hits(SiteShaping shape, double x, double y, double z, float centre) {
        DemoSite.Cell anchor = shape.anchor();
        Location eye = new Location(shape.world(), anchor.x() + x, anchor.y() + y, anchor.z() + z);
        List<String> parts = new ArrayList<>();
        for (int step = 0; step < 13; step++) {
            double yaw = Math.toRadians(centre - 30 + step * 5);
            Vector direction = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
            RayTraceResult result = shape.world().rayTraceBlocks(eye, direction, RAY_REACH, FluidCollisionMode.ALWAYS, true);
            if (result == null || result.getHitBlock() == null) {
                parts.add("miss");
                continue;
            }
            Block block = result.getHitBlock();
            parts.add(Math.round(result.getHitPosition().distance(eye.toVector())) + ":" + (block.getX() - anchor.x()) + ","
                    + (block.getY() - anchor.y()) + "," + (block.getZ() - anchor.z()) + ":" + block.getType().getKey().getKey());
        }
        return String.join(" ", parts);
    }

    /** Median first-hit distance of 13 level rays at yaw centre-30..centre+30 step 5 (S6/S7); a miss counts 191. */
    static double view(SiteShaping shape, double x, double y, double z, float centre) {
        World world = shape.world();
        DemoSite.Cell anchor = shape.anchor();
        Location eye = new Location(world, anchor.x() + x, anchor.y() + y, anchor.z() + z);
        double[] hits = new double[13];
        for (int step = 0; step < 13; step++) {
            double yaw = Math.toRadians(centre - 30 + step * 5);
            Vector direction = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
            RayTraceResult result = world.rayTraceBlocks(eye, direction, RAY_REACH, FluidCollisionMode.ALWAYS, true);
            hits[step] = result == null ? RAY_MISS : result.getHitPosition().distance(eye.toVector());
        }
        Arrays.sort(hits);
        return Math.round(hits[6] * 10) / 10.0;
    }
}
