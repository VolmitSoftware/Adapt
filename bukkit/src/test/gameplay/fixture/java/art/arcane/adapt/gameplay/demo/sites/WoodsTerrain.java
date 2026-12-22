package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSets;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Lantern;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Slab;

/**
 * Shaping shared by the forest, meadow-birch and meadow-flower dressers: whole-tree removal with vanilla leaf decay and a
 * record of where each tree stood, terrain capped under cameras, flower drifts by species, and the woodland props a
 * player leaves behind (stumps where trees were cut, a fallen trunk, a staggered log stack, a boulder), and the trees
 * behind each viewpoint that fill its band cameras' sky.
 * Coordinates are anchor-relative; every choice comes from a seed.
 */
final class WoodsTerrain {
    private static final int LEAF_REACH = 6;
    private static final int TREE_LIMIT = 400;
    private static final int DECAY_MARGIN = 12;
    private static final int CANOPY_HEIGHT = 32;
    private static final int CLEAR_PASSES = 6;
    private static final int OWNER_SEARCH = 5;
    private static final int STAND_RADIUS = 2;
    private static final double EYE = 1.62;
    private static final double BAND_DISTANCE = 6.0;
    /** The open sets of world.json; their entries hash over every hashed viewpoint. */
    static final List<String> OPEN_SETS = List.of("arena", "sparring", "taming-field");
    private static final Set<Material> TALL_FLOWERS = Set.of(Material.SUNFLOWER, Material.LILAC, Material.ROSE_BUSH, Material.PEONY,
            Material.PITCHER_PLANT);
    private static final int SOFTEN_PASSES = 2;
    private static final double SOFTEN_WAVE = 3.4;
    private static final double SOFTEN_HIGH = 0.58;
    private static final double SOFTEN_LOW = 0.42;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final List<Material> FACE = List.of(Material.COARSE_DIRT, Material.DIRT, Material.ROOTED_DIRT, Material.DIRT,
            Material.ANDESITE, Material.STONE, Material.TUFF, Material.MOSSY_COBBLESTONE);
    private static final double LIP_BUSH = 0.07;
    private static final double LIP_TALL = 0.3;
    private static final double LIP_FERN = 0.45;
    private static final BlockData LANTERN = Material.LANTERN.createBlockData();
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private WoodsTerrain() {
    }

    /** A relative cell, hashable for the flood fills. */
    record Cell(int x, int y, int z) {
        Cell step(int dx, int dy, int dz) {
            return new Cell(x + dx, y + dy, z + dz);
        }
    }

    /** A relative box that must end up free of logs and leaves (a pad's work zone, a camera band). */
    record Keep(DemoSite.Rect rect, int y1, int y2) {
    }

    /** Where a felled tree stood: its lowest log cell and its wood. */
    record Felled(int x, int y, int z, Material wood) {
    }

    static boolean log(Material type) {
        return Tag.LOGS.isTagged(type);
    }

    static boolean leaf(Material type) {
        return Tag.LEAVES.isTagged(type);
    }

    /** The site box's columns grown by {@code grow}. */
    static DemoSite.Rect area(DemoSite site, int grow) {
        DemoSite.Box box = site.box();
        return new DemoSite.Rect(box.x1() - grow, box.z1() - grow, box.x2() + grow, box.z2() + grow);
    }

    /**
     * The sets that can be built at a viewpoint: those the site file assigns there, every spread or open set at a hashed
     * viewpoint, and the rest where the stable hash of their name puts them (CONTRACT-STAGE 10.5).
     */
    static List<String> setsAt(DemoSite site, DemoSite.Viewpoint viewpoint) {
        List<String> names = new ArrayList<>(site.sets());
        if (!site.skills().isEmpty()) {
            names.addAll(OPEN_SETS);
        }
        List<String> here = new ArrayList<>();
        for (String name : names) {
            String explicit = site.assign().get(name);
            boolean hashedEverywhere = OPEN_SETS.contains(name) || site.spread().contains(name);
            boolean lands = explicit != null ? explicit.equals(viewpoint.id())
                    : hashedEverywhere ? viewpoint.hashed() : site.assignment(name, null, false).viewpoint().id().equals(viewpoint.id());
            if (lands) {
                here.add(name);
            }
        }
        return here;
    }

    /** A set's camera pose, or null for a set the registry does not know or whose camera depends on the world (the Iris tree). */
    static DemoSet.Pose camera(String set) {
        try {
            return DemoSets.get(set).camera();
        } catch (RuntimeException unplaced) {
            return null;
        }
    }

    /** A set's actor start, or the default start for a set the registry does not know or cannot place yet. */
    static DemoSet.Pose start(String set) {
        try {
            return DemoSets.get(set).actorStart();
        } catch (RuntimeException unplaced) {
            return new DemoSet.Pose(0.5, 0, 0.5, 180f, 0f);
        }
    }

    /**
     * Where the set cameras of a viewpoint stand and look: a box of {@link #STAND_RADIUS} round every camera that can be
     * built there, and the cells along its sightline to the actor's eye. Trees stay everywhere else, so the clearing is
     * only as wide as the cameras need.
     */
    static List<Keep> cameraStands(DemoSite site, DemoSite.Viewpoint viewpoint) {
        List<Keep> stands = new ArrayList<>();
        DemoSite.Cell at = viewpoint.at();
        for (String name : setsAt(site, viewpoint)) {
            DemoSet.Pose camera = camera(name);
            if (camera == null) {
                continue;
            }
            DemoSet.Pose actor = start(name);
            double cx = at.x() + camera.x();
            double cy = at.y() + camera.y();
            double cz = at.z() + camera.z();
            int bx = (int) Math.floor(cx);
            int by = (int) Math.floor(cy);
            int bz = (int) Math.floor(cz);
            stands.add(new Keep(new DemoSite.Rect(bx - STAND_RADIUS, bz - STAND_RADIUS, bx + STAND_RADIUS, bz + STAND_RADIUS), by - STAND_RADIUS,
                    by + STAND_RADIUS));
            double ex = at.x() + actor.x();
            double ey = at.y() + actor.y() + EYE;
            double ez = at.z() + actor.z();
            double length = Math.sqrt((ex - cx) * (ex - cx) + (ey - cy) * (ey - cy) + (ez - cz) * (ez - cz));
            for (double t = 0; t <= length; t += 0.5) {
                int lx = (int) Math.floor(cx + (ex - cx) * t / length);
                int ly = (int) Math.floor(cy + (ey - cy) * t / length);
                int lz = (int) Math.floor(cz + (ez - cz) * t / length);
                stands.add(new Keep(new DemoSite.Rect(lx - 1, lz - 1, lx + 1, lz + 1), ly - 1, ly + 2));
            }
        }
        return stands;
    }

    /**
     * Columns beyond a viewpoint's start as one of its band cameras sees it: from {@code near} to {@code far} columns out,
     * within {@code halfAngle} radians of the line from the band centre through the start, minus every keep box grown by
     * {@code margin} so no canopy reaches a work zone, a band or a camera stand.
     */
    static SiteShaping.Mask behind(DemoSite site, DemoSite.Viewpoint viewpoint, DemoSite.CameraBand band, int near, int far, double halfAngle,
            int margin) {
        DemoSite.Cell at = viewpoint.at();
        double awayX = at.x() + 0.5 - (band.rect().x1() + band.rect().x2() + 1) / 2.0;
        double awayZ = at.z() + 0.5 - (band.rect().z1() + band.rect().z2() + 1) / 2.0;
        return sector(site, at, awayX, awayZ, near, far, halfAngle, margin);
    }

    /** The same sector north of a viewpoint's start, where every actor faces: what the first-person frames look at. */
    static SiteShaping.Mask ahead(DemoSite site, DemoSite.Viewpoint viewpoint, int near, int far, double halfAngle, int margin) {
        return sector(site, viewpoint.at(), 0.0, -1.0, near, far, halfAngle, margin);
    }

    private static SiteShaping.Mask sector(DemoSite site, DemoSite.Cell at, double dirX, double dirZ, int near, int far, double halfAngle,
            int margin) {
        double length = Math.hypot(dirX, dirZ);
        double awayX = dirX / length;
        double awayZ = dirZ / length;
        SiteShaping.Mask mask = new SiteShaping.Mask(new DemoSite.Rect(at.x() - far, at.z() - far, at.x() + far, at.z() + far));
        double cone = Math.cos(halfAngle);
        for (int x = at.x() - far; x <= at.x() + far; x++) {
            for (int z = at.z() - far; z <= at.z() + far; z++) {
                double rx = x - at.x();
                double rz = z - at.z();
                double distance = Math.hypot(rx, rz);
                if (distance >= near && distance <= far && (rx * awayX + rz * awayZ) / distance >= cone) {
                    mask.put(x, z, true);
                }
            }
        }
        for (Keep box : keeps(site)) {
            mask.minus(box.rect().grow(margin));
        }
        return mask;
    }

    /** Boxes no tree may reach into: every pad's work zone, every camera band and every set camera's stand and sightline. */
    static List<Keep> keeps(DemoSite site) {
        List<Keep> keep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            DemoSite.Box zone = DemoSite.workZone(pad);
            keep.add(new Keep(new DemoSite.Rect(zone.x1(), zone.z1(), zone.x2(), zone.z2()), zone.y1(), zone.y2()));
        }
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                keep.add(new Keep(band.rect(), band.y1() - 1, band.y2() + 1));
                keep.addAll(bandSight(viewpoint, band));
            }
            keep.addAll(cameraStands(site, viewpoint));
        }
        return keep;
    }

    /** The cells between a band camera's eye (6 out toward the band centre) and the actor's chest at the viewpoint start. */
    static List<Keep> bandSight(DemoSite.Viewpoint viewpoint, DemoSite.CameraBand band) {
        List<Keep> sight = new ArrayList<>();
        DemoSite.Cell at = viewpoint.at();
        double sx = at.x() + 0.5;
        double sz = at.z() + 0.5;
        double dx = (band.rect().x1() + band.rect().x2() + 1) / 2.0 - sx;
        double dz = (band.rect().z1() + band.rect().z2() + 1) / 2.0 - sz;
        double length = Math.hypot(dx, dz);
        int y = at.y();
        for (double t = 0; t <= BAND_DISTANCE + 1.0; t += 0.5) {
            int x = (int) Math.floor(sx + dx * t / length);
            int z = (int) Math.floor(sz + dz * t / length);
            sight.add(new Keep(new DemoSite.Rect(x - 1, z - 1, x + 1, z + 1), y, y + 3));
        }
        return sight;
    }

    /**
     * Lowers the ground under every set camera, along its sightline to the actor and along every band sightline, to just
     * below the line, climbing back two columns out, so a camera on a rise looks over the slope instead of into it. The
     * ground under a camera ends two blocks below its eye, since the audit counts an eye over a solid cell as buried.
     */
    static void seatCameras(SiteShaping shape, DemoSite site) {
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                for (Keep keep : bandSight(viewpoint, band)) {
                    capGround(shape, keep.rect(), keep.y1() - 1, 2);
                }
            }
            for (Keep keep : cameraStands(site, viewpoint)) {
                capGround(shape, keep.rect(), keep.y1(), 2);
            }
        }
    }

    /** Every set camera stand and band sightline of the site as flat rects, for masks that must leave them alone. */
    static List<DemoSite.Rect> cameraRects(DemoSite site) {
        List<DemoSite.Rect> rects = new ArrayList<>();
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            for (DemoSite.CameraBand band : viewpoint.cameraBands()) {
                rects.add(band.rect());
                for (Keep keep : bandSight(viewpoint, band)) {
                    rects.add(keep.rect());
                }
            }
            for (Keep keep : cameraStands(site, viewpoint)) {
                rects.add(keep.rect());
            }
        }
        return rects;
    }

    /**
     * Fells every tree with a log in a column of {@code clearing} between {@code y1} and {@code y2}, then every tree
     * whose wood or canopy still reaches into a {@code keep} box, and lets the orphaned leaves decay as vanilla would.
     * Trees at the clearing edge keep their canopies. Returns where each felled tree stood.
     */
    static List<Felled> fell(SiteShaping shape, SiteShaping.Mask clearing, int y1, int y2, List<Keep> keep) {
        List<Felled> felled = new ArrayList<>();
        Set<Cell> logs = new HashSet<>();
        for (SiteShaping.Point point : clearing.points()) {
            for (int y = y1; y <= y2; y++) {
                Cell start = new Cell(point.x(), y, point.z());
                if (log(shape.block(point.x(), y, point.z()).getType()) && !logs.contains(start)) {
                    Set<Cell> tree = tree(shape, start);
                    felled.add(base(shape, tree));
                    logs.addAll(tree);
                    break;
                }
            }
        }
        DemoSite.Rect reach = clearing.bounds();
        for (Keep box : keep) {
            reach = union(reach, box.rect());
        }
        int bottom = Math.min(y1, lowest(keep));
        int top = Math.max(y2, highest(keep)) + CANOPY_HEIGHT;
        cut(shape, logs);
        decay(shape, reach.grow(DECAY_MARGIN), bottom, top);
        for (int pass = 0; pass < CLEAR_PASSES; pass++) {
            Set<Cell> more = new HashSet<>();
            List<Cell> stray = new ArrayList<>();
            for (Keep box : keep) {
                for (int x = box.rect().x1(); x <= box.rect().x2(); x++) {
                    for (int z = box.rect().z1(); z <= box.rect().z2(); z++) {
                        for (int y = box.y1(); y <= box.y2(); y++) {
                            Material type = shape.block(x, y, z).getType();
                            if (log(type) && !more.contains(new Cell(x, y, z))) {
                                Set<Cell> tree = tree(shape, new Cell(x, y, z));
                                felled.add(base(shape, tree));
                                more.addAll(tree);
                            } else if (leaf(type)) {
                                Cell owner = owner(shape, new Cell(x, y, z));
                                if (owner == null) {
                                    stray.add(new Cell(x, y, z));
                                } else if (!more.contains(owner)) {
                                    Set<Cell> tree = tree(shape, owner);
                                    felled.add(base(shape, tree));
                                    more.addAll(tree);
                                }
                            }
                        }
                    }
                }
            }
            if (more.isEmpty() && stray.isEmpty()) {
                break;
            }
            cut(shape, more);
            for (Cell cell : stray) {
                shape.set(cell.x(), cell.y(), cell.z(), Material.AIR);
            }
            decay(shape, reach.grow(DECAY_MARGIN), bottom, top);
        }
        return felled;
    }

    private static int lowest(List<Keep> keep) {
        int low = Integer.MAX_VALUE;
        for (Keep box : keep) {
            low = Math.min(low, box.y1());
        }
        return low;
    }

    private static int highest(List<Keep> keep) {
        int high = Integer.MIN_VALUE;
        for (Keep box : keep) {
            high = Math.max(high, box.y2());
        }
        return high;
    }

    private static Felled base(SiteShaping shape, Set<Cell> tree) {
        Cell lowest = null;
        for (Cell cell : tree) {
            if (lowest == null || cell.y() < lowest.y()) {
                lowest = cell;
            }
        }
        return new Felled(lowest.x(), lowest.y(), lowest.z(), shape.block(lowest.x(), lowest.y(), lowest.z()).getType());
    }

    private static DemoSite.Rect union(DemoSite.Rect a, DemoSite.Rect b) {
        return new DemoSite.Rect(Math.min(a.x1(), b.x1()), Math.min(a.z1(), b.z1()), Math.max(a.x2(), b.x2()), Math.max(a.z2(), b.z2()));
    }

    /** The logs connected to a log (26-neighbourhood), so branches of big oaks go with their trunk. */
    private static Set<Cell> tree(SiteShaping shape, Cell start) {
        Set<Cell> found = new HashSet<>();
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        queue.add(start);
        found.add(start);
        while (!queue.isEmpty() && found.size() < TREE_LIMIT) {
            Cell cell = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        Cell next = cell.step(dx, dy, dz);
                        if (!found.contains(next) && log(shape.block(next.x(), next.y(), next.z()).getType())) {
                            found.add(next);
                            queue.add(next);
                        }
                    }
                }
            }
        }
        return found;
    }

    /** The nearest log a leaf could belong to, or null. */
    private static Cell owner(SiteShaping shape, Cell leaf) {
        Cell best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int dx = -OWNER_SEARCH; dx <= OWNER_SEARCH; dx++) {
            for (int dy = -OWNER_SEARCH; dy <= 1; dy++) {
                for (int dz = -OWNER_SEARCH; dz <= OWNER_SEARCH; dz++) {
                    int distance = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    if (distance < bestDistance && log(shape.block(leaf.x() + dx, leaf.y() + dy, leaf.z() + dz).getType())) {
                        bestDistance = distance;
                        best = leaf.step(dx, dy, dz);
                    }
                }
            }
        }
        return best;
    }

    private static void cut(SiteShaping shape, Set<Cell> logs) {
        for (Cell cell : logs) {
            Block block = shape.block(cell.x(), cell.y(), cell.z());
            Block below = shape.block(cell.x(), cell.y() - 1, cell.z());
            block.setType(Material.AIR, false);
            if (below.getType() == Material.DIRT || below.getType() == Material.ROOTED_DIRT) {
                below.setType(Material.GRASS_BLOCK, false);
            }
        }
    }

    /**
     * Vanilla leaf decay over a region: a natural leaf more than six steps (through leaves) from any log goes, along with
     * what hung on it, and every kept natural leaf gets its true distance so nothing decays later. Leaves on the region's
     * rim count as reached, so trees outside the region keep their canopies.
     */
    static void decay(SiteShaping shape, DemoSite.Rect region, int y1, int y2) {
        Map<Cell, Integer> distance = new HashMap<>();
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        List<Cell> leaves = new ArrayList<>();
        for (int x = region.x1(); x <= region.x2(); x++) {
            for (int z = region.z1(); z <= region.z2(); z++) {
                boolean rim = x == region.x1() || x == region.x2() || z == region.z1() || z == region.z2();
                for (int y = y1; y <= y2; y++) {
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    Cell cell = new Cell(x, y, z);
                    if (log(type)) {
                        distance.put(cell, 0);
                        queue.add(cell);
                    } else if (leaf(type)) {
                        leaves.add(cell);
                        boolean persistent = block.getBlockData() instanceof Leaves data && data.isPersistent();
                        if (rim || persistent) {
                            distance.put(cell, 0);
                            queue.add(cell);
                        }
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            Cell cell = queue.poll();
            int next = distance.get(cell) + 1;
            if (next > LEAF_REACH) {
                continue;
            }
            for (int[] face : FACES) {
                Cell neighbour = cell.step(face[0], face[1], face[2]);
                if (neighbour.x() < region.x1() || neighbour.x() > region.x2() || neighbour.z() < region.z1() || neighbour.z() > region.z2()
                        || neighbour.y() < y1 || neighbour.y() > y2 || distance.containsKey(neighbour)) {
                    continue;
                }
                if (leaf(shape.block(neighbour.x(), neighbour.y(), neighbour.z()).getType())) {
                    distance.put(neighbour, next);
                    queue.add(neighbour);
                }
            }
        }
        for (Cell cell : leaves) {
            Block block = shape.block(cell.x(), cell.y(), cell.z());
            Integer steps = distance.get(cell);
            if (steps == null) {
                block.setType(Material.AIR, false);
                Block under = shape.block(cell.x(), cell.y() - 1, cell.z());
                if (under.getType() == Material.VINE || under.getType() == Material.BEE_NEST) {
                    under.setType(Material.AIR, false);
                }
            } else if (block.getBlockData() instanceof Leaves data && !data.isPersistent() && steps > 0) {
                data.setDistance(steps);
                block.setBlockData(data, false);
            }
        }
    }

    /**
     * Lowers the ground of every column in the rect whose top block is above {@code maxTop}, and of the ring of
     * {@code edge} columns outside it, so the ground climbs back to its natural height one block per column: a camera
     * stand becomes a dip in the slope rather than a cut. The top keeps a soil surface. Returns columns changed.
     */
    static int capGround(SiteShaping shape, DemoSite.Rect rect, int maxTop, int edge) {
        int changed = 0;
        DemoSite.Rect reach = rect.grow(edge);
        for (int x = reach.x1(); x <= reach.x2(); x++) {
            for (int z = reach.z1(); z <= reach.z2(); z++) {
                int distance = rect.contains(x, z) ? 0 : Math.max(Math.max(rect.x1() - x, x - rect.x2()), Math.max(rect.z1() - z, z - rect.z2()));
                int natural = shape.ground(x, z);
                int target = maxTop + distance;
                if (natural <= target) {
                    continue;
                }
                Material surface = shape.block(x, natural, z).getType();
                for (int y = target + 1; y <= natural + 2; y++) {
                    Block block = shape.block(x, y, z);
                    if (!block.getType().isAir() && !log(block.getType()) && !leaf(block.getType())) {
                        block.setType(Material.AIR, false);
                    }
                }
                Block top = shape.block(x, target, z);
                boolean soil = surface == Material.GRASS_BLOCK || surface == Material.PODZOL || surface == Material.COARSE_DIRT || surface == Material.DIRT;
                top.setType(soil ? surface : Material.GRASS_BLOCK, false);
                changed++;
            }
        }
        return changed;
    }

    /** Whether a column takes a plant: grass, podzol, moss or coarse dirt with two free cells above. */
    static boolean plantable(SiteShaping shape, int x, int z) {
        int ground = shape.ground(x, z);
        Material soil = shape.block(x, ground, z).getType();
        if (soil != Material.GRASS_BLOCK && soil != Material.PODZOL && soil != Material.COARSE_DIRT && soil != Material.MOSS_BLOCK) {
            return false;
        }
        Material above = shape.block(x, ground + 1, z).getType();
        return (above.isAir() || SiteShaping.lowPlant(above) || above == Material.TALL_GRASS) && shape.block(x, ground + 2, z).getType().isAir();
    }

    /** Puts a one-block plant on a column's ground, replacing grass tufts. */
    static void plant(SiteShaping shape, int x, int z, BlockData plant) {
        int ground = shape.ground(x, z);
        clearTall(shape, x, ground + 1, z);
        shape.set(x, ground + 1, z, plant);
    }

    /** Puts a two-block plant (tall flower, tall grass, large fern) on a column's ground. */
    static void plantTall(SiteShaping shape, int x, int z, Material plant) {
        int ground = shape.ground(x, z);
        clearTall(shape, x, ground + 1, z);
        shape.set(x, ground + 1, z, plant.createBlockData("[half=lower]"));
        shape.set(x, ground + 2, z, plant.createBlockData("[half=upper]"));
    }

    private static void clearTall(SiteShaping shape, int x, int y, int z) {
        Material type = shape.block(x, y, z).getType();
        if (type == Material.TALL_GRASS || type == Material.LARGE_FERN || TALL_FLOWERS.contains(type)) {
            shape.set(x, y + 1, z, Material.AIR);
        }
    }

    /**
     * Replaces two-block plants in the rect (relative y band) with their one-block form, so camera stands and the
     * working ground keep only tufts and small flowers. Returns cells changed.
     */
    static int lowerTallPlants(SiteShaping shape, DemoSite.Rect rect, int y1, int y2) {
        int changed = 0;
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                for (int y = y1; y <= y2; y++) {
                    Block block = shape.block(x, y, z);
                    Material type = block.getType();
                    if (type == Material.TALL_GRASS || type == Material.LARGE_FERN || TALL_FLOWERS.contains(type)
                            || type == Material.SWEET_BERRY_BUSH) {
                        boolean lower = block.getBlockData().getAsString().contains("half=lower") || type == Material.SWEET_BERRY_BUSH;
                        if (lower) {
                            block.setType(type == Material.LARGE_FERN ? Material.FERN : Material.SHORT_GRASS, false);
                        } else {
                            block.setType(Material.AIR, false);
                        }
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /** A bed block (wildflowers, pink petals, leaf litter) with a hashed count and facing. */
    static BlockData bed(Material type, long seed, int x, int z) {
        String[] facings = {"north", "east", "south", "west"};
        String amount = type == Material.LEAF_LITTER ? "segment_amount" : "flower_amount";
        int facing = (int) (NaturalPlan.hash(seed, x, z) * 4);
        int count = 1 + (int) (NaturalPlan.hash(seed ^ 0xBEDL, x, z) * 4);
        return type.createBlockData("[facing=" + facings[facing] + "," + amount + "=" + count + "]");
    }

    /**
     * Flowers in drifts the way a flower meadow grows them: the columns come from {@link NaturalPlan#drift} (a clump field
     * over x and z, never the height), a slow noise field picks the species so each drift is one or two kinds, and
     * {@code grassShare} of the columns get grass instead. Tall flowers only when {@code tall}. Returns plants placed.
     */
    static int drifts(SiteShaping shape, SiteShaping.Mask area, double density, double clump, List<Material> flowers, double grassShare,
            boolean tall, long seed) {
        int placed = 0;
        for (SiteShaping.Point point : NaturalPlan.drift(area, density, clump, seed)) {
            int x = point.x();
            int z = point.z();
            if (!plantable(shape, x, z)) {
                continue;
            }
            double roll = NaturalPlan.hash(seed ^ 0x6A55L, x, z);
            if (roll < grassShare) {
                if (roll < grassShare * 0.18 && tall) {
                    plantTall(shape, x, z, Material.TALL_GRASS);
                } else {
                    plant(shape, x, z, Material.SHORT_GRASS.createBlockData());
                }
                placed++;
                continue;
            }
            double kind = SiteShaping.noise(seed ^ 0x5EC1E5L, x / 15.0 + 0.4, z / 15.0 + 0.6) * 0.85
                    + NaturalPlan.hash(seed ^ 0x7A1L, x, z) * 0.15;
            Material flower = flowers.get(Math.min(flowers.size() - 1, (int) (kind * flowers.size())));
            boolean twoHigh = TALL_FLOWERS.contains(flower);
            if (twoHigh && !tall) {
                plant(shape, x, z, Material.SHORT_GRASS.createBlockData());
            } else if (twoHigh) {
                plantTall(shape, x, z, flower);
            } else if (flower == Material.WILDFLOWERS || flower == Material.PINK_PETALS) {
                plant(shape, x, z, bed(flower, seed, x, z));
            } else {
                plant(shape, x, z, flower.createBlockData());
            }
            placed++;
        }
        return placed;
    }

    /** A chopped stump where a felled tree stood: one log of its wood, sometimes a moss carpet or a mushroom on top. */
    static void stump(SiteShaping shape, Felled tree, long seed) {
        int ground = shape.ground(tree.x(), tree.z());
        Material wood = log(tree.wood()) ? tree.wood() : Material.OAK_LOG;
        clearTall(shape, tree.x(), ground + 1, tree.z());
        if (!shape.block(tree.x(), ground + 1, tree.z()).getType().isAir() && !SiteShaping.vegetation(shape.block(tree.x(), ground + 1, tree.z()).getType())) {
            return;
        }
        shape.set(tree.x(), ground + 1, tree.z(), wood);
        double roll = NaturalPlan.hash(seed ^ 0x57L, tree.x(), tree.z());
        if (roll < 0.35) {
            shape.set(tree.x(), ground + 2, tree.z(), Material.MOSS_CARPET);
        } else if (roll < 0.5) {
            shape.set(tree.x(), ground + 2, tree.z(), Material.BROWN_MUSHROOM);
        }
    }

    /**
     * A fallen trunk with its stump: the stump stands at (x, z), the trunk lies from beside it along x or z for
     * {@code length} logs, stepping one column sideways at {@code kink} so it reads as lying at an angle, each log on its
     * own column's ground. Moss carpet and mushrooms on some logs, a bush where the crown lay.
     */
    static void fallenTrunk(SiteShaping shape, int x, int z, int length, boolean alongX, int step, int kink, Material wood, long seed) {
        stump(shape, new Felled(x, shape.ground(x, z) + 1, z, wood), seed);
        Orientable data = (Orientable) wood.createBlockData();
        data.setAxis(alongX ? Axis.X : Axis.Z);
        int side = 0;
        for (int i = 1; i <= length; i++) {
            if (i == kink) {
                side = step;
            }
            int lx = alongX ? x + i : x + side;
            int lz = alongX ? z + side : z + i;
            int ground = shape.ground(lx, lz);
            clearTall(shape, lx, ground + 1, lz);
            shape.set(lx, ground + 1, lz, data);
            double roll = NaturalPlan.hash(seed ^ 0xFA11L, lx, lz);
            if (roll < 0.25) {
                shape.set(lx, ground + 2, lz, Material.MOSS_CARPET);
            } else if (roll < 0.35) {
                shape.set(lx, ground + 2, lz, Material.BROWN_MUSHROOM);
            } else if (roll < 0.4) {
                shape.set(lx, ground + 2, lz, Material.RED_MUSHROOM);
            }
        }
        int crownX = alongX ? x + length + 1 : x + side;
        int crownZ = alongX ? z + side : z + length + 1;
        if (plantable(shape, crownX, crownZ)) {
            plant(shape, crownX, crownZ, Material.BUSH.createBlockData());
        }
    }

    /**
     * A stack of cut logs lying along {@code alongX}: rows of hashed length (3 to 5) whose ends do not line up, a shorter
     * row on top, and a split log or two on the ground beside it.
     */
    static void logStack(SiteShaping shape, int x, int z, boolean alongX, int rows, Material wood, long seed) {
        Orientable data = (Orientable) wood.createBlockData();
        data.setAxis(alongX ? Axis.X : Axis.Z);
        int y = shape.ground(x, z) + 1;
        for (int row = 0; row < rows; row++) {
            int start = (int) (NaturalPlan.hash(seed ^ 0x570CL, row, x) * 2);
            int length = 3 + (int) (NaturalPlan.hash(seed ^ 0x570DL, row, z) * 3);
            for (int i = start; i < start + length; i++) {
                int lx = alongX ? x + i : x + row;
                int lz = alongX ? z + row : z + i;
                int ground = shape.ground(lx, lz);
                for (int fill = ground + 1; fill < y; fill++) {
                    shape.set(lx, fill, lz, Material.DIRT);
                }
                clearTall(shape, lx, y, lz);
                shape.set(lx, y, lz, data);
                if (row < rows - 1 && i > start && i < start + length - 1 && NaturalPlan.hash(seed ^ 0x570EL, lx, lz) < 0.7) {
                    shape.set(lx, y + 1, lz, data);
                }
            }
        }
        int spillX = alongX ? x - 1 : x + rows;
        int spillZ = alongX ? z + rows : z - 1;
        if (plantable(shape, spillX, spillZ)) {
            shape.set(spillX, shape.ground(spillX, spillZ) + 1, spillZ, data);
        }
    }

    /** A boulder half sunk into the ground: a lumpy blob of the given stones about {@code size} across, moss on top. */
    static void boulder(SiteShaping shape, int x, int z, int size, List<Material> stones, long seed) {
        int ground = shape.ground(x, z);
        double radius = size / 2.0;
        for (int dx = -size; dx <= size; dx++) {
            for (int dz = -size; dz <= size; dz++) {
                for (int dy = -1; dy <= size; dy++) {
                    double wobble = 0.75 + 0.5 * NaturalPlan.hash(seed ^ 0xB01DL, (x + dx) * 7 + dy, z + dz);
                    double d = Math.sqrt(dx * dx + dz * dz + (dy + 0.5) * (dy + 0.5) * 1.6);
                    if (d > radius * wobble) {
                        continue;
                    }
                    Material stone = stones.get((int) (NaturalPlan.hash(seed ^ 0xB02DL, (x + dx) * 13 + dy, z + dz) * stones.size()));
                    shape.set(x + dx, ground + dy, z + dz, stone);
                }
            }
        }
        for (int dx = -size; dx <= size; dx++) {
            for (int dz = -size; dz <= size; dz++) {
                int top = shape.ground(x + dx, z + dz);
                Material type = shape.block(x + dx, top, z + dz).getType();
                boolean stone = stones.contains(type);
                if (stone && shape.block(x + dx, top + 1, z + dz).getType().isAir() && NaturalPlan.hash(seed ^ 0xB03DL, x + dx, z + dz) < 0.45) {
                    shape.set(x + dx, top + 1, z + dz, Material.MOSS_CARPET);
                }
            }
        }
    }

    // ---- banks ----

    /**
     * Breaks the stepped look of grass slopes in the area. Vanilla soil steps are one block high and, round a levelled
     * pad or along a bluff, their lips run parallel for many columns. Over two passes each step lip retreats a block where
     * one slow noise field is high and its foot comes forward a block where the field is low, so contour lines wander
     * every few columns instead of running straight; single-column bumps and pits go; and where a column drops two or more
     * to a neighbour, the exposed face below its top turns to a seeded mix of coarse dirt, rooted dirt, andesite, tuff
     * and stone with moss, the way a cut bank weathers. Columns under trunks, in {@code keepOut} and outside the area stay.
     * Returns columns changed.
     */
    static int soften(SiteShaping shape, SiteShaping.Mask area, List<DemoSite.Rect> keepOut, long seed) {
        int changed = 0;
        for (int pass = 0; pass < SOFTEN_PASSES; pass++) {
            long passSeed = seed ^ (0x50F7E1L + pass * 0x9E3779B97F4A7C15L);
            Map<SiteShaping.Point, Integer> heights = new HashMap<>();
            List<SiteShaping.Point> free = new ArrayList<>();
            DemoSite.Rect bounds = area.bounds().grow(1);
            for (int x = bounds.x1(); x <= bounds.x2(); x++) {
                for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                    heights.put(new SiteShaping.Point(x, z), shape.ground(x, z));
                }
            }
            for (SiteShaping.Point point : area.points()) {
                if (!kept(keepOut, point.x(), point.z()) && soil(shape, point.x(), heights.get(point), point.z())) {
                    free.add(point);
                }
            }
            List<SiteShaping.Point> lower = new ArrayList<>();
            List<SiteShaping.Point> raise = new ArrayList<>();
            for (SiteShaping.Point point : free) {
                int h = heights.get(point);
                int lowerSides = 0;
                int higherSides = 0;
                int steps = 0;
                for (int[] side : SIDES) {
                    int n = heights.get(new SiteShaping.Point(point.x() + side[0], point.z() + side[1]));
                    lowerSides += n < h ? 1 : 0;
                    higherSides += n > h ? 1 : 0;
                    steps += Math.abs(n - h) == 1 ? 1 : 0;
                }
                double field = SiteShaping.noise(passSeed, point.x() / SOFTEN_WAVE + 0.17, point.z() / SOFTEN_WAVE + 0.71);
                if (lowerSides == 4 || lowerSides > 0 && higherSides == 0 && steps > 0 && field > SOFTEN_HIGH) {
                    lower.add(point);
                } else if (higherSides == 4 || higherSides > 0 && lowerSides == 0 && steps > 0 && field < SOFTEN_LOW) {
                    raise.add(point);
                }
            }
            for (SiteShaping.Point point : lower) {
                int h = heights.get(point);
                Material top = shape.block(point.x(), h, point.z()).getType();
                clearPlants(shape, point.x(), h + 1, point.z());
                shape.set(point.x(), h, point.z(), Material.AIR);
                shape.set(point.x(), h - 1, point.z(), top);
                changed++;
            }
            for (SiteShaping.Point point : raise) {
                int h = heights.get(point);
                Material top = shape.block(point.x(), h, point.z()).getType();
                clearPlants(shape, point.x(), h + 1, point.z());
                shape.set(point.x(), h, point.z(), Material.DIRT);
                shape.set(point.x(), h + 1, point.z(), top);
                changed++;
            }
        }
        for (SiteShaping.Point point : area.points()) {
            if (kept(keepOut, point.x(), point.z())) {
                continue;
            }
            int h = shape.ground(point.x(), point.z());
            if (!soil(shape, point.x(), h, point.z())) {
                continue;
            }
            int low = h;
            for (int[] side : SIDES) {
                low = Math.min(low, shape.ground(point.x() + side[0], point.z() + side[1]));
            }
            for (int y = h - 1; y > low; y--) {
                double roll = SiteShaping.noise(seed ^ 0xFACEL, point.x() / 2.3 + y * 0.37, point.z() / 2.3 - y * 0.21) * 0.8
                        + NaturalPlan.hash(seed ^ 0xFAC1L, point.x() * 31 + y, point.z()) * 0.2;
                shape.set(point.x(), y, point.z(), FACE.get(Math.min(FACE.size() - 1, (int) (roll * FACE.size()))));
            }
        }
        return changed;
    }

    /**
     * Growth along the soil steps of a slope: a leaf bush, tall grass or a large fern on the upper edge of some steps and
     * ferns on more, so a hillside's step lines break up the way they do under real growth instead of running on as
     * contour lines. Columns in {@code keepOut} or a work zone are left alone. Returns columns planted.
     */
    static int lipCover(SiteShaping shape, Nature nature, SiteShaping.Mask area, List<DemoSite.Rect> fixed, Nature.Species bushes, long seed) {
        List<DemoSite.Rect> keepOut = new ArrayList<>(fixed);
        for (DemoSite.Pad pad : shape.site().pads()) {
            keepOut.add(pad.rect().grow(DemoSite.WORK_ZONE_GROWTH + 1));
        }
        Map<SiteShaping.Point, Integer> heights = new HashMap<>();
        DemoSite.Rect bounds = area.bounds().grow(1);
        for (int x = bounds.x1(); x <= bounds.x2(); x++) {
            for (int z = bounds.z1(); z <= bounds.z2(); z++) {
                heights.put(new SiteShaping.Point(x, z), shape.ground(x, z));
            }
        }
        Random random = new Random(seed);
        BlockData fern = Material.FERN.createBlockData();
        int planted = 0;
        for (SiteShaping.Point point : area.points()) {
            if (kept(keepOut, point.x(), point.z()) || !plantable(shape, point.x(), point.z())) {
                continue;
            }
            int h = heights.get(point);
            boolean lip = false;
            for (int[] side : SIDES) {
                lip |= heights.get(new SiteShaping.Point(point.x() + side[0], point.z() + side[1])) < h;
            }
            if (!lip) {
                continue;
            }
            double roll = NaturalPlan.hash(seed ^ 0x11B5L, point.x(), point.z());
            if (roll < LIP_BUSH) {
                nature.bush(point.x(), point.z(), bushes, random);
            } else if (roll < LIP_TALL) {
                plantTall(shape, point.x(), point.z(), roll < (LIP_BUSH + LIP_TALL) / 2 ? Material.TALL_GRASS : Material.LARGE_FERN);
            } else if (roll < LIP_FERN) {
                plant(shape, point.x(), point.z(), fern);
            } else {
                continue;
            }
            planted++;
        }
        return planted;
    }

    private static boolean kept(List<DemoSite.Rect> keepOut, int x, int z) {
        for (DemoSite.Rect rect : keepOut) {
            if (rect.contains(x, z)) {
                return true;
            }
        }
        return false;
    }

    /** A soil top with nothing but plants or air above it (no trunk, no prop). */
    private static boolean soil(SiteShaping shape, int x, int y, int z) {
        Material top = shape.block(x, y, z).getType();
        if (top != Material.GRASS_BLOCK && top != Material.PODZOL && top != Material.COARSE_DIRT && top != Material.DIRT && top != Material.ROOTED_DIRT
                && top != Material.MOSS_BLOCK) {
            return false;
        }
        Material above = shape.block(x, y + 1, z).getType();
        return above.isAir() || SiteShaping.vegetation(above);
    }

    private static void clearPlants(SiteShaping shape, int x, int y, int z) {
        for (int dy = 0; dy <= 1; dy++) {
            Material type = shape.block(x, y + dy, z).getType();
            if (SiteShaping.vegetation(type)) {
                shape.set(x, y + dy, z, Material.AIR);
            }
        }
    }

    // ---- lights a player leaves ----

    /**
     * A lantern standing on a low lump of stone, moss on the rock: what a player sets down at a spot they come back to
     * at night, without a post. The rock is two or three blocks across and one or two high.
     */
    static void rockLantern(SiteShaping shape, int x, int z, List<Material> stones, long seed) {
        int ground = shape.ground(x, z);
        int top = ground + 1;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                boolean centre = dx == 0 && dz == 0;
                double roll = NaturalPlan.hash(seed ^ 0x2C0CL, x + dx, z + dz);
                if (!centre && (Math.abs(dx) + Math.abs(dz) == 2 || roll < 0.45)) {
                    continue;
                }
                int column = shape.ground(x + dx, z + dz);
                if (Math.abs(column - ground) > 1) {
                    continue;
                }
                clearPlants(shape, x + dx, column + 1, z + dz);
                Material stone = stones.get((int) (NaturalPlan.hash(seed ^ 0x2C0DL, x + dx, z + dz) * stones.size()));
                shape.set(x + dx, column + 1, z + dz, stone);
                if (!centre && roll < 0.8) {
                    shape.set(x + dx, column + 2, z + dz, Material.MOSS_CARPET);
                }
            }
        }
        if (NaturalPlan.hash(seed ^ 0x2C0EL, x, z) < 0.5) {
            shape.set(x, top + 1, z, stones.get(0));
            top++;
        }
        shape.set(x, top + 1, z, LANTERN);
    }

    /** Torches on the faces of the trunk nearest to (x, z) within {@code reach}, at head height; false without a trunk. */
    static boolean trunkTorches(SiteShaping shape, int x, int z, int reach, int count) {
        for (int r = 0; r <= reach; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                        continue;
                    }
                    int tx = x + dx;
                    int tz = z + dz;
                    int ground = shape.ground(tx, tz);
                    if (!log(shape.block(tx, ground + 2, tz).getType()) || !log(shape.block(tx, ground + 1, tz).getType())) {
                        continue;
                    }
                    int placed = 0;
                    BlockFace[] faces = {BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.NORTH};
                    for (BlockFace face : faces) {
                        int fx = tx + face.getModX();
                        int fz = tz + face.getModZ();
                        if (placed < count && shape.block(fx, ground + 2, fz).getType().isAir()) {
                            Directional torch = (Directional) Material.WALL_TORCH.createBlockData();
                            torch.setFacing(face);
                            shape.set(fx, ground + 2, fz, torch);
                            placed++;
                        }
                    }
                    return placed > 0;
                }
            }
        }
        return false;
    }

    /**
     * A hunter's lean-to open to the south: a back of {@code wood} (logs lie along x) two high for three columns, a roof of top
     * slabs over the sleeping row with a bottom slab course over the back, a carpet for a bedroll and a lantern hung under
     * the roof's east end. Light for a night start that does not stand on a post.
     */
    static void leanTo(SiteShaping shape, int x, int z, Material wood, Material slab, Material carpet) {
        int y = shape.ground(x, z) + 1;
        BlockData log = wood.createBlockData();
        if (log instanceof Orientable lying) {
            lying.setAxis(Axis.X);
        }
        Slab top = (Slab) slab.createBlockData();
        top.setType(Slab.Type.TOP);
        Slab bottom = (Slab) slab.createBlockData();
        bottom.setType(Slab.Type.BOTTOM);
        for (int i = 0; i < 3; i++) {
            for (int dz = -1; dz <= 0; dz++) {
                int column = shape.ground(x + i, z + dz);
                for (int fill = column + 1; fill < y; fill++) {
                    shape.set(x + i, fill, z + dz, Material.DIRT);
                }
                for (int dy = 0; dy <= 3; dy++) {
                    clearPlants(shape, x + i, y + dy, z + dz);
                }
            }
            shape.set(x + i, y, z - 1, log);
            shape.set(x + i, y + 1, z - 1, log);
            shape.set(x + i, y + 2, z - 1, bottom);
            shape.set(x + i, y + 1, z, top);
        }
        shape.set(x, y, z, carpet);
        shape.set(x + 1, y, z, carpet);
        Lantern hung = (Lantern) Material.LANTERN.createBlockData();
        hung.setHanging(true);
        shape.set(x + 2, y, z, hung);
    }

    /** A supply cache by a night start: a barrel upright with a lantern on it and one lying beside it. */
    static void barrelLantern(SiteShaping shape, int x, int z, long seed) {
        int y = shape.ground(x, z) + 1;
        clearPlants(shape, x, y, z);
        Directional upright = (Directional) Material.BARREL.createBlockData();
        upright.setFacing(BlockFace.UP);
        shape.set(x, y, z, upright);
        shape.set(x, y + 1, z, LANTERN);
        boolean east = NaturalPlan.hash(seed ^ 0xBA22L, x, z) < 0.5;
        int sx = east ? x + 1 : x;
        int sz = east ? z : z + 1;
        int sy = shape.ground(sx, sz) + 1;
        if (Math.abs(sy - y) <= 1 && (shape.block(sx, sy, sz).getType().isAir() || SiteShaping.vegetation(shape.block(sx, sy, sz).getType()))) {
            clearPlants(shape, sx, sy, sz);
            Directional lying = (Directional) Material.BARREL.createBlockData();
            lying.setFacing(east ? BlockFace.EAST : BlockFace.SOUTH);
            shape.set(sx, sy, sz, lying);
        }
    }
}
