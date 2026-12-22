package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.TreeType;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;

/**
 * A horse paddock on the plain below the mountain, with two viewpoints: home inside the paddock facing the barn, and
 * lakeside out on the field to the east, facing a grove on the lake shore. The paddock fence bends round an old oak and
 * rides the ground; only the patch the takes stand on is level, the rest of the floor keeps its roll, grows long grass
 * in patches along the fence, is worn along the fence line where the horses walk and trodden bare at the gates, the
 * trough with its puddle and a hay pile. The spruce barn sits left of the paddock's middle with
 * its door off centre and an open field shelter against its east side; logs are stacked against its west wall.
 */
public final class PaddockDresser implements SiteDresser {
    private static final int REACH = 7;
    private static final double RELIEF = 0.7;
    private static final int BARN_CX = -5;
    private static final int BARN_HALF = 6;
    private static final int BARN_WEST = BARN_CX - BARN_HALF;
    private static final int BARN_EAST = BARN_CX + BARN_HALF;
    private static final int BARN_SOUTH = -21;
    private static final int BARN_NORTH = -31;
    private static final int WALL_TOP = 3;
    private static final int DOOR_X1 = -4;
    private static final int DOOR_X2 = -1;
    private static final int SHELTER_EAST = BARN_EAST + 6;
    private static final int SHELTER_NORTH = BARN_NORTH + 2;
    /** The paddock fence, from the shelter's front post round the south to the barn's west corner. */
    private static final List<SiteShaping.Point> FENCE = List.of(new SiteShaping.Point(SHELTER_EAST + 1, BARN_SOUTH),
            new SiteShaping.Point(11, -14), new SiteShaping.Point(13, -6), new SiteShaping.Point(12, 3), new SiteShaping.Point(9, 8),
            new SiteShaping.Point(3, 10), new SiteShaping.Point(-6, 10), new SiteShaping.Point(-11, 8), new SiteShaping.Point(-13, 3),
            new SiteShaping.Point(-12, -3), new SiteShaping.Point(-13, -12), new SiteShaping.Point(BARN_WEST - 1, BARN_SOUTH));
    private static final SiteShaping.Point SOUTH_GATE = new SiteShaping.Point(0, 10);
    private static final SiteShaping.Point WEST_GATE = new SiteShaping.Point(-12, -5);
    private static final SiteShaping.Point EAST_GATE = new SiteShaping.Point(13, -6);
    private static final SiteShaping.Point TROUGH = new SiteShaping.Point(-10, -10);
    private static final SiteShaping.Point OAK = new SiteShaping.Point(-16, 5);
    private static final DemoSite.Rect HORSE_PEN = new DemoSite.Rect(-50, -24, -42, -12);
    private static final DemoSite.Rect GROVE = new DemoSite.Rect(26, -46, 48, -29);
    /** A spinney between the paddock fence and the lakeside, north of the trail: the lakeside cameras look west into it. */
    private static final DemoSite.Rect SPINNEY = new DemoSite.Rect(15, -27, 21, -14);
    private static final DemoSite.Rect WEST_BANK = new DemoSite.Rect(-17, -20, -11, 4);
    private static final SiteShaping.Point HAY = new SiteShaping.Point(8, -13);
    private static final List<SiteShaping.Point> TO_PEN = List.of(new SiteShaping.Point(-13, -5), new SiteShaping.Point(-21, -7),
            new SiteShaping.Point(-30, -11), new SiteShaping.Point(-37, -16), new SiteShaping.Point(-41, -18));
    private static final List<SiteShaping.Point> LANE = List.of(new SiteShaping.Point(0, 11), new SiteShaping.Point(2, 17),
            new SiteShaping.Point(1, 25), new SiteShaping.Point(4, 34));
    private static final List<SiteShaping.Point> TO_LAKE = List.of(new SiteShaping.Point(14, -6), new SiteShaping.Point(19, -9),
            new SiteShaping.Point(24, -10), new SiteShaping.Point(29, -16), new SiteShaping.Point(33, -27));

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        Nature nature = new Nature(shape);
        DemoSite.Rect paddock = new DemoSite.Rect(-14, BARN_SOUTH, 14, 11);
        DemoSite.Rect barn = new DemoSite.Rect(BARN_WEST - 6, BARN_NORTH - 1, SHELTER_EAST + 1, BARN_SOUTH);
        FieldWork.removeTrees(shape, paddock, -4, 12);
        FieldWork.removeTrees(shape, barn.grow(2), -4, 16);
        List<DemoSite.Rect> cores = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            cores.add(pad.rect());
            FieldWork.removeTrees(shape, pad.rect().grow(REACH), pad.y() - 4, pad.y() + pad.clear());
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), false);
        }
        for (DemoSite.Pad pad : site.pads()) {
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF, (x, z) -> outside(cores, x, z));
        }
        // The natural one-block bank the west fence used to ride comes down into a soft, uneven rise west of the fence.
        FieldWork.capSoft(shape, WEST_BANK, -1, 4);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            FieldWork.removeTrees(shape, band.rect(), band.y1(), band.y2());
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
        }
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Rect core : cores) {
            keep.add(core.grow(1));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect());
        }
        keep.add(barn.grow(1));
        keep.add(HORSE_PEN.grow(1));
        FieldWork.ragSteps(shape, new DemoSite.Rect(-60, -46, 50, 40), keep, 0x2A1L);
        barn(shape);
        shelter(shape);
        woodpile(shape);
        shape.plantTree(OAK.x(), OAK.z(), TreeType.TREE);
        List<SiteShaping.Point> fence = FieldWork.fenceLine(shape, FENCE, false, Material.OAK_FENCE, Material.OAK_FENCE_GATE,
                List.of(SOUTH_GATE, WEST_GATE, EAST_GATE));
        trough(shape);
        floor(shape, nature, cores, fence);
        FieldProps.trail(shape, NaturalPlan.meander(TO_PEN, 1.5, 8.0, shape.seed() ^ 0x9E1L), shape.seed() ^ 0x9E1L);
        FieldProps.road(shape, NaturalPlan.meander(LANE, 1.2, 14.0, shape.seed() ^ 0x1A3L), 0.6, 1.5, shape.seed() ^ 0x1A3L);
        FieldProps.trail(shape, NaturalPlan.meander(TO_LAKE, 1.5, 7.0, shape.seed() ^ 0x1A4L), shape.seed() ^ 0x1A4L);
        horsePen(shape);
        lakeside(shape, nature, site);
        keep.addAll(FieldWork.sightLines(site));
        FieldWork.despike(shape, new DemoSite.Rect(-60, -46, 50, 40), keep);
        FieldWork.screenRisers(shape, new DemoSite.Rect(-60, -46, 50, 40), keep, 0.5, 0x5C1L);
        FieldWork.clearOres(shape);
        FieldWork.report(shape);
    }

    @Override
    public boolean buildsPens() {
        return true;
    }

    private static boolean outside(List<DemoSite.Rect> cores, int x, int z) {
        for (DemoSite.Rect core : cores) {
            if (core.contains(x, z)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The paddock floor: trodden bare where horses crowd (inside each gate and round the trough), long grass and the odd
     * flower in drifts over the rest, thickest along the fence where hooves do not reach, sparse on the level patch.
     */
    private static void floor(SiteShaping shape, Nature nature, List<DemoSite.Rect> cores, List<SiteShaping.Point> fence) {
        DemoSite.Rect inside = new DemoSite.Rect(-13, BARN_SOUTH + 1, 12, 9);
        SiteShaping.Mask open = SiteShaping.Mask.of(inside);
        for (DemoSite.Rect core : cores) {
            open.minus(core);
        }
        for (DemoSite.CameraBand band : shape.site().cameraBands()) {
            open.minus(band.rect());
        }
        nature.flora(open, 0.3, 4.0, null);
        nature.flora(SiteShaping.Mask.of(cores.get(0)), 0.35, 3.0, new Nature.Flora(
                List.of(Material.SHORT_GRASS, Material.DANDELION, Material.OXEYE_DAISY), List.of(30, 1, 1)));
        SiteShaping.Mask verge = new SiteShaping.Mask(inside.grow(3));
        for (SiteShaping.Point cell : fence) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    verge.put(cell.x() + dx, cell.z() + dz, true);
                }
            }
        }
        for (DemoSite.CameraBand band : shape.site().cameraBands()) {
            verge.minus(band.rect());
        }
        for (SiteShaping.Point cell : verge.points()) {
            if (SiteShaping.noise(shape.seed() ^ 0x7E26L, cell.x() / 5.0, cell.z() / 5.0) < 0.45) {
                verge.put(cell.x(), cell.z(), false);
            }
        }
        nature.flora(verge, 0.45, 3.0, new Nature.Flora(List.of(Material.TALL_GRASS, Material.SHORT_GRASS, Material.FERN), List.of(6, 5, 1)));
        // Horses walk the fence line: a broken track a column or two inside the rails.
        List<SiteShaping.Point> beat = new ArrayList<>();
        for (SiteShaping.Point cell : fence) {
            double dx = 0.5 - cell.x();
            double dz = -5.5 - cell.z();
            double length = Math.max(1.0, Math.hypot(dx, dz));
            double step = 1.5 + SiteShaping.noise(shape.seed() ^ 0xBEA7L, cell.x() / 6.0, cell.z() / 6.0);
            SiteShaping.Point inner = new SiteShaping.Point((int) Math.round(cell.x() + dx / length * step),
                    (int) Math.round(cell.z() + dz / length * step));
            if (inner.z() < BARN_SOUTH + 2 || cores.get(0).contains(inner.x(), inner.z())) {
                continue;
            }
            beat.add(inner);
        }
        FieldProps.trail(shape, beat, shape.seed() ^ 0xBEA7L);
        FieldProps.hayPile(shape, HAY.x(), HAY.z(), 3, shape.seed() ^ 0x4A7L);
        nature.trample(HAY, 2.2);
        nature.trample(new SiteShaping.Point(SOUTH_GATE.x(), SOUTH_GATE.z() - 1), 3.5);
        nature.trample(new SiteShaping.Point(WEST_GATE.x() + 1, WEST_GATE.z()), 2.5);
        nature.trample(new SiteShaping.Point(TROUGH.x() + 1, TROUGH.z() + 1), 3.0);
        nature.trample(new SiteShaping.Point(DOOR_X1 + 1, BARN_SOUTH + 1), 2.5);
    }

    /**
     * Two water cauldrons and a hay bale by the west fence, where the horses come in from the pen track, and a puddle in
     * the hoof-churned dip at the trough's foot.
     */
    private static void trough(SiteShaping shape) {
        for (int[] cell : new int[][] {{TROUGH.x() + 1, TROUGH.z() - 1}, {TROUGH.x() + 1, TROUGH.z() - 2}, {TROUGH.x(), TROUGH.z() - 3}}) {
            int ground = shape.ground(cell[0], cell[1]);
            boolean held = true;
            for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = cell[0] + side[0];
                int nz = cell[1] + side[1];
                held &= shape.ground(nx, nz) >= ground || shape.block(nx, ground, nz).getType() == Material.WATER;
            }
            if (held && shape.block(cell[0], ground - 1, cell[1]).getType().isSolid()) {
                FieldProps.clearPlant(shape, cell[0], ground + 1, cell[1]);
                shape.set(cell[0], ground, cell[1], Material.WATER);
                shape.set(cell[0], ground - 1, cell[1], Material.MUD);
            }
        }
        Levelled water = (Levelled) Material.WATER_CAULDRON.createBlockData();
        water.setLevel(water.getMaximumLevel());
        shape.set(TROUGH.x(), shape.ground(TROUGH.x(), TROUGH.z()) + 1, TROUGH.z(), water);
        shape.set(TROUGH.x(), shape.ground(TROUGH.x(), TROUGH.z() + 1) + 1, TROUGH.z() + 1, water);
        shape.set(TROUGH.x(), shape.ground(TROUGH.x(), TROUGH.z() - 2) + 1, TROUGH.z() - 2, FieldWork.axis(Material.HAY_BLOCK, Axis.X));
    }

    /**
     * Spruce barn on a cobblestone sill: log corner and middle posts, plank walls, a beam over the four-wide door east of
     * the middle, a loft hatch in the south gable, side windows, and a dark oak gable rising half a block per block to a
     * ridge running north to south. Hay is stacked inside, off to one side, and a lantern hangs in the doorway.
     */
    private static void barn(SiteShaping shape) {
        BlockData air = Material.AIR.createBlockData();
        for (int x = BARN_WEST - 1; x <= BARN_EAST + 1; x++) {
            for (int z = BARN_NORTH - 1; z <= BARN_SOUTH; z++) {
                boolean inside = x >= BARN_WEST && x <= BARN_EAST && z >= BARN_NORTH;
                if (z == BARN_SOUTH && !inside) {
                    continue;
                }
                int ground = shape.ground(x, z);
                for (int y = Math.min(ground, -1) + 1; y <= -1; y++) {
                    shape.set(x, y, z, Material.DIRT);
                }
                FieldWork.fill(shape, x, (inside ? -1 : Math.min(ground, -1)) + 1, z, x, 14, z, air);
                if (inside) {
                    boolean sill = x == BARN_WEST || x == BARN_EAST || z == BARN_NORTH || z == BARN_SOUTH;
                    double patch = SiteShaping.noise(shape.seed(), x / 2.0, z / 2.0);
                    Material floor = patch < 0.4 ? Material.COARSE_DIRT : patch < 0.7 ? Material.PACKED_MUD : Material.DIRT;
                    shape.set(x, -1, z, sill ? patch < 0.3 ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE : floor);
                } else if (ground > -1) {
                    shape.set(x, -1, z, Material.GRASS_BLOCK);
                }
            }
        }
        BlockData planks = Material.SPRUCE_PLANKS.createBlockData();
        BlockData post = FieldWork.axis(Material.STRIPPED_SPRUCE_LOG, Axis.Y);
        for (int x = BARN_WEST; x <= BARN_EAST; x++) {
            for (int z = BARN_NORTH; z <= BARN_SOUTH; z++) {
                boolean wallX = x == BARN_WEST || x == BARN_EAST;
                boolean wallZ = z == BARN_NORTH || z == BARN_SOUTH;
                if (!wallX && !wallZ) {
                    continue;
                }
                boolean corner = wallX && wallZ;
                boolean middle = wallZ && x == BARN_CX && z == BARN_NORTH || wallX && z == (BARN_NORTH + BARN_SOUTH) / 2
                        || z == BARN_SOUTH && (x == DOOR_X1 - 1 || x == DOOR_X2 + 1);
                FieldWork.fill(shape, x, 0, z, x, WALL_TOP, z, corner || middle ? post : planks);
            }
        }
        FieldWork.fill(shape, BARN_WEST, WALL_TOP + 1, BARN_SOUTH, BARN_EAST, WALL_TOP + 1, BARN_SOUTH, FieldWork.axis(Material.SPRUCE_LOG, Axis.X));
        FieldWork.fill(shape, BARN_WEST, WALL_TOP + 1, BARN_NORTH, BARN_EAST, WALL_TOP + 1, BARN_NORTH, FieldWork.axis(Material.SPRUCE_LOG, Axis.X));
        FieldWork.fill(shape, BARN_WEST, WALL_TOP + 1, BARN_NORTH, BARN_WEST, WALL_TOP + 1, BARN_SOUTH, FieldWork.axis(Material.SPRUCE_LOG, Axis.Z));
        FieldWork.fill(shape, BARN_EAST, WALL_TOP + 1, BARN_NORTH, BARN_EAST, WALL_TOP + 1, BARN_SOUTH, FieldWork.axis(Material.SPRUCE_LOG, Axis.Z));
        FieldWork.fill(shape, DOOR_X1, 0, BARN_SOUTH, DOOR_X2, WALL_TOP - 1, BARN_SOUTH, air);
        shape.set(BARN_CX - 3, 2, BARN_SOUTH, Material.SPRUCE_TRAPDOOR);
        FieldWork.fill(shape, BARN_CX, 0, BARN_NORTH, BARN_CX + 1, 1, BARN_NORTH, air);
        for (int z : new int[] {BARN_SOUTH - 3, BARN_NORTH + 4}) {
            shape.set(BARN_WEST, 2, z, air);
        }
        shape.set(BARN_EAST, 2, BARN_NORTH + 2, air);
        int eaves = WALL_TOP + 1;
        for (int x = BARN_WEST - 1; x <= BARN_EAST + 1; x++) {
            int out = Math.abs(x - BARN_CX);
            int step = BARN_HALF + 1 - out;
            int base = eaves + step / 2;
            boolean half = step % 2 == 1;
            BlockFace up = x < BARN_CX ? BlockFace.EAST : BlockFace.WEST;
            for (int z = BARN_NORTH - 1; z <= BARN_SOUTH + 1; z++) {
                if (x == BARN_CX) {
                    shape.set(x, base, z, Material.DARK_OAK_PLANKS);
                } else if (half) {
                    shape.set(x, base + 1, z, FieldWork.slab(Material.DARK_OAK_SLAB, false));
                } else {
                    shape.set(x, base, z, FieldWork.stairs(Material.DARK_OAK_STAIRS, up, false));
                }
            }
            if (out <= BARN_HALF) {
                int fillTop = half ? base : base - 1;
                for (int z : new int[] {BARN_SOUTH, BARN_NORTH}) {
                    for (int y = eaves; y <= fillTop; y++) {
                        shape.set(x, y, z, planks);
                    }
                }
            }
        }
        shape.set(BARN_CX, eaves + 1, BARN_SOUTH, air);
        shape.set(BARN_CX, eaves + 2, BARN_SOUTH, air);
        shape.set((DOOR_X1 + DOOR_X2) / 2, WALL_TOP - 1, BARN_SOUTH, FieldWork.hangingLantern());
        BlockData hay = FieldWork.axis(Material.HAY_BLOCK, Axis.Y);
        FieldWork.fill(shape, BARN_WEST + 1, 0, BARN_NORTH + 1, BARN_WEST + 3, 1, BARN_NORTH + 2, hay);
        shape.set(BARN_WEST + 1, 2, BARN_NORTH + 1, hay);
        shape.set(BARN_EAST - 1, 0, BARN_NORTH + 1, hay);
        shape.set(BARN_WEST + 1, 0, BARN_SOUTH - 2, Material.BARREL);
        shape.set(BARN_WEST + 1, 1, BARN_SOUTH - 2, Material.BARREL);
        shape.set(BARN_WEST + 2, 0, BARN_SOUTH - 1, Material.BARREL);
        // Bales waiting to go up to the loft, in line with the door: the north view stops inside the barn.
        FieldWork.fill(shape, DOOR_X1, 0, BARN_SOUTH - 6, DOOR_X2, 0, BARN_SOUTH - 6, hay);
        shape.set(DOOR_X1 + 1, 1, BARN_SOUTH - 6, FieldWork.axis(Material.HAY_BLOCK, Axis.X));
        shape.set(DOOR_X2, 1, BARN_SOUTH - 7, hay);
    }

    /**
     * An open field shelter against the barn's east wall: stripped log posts along the front, a plank back wall, and a
     * shed roof of dark oak slabs falling away from the barn. Hay bales lie inside where the horses can reach them.
     */
    private static void shelter(SiteShaping shape) {
        BlockData post = FieldWork.axis(Material.STRIPPED_SPRUCE_LOG, Axis.Y);
        BlockData planks = Material.SPRUCE_PLANKS.createBlockData();
        for (int x = BARN_EAST + 1; x <= SHELTER_EAST; x++) {
            for (int z = SHELTER_NORTH; z <= BARN_SOUTH; z++) {
                int ground = shape.ground(x, z);
                for (int y = ground + 1; y <= -1; y++) {
                    shape.set(x, y, z, Material.DIRT);
                }
                FieldWork.fill(shape, x, Math.min(ground, -1) + 1, z, x, 8, z, Material.AIR.createBlockData());
                if (ground > -1) {
                    shape.set(x, -1, z, Material.COARSE_DIRT);
                }
            }
        }
        int[] posts = {BARN_SOUTH, (SHELTER_NORTH + BARN_SOUTH) / 2, SHELTER_NORTH};
        for (int z : posts) {
            FieldWork.fill(shape, SHELTER_EAST, 0, z, SHELTER_EAST, 1, z, post);
        }
        FieldWork.fill(shape, BARN_EAST + 1, 0, SHELTER_NORTH, SHELTER_EAST - 1, 2, SHELTER_NORTH, planks);
        for (int x = BARN_EAST + 1; x <= SHELTER_EAST + 1; x++) {
            int from = x - BARN_EAST - 1;
            int y = from < 2 ? 3 : 2;
            boolean top = from >= 2 && from < 4;
            for (int z = SHELTER_NORTH - 1; z <= BARN_SOUTH + 1; z++) {
                shape.set(x, y, z, FieldWork.slab(Material.DARK_OAK_SLAB, top));
            }
        }
        BlockData hay = FieldWork.axis(Material.HAY_BLOCK, Axis.Z);
        shape.set(BARN_EAST + 1, 0, SHELTER_NORTH + 1, hay);
        shape.set(BARN_EAST + 1, 0, SHELTER_NORTH + 2, hay);
        shape.set(BARN_EAST + 1, 1, SHELTER_NORTH + 1, FieldWork.axis(Material.HAY_BLOCK, Axis.X));
        shape.set(BARN_EAST + 3, 0, SHELTER_NORTH + 1, FieldWork.axis(Material.HAY_BLOCK, Axis.Y));
    }

    /** Spruce logs stacked against the barn's west wall outside the paddock, with the site's prop cluster beside them. */
    private static void woodpile(SiteShaping shape) {
        BlockData lying = FieldWork.axis(Material.SPRUCE_LOG, Axis.Z);
        for (int x = BARN_WEST - 4; x <= BARN_WEST - 1; x++) {
            int height = x == BARN_WEST - 4 ? 1 : x == BARN_WEST - 1 ? 3 : 2;
            for (int z = BARN_NORTH + 3; z <= BARN_NORTH + 6; z++) {
                int ground = shape.ground(x, z);
                shape.clearVegetation(new DemoSite.Rect(x, z, x, z), ground + 1, ground + 4, false);
                if (z == BARN_NORTH + 6 && x < BARN_WEST - 2) {
                    continue;
                }
                FieldWork.fill(shape, x, ground + 1, z, x, ground + height, z, lying);
            }
        }
        new BuildingKit(shape).cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), BARN_WEST - 3, BARN_NORTH + 9,
                BlockFace.WEST);
    }

    /** The horse pen on the slope west: a plain fence ring with its gate towards the paddock track and two bales. */
    private static void horsePen(SiteShaping shape) {
        shape.clearVegetation(HORSE_PEN.grow(1), -2, 12, true);
        FieldWork.fenceRing(shape, HORSE_PEN, Material.OAK_FENCE, Material.OAK_FENCE_GATE, new SiteShaping.Point(HORSE_PEN.x2(), -18));
        BlockData hay = FieldWork.axis(Material.HAY_BLOCK, Axis.Y);
        shape.set(-49, shape.ground(-49, -23) + 1, -23, hay);
        shape.set(-48, shape.ground(-48, -23) + 1, -23, FieldWork.axis(Material.HAY_BLOCK, Axis.X));
    }

    /**
     * The lakeside viewpoint: the field east of the paddock eases down to a grove of oaks and birches on the lake shore,
     * which closes the view north; the site's second prop cluster sits where the track from the paddock's east gate ends.
     */
    private static void lakeside(SiteShaping shape, Nature nature, DemoSite site) {
        SiteShaping.Mask grove = SiteShaping.irregular(GROVE, 3, 7, shape.seed());
        for (DemoSite.Pad pad : site.pads()) {
            grove.minus(pad.rect().grow(4));
        }
        for (DemoSite.CameraBand band : site.cameraBands()) {
            grove.minus(band.rect().grow(2));
        }
        nature.trees(grove, 16, 4.0, List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK));
        SiteShaping.Mask spinney = SiteShaping.irregular(SPINNEY, 1, 4, shape.seed() ^ 0x5B1L);
        for (DemoSite.Pad pad : site.pads()) {
            spinney.minus(pad.rect().grow(4));
        }
        nature.trees(spinney, 5, 3.5, List.of(Nature.Species.OAK, Nature.Species.BIRCH, Nature.Species.OAK));
        DemoSite.Pad lake = site.pads().get(1);
        SiteShaping.Mask apron = NaturalPlan.outline(lake.rect(), REACH, shape.seed());
        apron.minus(lake.rect());
        for (DemoSite.CameraBand band : site.cameraBands()) {
            apron.minus(band.rect());
        }
        nature.flora(apron, 0.35, 5.0, null);
        nature.flora(SiteShaping.Mask.of(lake.rect()), 0.18, 4.0, null);
        nature.flora(SiteShaping.Mask.of(GROVE.grow(4)), 0.3, 4.0, new Nature.Flora(
                List.of(Material.SHORT_GRASS, Material.FERN, Material.TALL_GRASS, Material.BUSH), List.of(8, 3, 2, 1)));
        new BuildingKit(shape).cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), 18, -2, BlockFace.SOUTH);
    }
}
