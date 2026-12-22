package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.type.Farmland;

/**
 * The cliff: a rock bluff above the lake, about eight high, facing north across a grassy valley floor to the beach. The
 * face stands on z 0 where the face test needs it (x -3..3); either side it steps back a block (x 4..8) and further out
 * wanders up to three back by row and column, undercut at the foot and leaning out under the lip. It is bedded rock to the
 * top, with grass growing straight onto the stone in places, vines and moss hanging from the lip, and boulders and scree at
 * its foot. East of the work the lake has cut a notch along the foot, where someone keeps a few barrels and a lantern; the
 * bluff viewpoint stands under it, above a vegetable patch. The top is a lawn rolling back to a wooded knoll with rock
 * showing through; a campfire burns on the beach to the west.
 */
public final class CliffDresser implements SiteDresser {
    private static final int TOP = 7;
    private static final int FACE_X1 = -14;
    private static final int FACE_X2 = 17;
    private static final int NOTCH_X1 = 9;
    private static final int NOTCH_X2 = 14;
    private static final int BEACH_Z = -19;
    private static final DemoSite.Rect LEDGE = new DemoSite.Rect(-3, 0, 3, 4);
    private static final DemoSite.Rect GARDEN = new DemoSite.Rect(9, -9, 15, -6);
    private static final int CHANNEL_Z = -5;
    private static final SiteShaping.Point CAMP = new SiteShaping.Point(-11, -13);
    private static final List<Material> BOULDER = List.of(Material.ANDESITE, Material.STONE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE,
            Material.ANDESITE, Material.TUFF);
    private static final List<Material> CROPS = List.of(Material.CARROTS, Material.POTATOES, Material.WHEAT, Material.BEETROOTS);
    private static final Nature.Flora TOP_FLORA = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.OXEYE_DAISY,
            Material.CORNFLOWER, Material.DANDELION, Material.FERN, Material.BUSH), List.of(55, 7, 3, 2, 3, 6, 3));
    private static final Nature.Flora VALLEY_FLORA = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.DANDELION,
            Material.POPPY, Material.AZURE_BLUET), List.of(60, 9, 2, 2, 2));

    @Override
    public void dress(SiteShaping shape) {
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        RockWork.Strata strata = RockWork.Strata.of(seed, 1.6, Material.STONE, Material.ANDESITE, Material.STONE, Material.TUFF, Material.STONE,
                Material.ANDESITE, Material.STONE).withOre(Material.GRAVEL, 2.5);
        FieldWork.removeTrees(shape, new DemoSite.Rect(-20, -24, 22, 15), -6, 30);
        valley(shape, seed);
        floors(shape, nature);
        for (int x = FACE_X1 - 6; x <= FACE_X2 + 6; x++) {
            for (int z = 0; z <= 18; z++) {
                hill(shape, seed, strata, x, z);
            }
        }
        notch(shape, seed);
        weather(shape, seed);
        foot(shape, seed);
        garden(shape, nature, seed);
        green(shape, nature, seed);
        DemoSite.Box all = new DemoSite.Box(-28, -10, -32, 30, 30, 22);
        shape.replaceOres(all, Material.STONE.createBlockData());
        RockWork.strayLeaves(shape, all);
        RockWork.supportLoose(shape, seed, all);
        RockWork.sealFluids(shape, seed, new DemoSite.Box(-18, -8, BEACH_Z + 1, 18, 14, 20));
        RockWork.sealLava(shape, seed, all);
        lights(shape, nature);
    }

    /**
     * The northmost rock cell of the face at (x, y): 0 across the face test; 0 or 1 out to x 8; beyond, up to three back,
     * wandering by row and column, undercut in the two lowest rows and leaning out (a block nearer z 0) under the lip. The
     * face never comes forward of z 0, so nothing stands over the valley.
     */
    private static int front(long seed, int x, int y) {
        int ax = Math.abs(x);
        if (ax <= 3 || y < 0 || (x >= NOTCH_X1 && x <= NOTCH_X2)) {
            return 0;
        }
        double depth = SiteShaping.noise(seed ^ 0xFAC3L, x / 2.3 + 0.3, y / 1.9 + 0.6);
        double cut = RockWork.hash(seed ^ 0xFAC4L, x, y, 0);
        if (ax <= 8) {
            return depth > 0.55 || (y <= 1 && cut < 0.3) ? 1 : 0;
        }
        int z = (int) Math.round(depth * 2.8);
        if (y <= 1 && cut < 0.45) {
            z++;
        }
        if (y >= TOP - 2) {
            z--;
        }
        return Math.max(0, Math.min(3, z));
    }

    /**
     * The lawn's height at (x, z): 7 along the edge, rolling a block either way back from it, rising south to the knoll
     * with a short-wave wobble so the rise breaks into lumps instead of rings, and easing back to the natural ground by z 18
     * and beyond the face ends.
     */
    private static int top(SiteShaping shape, long seed, int x, int z) {
        int natural = shape.ground(x, z);
        if (LEDGE.contains(x, z)) {
            return TOP;
        }
        double roll = (SiteShaping.noise(seed ^ 0x7011L, x / 4.2 + 0.1, z / 4.2 + 0.9) - 0.5) * 2.4;
        int rolled = TOP + (z >= 2 ? (int) Math.round(roll) : 0);
        double knollX = x <= 4 ? 1.0 : Math.max(0.0, 1.0 - (x - 4) / 8.0);
        double fall = Math.max(0.0, Math.min(1.0, (18 - z) / 4.0));
        double knoll = Math.max(0.0, Math.min(6.0, (z - 6) * 0.7)) * knollX * fall;
        double lumps = (SiteShaping.noise(seed ^ 0x4E01L, x / 2.6 + 0.4, z / 2.6 + 0.2) - 0.5) * 3.0
                + (SiteShaping.noise(seed ^ 0x4E02L, x / 6.0 + 0.1, z / 6.0 + 0.8) - 0.5) * 2.0;
        knoll += lumps * Math.min(1.0, knoll / 2.0);
        int planned = rolled + (int) Math.round(knoll);
        int beyond = Math.max(0, Math.max(FACE_X1 - x, x - FACE_X2));
        int target = SiteShaping.blendHeight(natural, planned, beyond, 6);
        return Math.max(target, x <= FACE_X1 ? natural : Math.min(natural, planned + 2));
    }

    /**
     * One hill column from the face back: bedded rock from -2 up to the top, under grass that sits on a single dirt layer
     * in some places and straight on the stone in others; beyond x 8 the soil slumps a few blocks down the face here and
     * there. The lip is mostly bare rock or moss, the grass starting a block back, so the face reads as rock to the top.
     * Cells in front of the row's face are air; where a row stands out over the one below, the overhang is mossy.
     */
    private static void hill(SiteShaping shape, long seed, RockWork.Strata strata, int x, int z) {
        int natural = shape.ground(x, z);
        int top = top(shape, seed, x, z);
        boolean faceColumn = x >= FACE_X1 && x <= FACE_X2 && z <= 3;
        if (!faceColumn && top == natural) {
            return;
        }
        boolean soil = SiteShaping.noise(seed ^ 0x6AL, x / 3.2, z / 3.2) > 0.45 || z >= 3;
        boolean slump = Math.abs(x) > 8 && SiteShaping.noise(seed ^ 0x51F0L, x / 2.4 + 0.5, 0.7) > 0.7;
        for (int y = -2; y <= Math.max(top, natural) + 2; y++) {
            boolean solid = y <= top && (!faceColumn || z >= front(seed, x, y));
            if (!solid) {
                if (y >= 0) {
                    shape.set(x, y, z, Material.AIR);
                }
                continue;
            }
            BlockData data;
            boolean exposed = faceColumn && z == front(seed, x, y);
            boolean rim = exposed && !slump && RockWork.hash(seed ^ 0x3E3L, x, y, z) < 0.65;
            if (y == top && rim) {
                data = RockWork.hash(seed ^ 0x3E4L, x, y, z) < 0.3 ? Material.MOSS_BLOCK.createBlockData() : strata.pick(x, y, z);
            } else if (y == top) {
                data = Material.GRASS_BLOCK.createBlockData();
            } else if ((y == top - 1 && soil && !exposed) || (slump && exposed && y >= top - 3)) {
                double pick = RockWork.hash(seed, x, y, z);
                data = (pick < 0.25 ? Material.COARSE_DIRT : pick < 0.35 && exposed ? Material.ROOTED_DIRT : Material.DIRT).createBlockData();
            } else if (exposed && RockWork.hash(seed ^ 0x3E1L, x, y, z) < 0.12) {
                data = (RockWork.hash(seed ^ 0x3E2L, x, y, z) < 0.5 ? Material.COBBLESTONE : Material.ANDESITE).createBlockData();
            } else {
                data = strata.pick(x, y, z);
            }
            shape.set(x, y, z, data);
        }
        if (faceColumn) {
            for (int y = 1; y < top; y++) {
                int fz = front(seed, x, y);
                int below = front(seed, x, y - 1);
                if (z == fz && below > fz && shape.block(x, y, z - 1).getType().isAir() && RockWork.hash(seed ^ 0x6A55L, x, y, z) < 0.5) {
                    shape.set(x, y, z, Material.MOSSY_COBBLESTONE);
                }
            }
        }
    }

    /**
     * The valley floor north of the face: everything above -1 cut away across the work, low spots filled with dirt, the
     * water that reached into the work zone filled to a beach.
     */
    private static void valley(SiteShaping shape, long seed) {
        for (int x = -24; x <= 24; x++) {
            for (int z = -24; z <= -1; z++) {
                int beyond = Math.max(0, Math.abs(x) - 16);
                if (beyond > 6 || z < BEACH_Z - 3) {
                    continue;
                }
                int natural = shape.ground(x, z);
                int target = beyond == 0 ? -1 : SiteShaping.blendHeight(natural, -1, beyond, 5);
                if (beyond > 0 && target >= natural) {
                    continue;
                }
                boolean wet = shape.surface(x, z) > natural;
                if (wet && z < BEACH_Z) {
                    continue;
                }
                for (int y = target + 1; y <= Math.max(natural, target) + 24; y++) {
                    if (!shape.block(x, y, z).getType().isAir()) {
                        shape.set(x, y, z, Material.AIR);
                    }
                }
                for (int y = target - 3; y <= target; y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (!type.isSolid() || type == Material.WATER) {
                        shape.set(x, y, z, z <= BEACH_Z + 1 || wet ? Material.SAND : Material.DIRT);
                    }
                }
                double shore = SiteShaping.noise(seed ^ 0xBEAL, x / 3.0, z / 3.0);
                Material cover = z <= BEACH_Z + 1 || (z <= BEACH_Z + 3 && shore > 0.45) ? Material.SAND : Material.GRASS_BLOCK;
                shape.set(x, target, z, cover);
            }
        }
    }

    /**
     * The valley floor's one levelled patch (where the ledge sets land) eased into a floor that rolls a block up here and
     * there between the foot of the face and the beach.
     */
    private static void floors(SiteShaping shape, Nature nature) {
        Nature.Cover valley = (x, z, depth, worn) -> {
            if (depth > 0) {
                return (depth < 3 ? Material.DIRT : Material.STONE).createBlockData();
            }
            return (z <= BEACH_Z + 1 ? Material.SAND : Material.GRASS_BLOCK).createBlockData();
        };
        for (DemoSite.Pad pad : shape.site().pads()) {
            if (pad.y() != 0) {
                continue;
            }
            nature.pad(pad.rect(), pad.y(), pad.clear(), 9, valley, 0.8, (x, z) -> z <= -2 && z > BEACH_Z + 2 && !GARDEN.grow(2).contains(x, z));
        }
    }

    /**
     * The lake's notch under the bluff east of the work: the lowest rows cut a block or two into the foot, tallest under
     * the viewpoint (open 0..4 over x 10..12), with the lip standing over it.
     */
    private static void notch(SiteShaping shape, long seed) {
        for (int x = NOTCH_X1; x <= NOTCH_X2; x++) {
            boolean core = x >= 10 && x <= 12;
            int height = core ? 4 : 2 + (int) (RockWork.hash(seed ^ 0x4070L, x, 0, 0) * 2);
            for (int y = 0; y <= height; y++) {
                shape.set(x, y, 0, Material.AIR);
                if (y <= 1 && RockWork.hash(seed ^ 0x4071L, x, y, 1) < 0.45) {
                    shape.set(x, y, 1, Material.AIR);
                }
            }
            shape.set(x, -1, 0, RockWork.hash(seed ^ 0x4072L, x, -1, 0) < 0.5 ? Material.GRAVEL : Material.STONE);
            for (int y = height + 1; y <= TOP - 1; y++) {
                if (!shape.block(x, y, 0).getType().isSolid()) {
                    shape.set(x, y, 0, Material.STONE);
                }
            }
        }
    }

    /**
     * What weather leaves on the face: vines hanging a few blocks from the lip in loose clusters, moss on the ledges where
     * a row steps back, and grass tufts on the top edge.
     */
    private static void weather(SiteShaping shape, long seed) {
        for (int x = FACE_X1; x <= FACE_X2; x++) {
            if (x >= NOTCH_X1 - 1 && x <= NOTCH_X2 + 1) {
                continue;
            }
            double cluster = SiteShaping.noise(seed ^ 0x71E5L, x / 3.0 + 0.4, 0.5);
            if (cluster < 0.5 || RockWork.hash(seed ^ 0x71E6L, x, 0, 0) < 0.3) {
                continue;
            }
            int length = 1 + (int) ((cluster - 0.5) * 2.0 * 5.0 * RockWork.hash(seed ^ 0x71E7L, x, 1, 0));
            int lipFront = front(seed, x, TOP - 1);
            for (int y = TOP - 1; y >= Math.max(1, TOP - 1 - length); y--) {
                int fz = front(seed, x, y);
                if (fz != lipFront || !shape.block(x, y, fz - 1).getType().isAir() || !shape.block(x, y, fz).getType().isSolid()) {
                    break;
                }
                MultipleFacing vine = (MultipleFacing) Material.VINE.createBlockData();
                vine.setFace(BlockFace.SOUTH, true);
                shape.set(x, y, fz - 1, vine);
            }
        }
        for (int x = FACE_X1; x <= FACE_X2; x++) {
            if (Math.abs(x) <= 3) {
                continue;
            }
            for (int y = 1; y < TOP - 1; y++) {
                int fz = front(seed, x, y);
                int lower = front(seed, x, y - 1);
                if (lower < fz && shape.block(x, y, lower).getType().isAir() && RockWork.rock(shape.block(x, y - 1, lower).getType())
                        && RockWork.hash(seed ^ 0x6055L, x, y, lower) < 0.6) {
                    shape.set(x, y, lower, Material.MOSS_CARPET);
                }
            }
        }
    }

    /**
     * The foot of the face: a scatter of fallen stones worked into the turf in noise patches (never a tile grid), and a few
     * boulders of two or three blocks lying where they came down, clear of the landing patch, the garden and the bands.
     */
    private static void foot(SiteShaping shape, long seed) {
        for (int x = -16; x <= 16; x++) {
            for (int z = -4; z <= -1; z++) {
                double patch = SiteShaping.noise(seed ^ 0x5C2EL, x / 2.1 + 0.4, z / 1.7 + 0.5) - (-1 - z) * 0.12;
                if (patch < 0.62 || shape.ground(x, z) != -1 || GARDEN.grow(1).contains(x, z) || (x >= NOTCH_X1 && x <= NOTCH_X2 && z >= -4)) {
                    continue;
                }
                double pick = RockWork.hash(seed ^ 0x5C30L, x, -1, z);
                shape.set(x, -1, z, pick < 0.5 ? Material.GRAVEL : pick < 0.75 ? Material.COBBLESTONE : Material.ANDESITE);
                if (SiteShaping.vegetation(shape.block(x, 0, z).getType())) {
                    shape.set(x, 0, z, Material.AIR);
                }
            }
        }
        int[][] boulders = {{-8, -2, 2}, {-13, -3, 3}, {7, -2, 2}, {16, -4, 2}, {-6, -11, 1}};
        for (int[] spot : boulders) {
            boulder(shape, seed, spot[0], spot[1], spot[2]);
        }
    }

    /** A boulder: a lump of mixed rock {@code size} across, a block or two high, with moss on its top. */
    private static void boulder(SiteShaping shape, long seed, int cx, int cz, int size) {
        for (int dx = 0; dx < size; dx++) {
            for (int dz = 0; dz < size; dz++) {
                if (size > 2 && (dx == 0 || dx == size - 1) && (dz == 0 || dz == size - 1) && RockWork.hash(seed, cx + dx, 3, cz + dz) < 0.7) {
                    continue;
                }
                int x = cx + dx;
                int z = cz + dz;
                int ground = shape.ground(x, z);
                int height = 1 + (RockWork.hash(seed ^ 0xB0BL, x, 0, z) < 0.5 || size == 1 ? 0 : 1);
                for (int y = ground + 1; y <= ground + height; y++) {
                    Material piece = BOULDER.get((int) (RockWork.hash(seed ^ 0xB0CL, x, y, z) * BOULDER.size()));
                    shape.set(x, y, z, piece);
                }
                if (RockWork.hash(seed ^ 0xB0DL, x, 1, z) < 0.5 && shape.block(x, ground + height + 1, z).getType().isAir()) {
                    shape.set(x, ground + height + 1, z, Material.MOSS_CARPET);
                }
            }
        }
    }

    /**
     * The vegetable patch below the bluff: rows of ripe carrots, potatoes, wheat and beets beyond a water channel, north of
     * the strip the herbalism set tills, all outside the bluff work zone, with a path worn to it from the beach.
     */
    private static void garden(SiteShaping shape, Nature nature, long seed) {
        Farmland soil = (Farmland) Material.FARMLAND.createBlockData();
        soil.setMoisture(soil.getMaximumMoisture());
        for (int x = GARDEN.x1(); x <= GARDEN.x2(); x++) {
            if (shape.ground(x, CHANNEL_Z) == -1 && x <= GARDEN.x2() - 1) {
                clearPlant(shape, x, 0, CHANNEL_Z);
                shape.set(x, -1, CHANNEL_Z, Material.WATER);
                shape.set(x, -2, CHANNEL_Z, Material.DIRT);
            }
            Material crop = CROPS.get(Math.floorMod(x * 7 + (int) (seed & 3), CROPS.size()));
            for (int z = GARDEN.z1(); z <= GARDEN.z2(); z++) {
                boolean ragged = (z == GARDEN.z1() || x == GARDEN.x2()) && RockWork.hash(seed ^ 0x6A4DL, x, 0, z) < 0.45;
                if (ragged || shape.ground(x, z) != -1) {
                    continue;
                }
                clearPlant(shape, x, 0, z);
                shape.set(x, -1, z, soil);
                Ageable ripe = (Ageable) crop.createBlockData();
                ripe.setAge(ripe.getMaximumAge());
                if (RockWork.hash(seed ^ 0x6A4EL, x, 1, z) < 0.88) {
                    shape.set(x, 0, z, ripe);
                }
            }
        }
        nature.path(List.of(new SiteShaping.Point(5, -18), new SiteShaping.Point(8, -13), new SiteShaping.Point(11, -10)), 1.1, 1.5, 3.0);
        nature.path(List.of(new SiteShaping.Point(CAMP.x() + 2, CAMP.z() + 1), new SiteShaping.Point(-4, -8), new SiteShaping.Point(3, -9),
                new SiteShaping.Point(8, -11)), 0.9, 1.8, 4.0);
    }

    private static void clearPlant(SiteShaping shape, int x, int y, int z) {
        if (SiteShaping.vegetation(shape.block(x, y, z).getType())) {
            shape.set(x, y, z, Material.AIR);
            if (SiteShaping.vegetation(shape.block(x, y + 1, z).getType())) {
                shape.set(x, y + 1, z, Material.AIR);
            }
        }
    }

    /**
     * Green: grass and flowers on the lawn and the knoll, rock showing through the knoll in a few lumps, spruce, oak and
     * birch on the knoll and the west lawn, a lighter scatter on the valley floor, nothing on the ledge or the garden.
     */
    private static void green(SiteShaping shape, Nature nature, long seed) {
        int[][] outcrops = {{-6, 11}, {3, 13}, {-11, 8}};
        for (int[] spot : outcrops) {
            boulder(shape, seed ^ 0x0C1L, spot[0], spot[1], 2);
        }
        DemoSite.Rect top = new DemoSite.Rect(-20, 1, 24, 20);
        SiteShaping.Mask lawn = new SiteShaping.Mask(top);
        SiteShaping.Mask grove = new SiteShaping.Mask(top);
        for (int x = top.x1(); x <= top.x2(); x++) {
            for (int z = top.z1(); z <= top.z2(); z++) {
                int ground = shape.ground(x, z);
                boolean grass = shape.block(x, ground, z).getType() == Material.GRASS_BLOCK;
                lawn.put(x, z, grass && !LEDGE.grow(1).contains(x, z) && z >= 2);
                boolean knoll = z >= 8 && z <= 16 && x >= -16 && x <= 8;
                boolean westLawn = x >= -16 && x <= -8 && z >= 3 && z <= 8;
                grove.put(x, z, grass && (knoll || westLawn));
            }
        }
        nature.flora(lawn, 0.32, 3.5, TOP_FLORA);
        nature.trees(grove, 12, 4.0, List.of(Nature.Species.SPRUCE, Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        DemoSite.Rect floor = new DemoSite.Rect(-18, BEACH_Z + 2, 18, -2);
        SiteShaping.Mask meadow = new SiteShaping.Mask(floor);
        for (int x = floor.x1(); x <= floor.x2(); x++) {
            for (int z = floor.z1(); z <= floor.z2(); z++) {
                int ground = shape.ground(x, z);
                meadow.put(x, z, shape.block(x, ground, z).getType() == Material.GRASS_BLOCK && !GARDEN.grow(1).contains(x, z));
            }
        }
        nature.flora(meadow, 0.26, 3.0, VALLEY_FLORA);
    }

    /** A lantern set down on a single block (a stone, or a barrel by the camp) on the ground at (x, z). */
    private static void cairn(SiteShaping shape, int x, int z, Material base) {
        int ground = shape.ground(x, z);
        shape.set(x, ground + 1, z, base);
        shape.set(x, ground + 2, z, Material.LANTERN);
    }

    /**
     * Light for night takes: the campfire on the beach with its seats, a lantern on a barrel and the site's prop cluster,
     * lanterns set on stones on the lawn back from the edge and at two spots along the foot of the face, and a lantern
     * hung under the notch over the barrels kept there.
     */
    private static void lights(SiteShaping shape, Nature nature) {
        nature.campfire(CAMP.x(), CAMP.z(), true);
        cairn(shape, CAMP.x() + 2, CAMP.z() - 2, Material.BARREL);
        cairn(shape, -6, 3, Material.MOSSY_COBBLESTONE);
        cairn(shape, 6, -3, Material.COBBLESTONE);
        cairn(shape, -5, -4, Material.MOSSY_COBBLESTONE);
        nature.hangingLantern(11, 4, 0);
        for (int[] cell : new int[][] {{13, 0}, {14, 0}}) {
            if (shape.block(cell[0], 0, cell[1]).getType().isAir() && shape.block(cell[0], -1, cell[1]).getType().isSolid()) {
                shape.set(cell[0], 0, cell[1], Material.BARREL);
            }
        }
        BuildingKit kit = new BuildingKit(shape);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), CAMP.x() - 2, CAMP.z() + 2, BlockFace.NORTH);
    }
}
