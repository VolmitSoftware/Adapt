package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.List;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Chest;

/**
 * The cave: a mine driven north into the hill from the alcove in its south face. The drive is x -2..2, y 0..3 from the
 * mouth at z +1 back to z -13, its walls pitted and propped with timber sets, lit by a lantern at the mouth set and one
 * at the far end. Between z -9 and -3 it broke into an old dungeon (x -4..6) that nobody lit: mossy cobblestone, cobwebs,
 * a chest and a collapsed corner. The hill over the drive is one smoothed mass falling into the natural ridge. The mouth
 * is a ragged break in a weathered face; the ladder climbs a natural corner of the face west of it. Further west a narrow
 * cleft splits the mountain's south face, where the corridor set runs.
 */
public final class CaveDresser implements SiteDresser {
    private static final int TUNNEL_X = 2;
    private static final int MOUTH_Z = 1;
    private static final int BACK_Z = -13;
    private static final int CROWN = 9;
    private static final DemoSite.Rect CORE = new DemoSite.Rect(-5, -15, 7, 0);
    private static final DemoSite.Rect HILL = new DemoSite.Rect(-12, -20, 14, 1);
    private static final DemoSite.Rect ROOM = new DemoSite.Rect(-4, -9, 6, -3);
    private static final DemoSite.Rect TUNNEL = new DemoSite.Rect(-TUNNEL_X, BACK_Z, TUNNEL_X, MOUTH_Z);
    private static final DemoSite.Rect ALCOVE = new DemoSite.Rect(-4, 2, 3, 7);
    /** The corridor set's slot at the cleft viewpoint (-9, 0, 2): x -9..-8, z -2..6. */
    private static final DemoSite.Rect CLEFT = new DemoSite.Rect(-9, -2, -8, 6);
    private static final SiteShaping.Point SHAFT = new SiteShaping.Point(5, 6);
    private static final List<Material> SPOIL = List.of(Material.COBBLESTONE, Material.COBBLESTONE, Material.GRAVEL, Material.ANDESITE,
            Material.MOSSY_COBBLESTONE);
    private static final Nature.Flora SLOPE_FLORA = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN,
            Material.DANDELION, Material.AZURE_BLUET, Material.BUSH), List.of(50, 6, 14, 2, 2, 4));

    @Override
    public void dress(SiteShaping shape) {
        long seed = shape.seed();
        Nature nature = new Nature(shape);
        RockWork.Strata strata = RockWork.Strata.of(seed, 1.7, Material.STONE, Material.ANDESITE, Material.STONE, Material.STONE, Material.TUFF,
                Material.ANDESITE, Material.STONE);
        FieldWork.removeTrees(shape, new DemoSite.Rect(-14, -18, 12, 12), -4, 30);
        hill(shape, seed, strata);
        shoulder(shape, seed, strata);
        grooves(shape, seed, strata);
        alcove(shape, nature);
        tunnel(shape, seed, strata);
        dungeon(shape, seed);
        mouth(shape, seed, strata);
        cleft(shape, seed);
        ladderCorner(shape);
        DemoSite.Rect ladder = new DemoSite.Rect(-4, 1, -4, 1);
        nature.roughen(new DemoSite.Box(-16, -1, -14, 9, 22, 9), List.of(TUNNEL, ROOM, ALCOVE.grow(1), CLEFT.grow(1), ladder), 0.55);
        weatherFace(shape, seed, new DemoSite.Box(-18, -1, -6, 10, 22, 10), List.of(TUNNEL, ALCOVE, CLEFT, ladder));
        shaft(shape, nature, seed);
        slopes(shape, nature);
        DemoSite.Box all = new DemoSite.Box(-20, -26, -24, 20, 26, 20);
        shape.replaceOres(new DemoSite.Box(-18, -10, -20, 14, 24, 12), Material.STONE.createBlockData());
        RockWork.strayLeaves(shape, all);
        RockWork.supportLoose(shape, seed, all);
        RockWork.sealFluids(shape, seed, new DemoSite.Box(-16, -8, -18, 16, 14, 12));
        RockWork.sealLava(shape, seed, all);
        frames(shape, nature);
    }

    /** The hill's planned top: the crown over the drive and the dungeon, falling about a block and a half per column away. */
    private static int dome(long seed, int x, int z) {
        int dx = Math.max(0, Math.max(CORE.x1() - x, x - CORE.x2()));
        int dz = Math.max(0, Math.max(CORE.z1() - z, z - CORE.z2()));
        double away = Math.hypot(dx, dz * 1.3);
        double crown = CROWN + (SiteShaping.noise(seed ^ 0xD0E1L, x / 4.5 + 0.3, z / 4.5 + 0.7) - 0.5) * 3.0;
        return (int) Math.round(crown - away * 1.5);
    }

    /**
     * The hill made whole: each column rises to the larger of its natural height and the dome, then the raised field is
     * smoothed so a filled column never stands more than a block over a neighbour. Raised ground takes a grass skin where
     * the slope is gentle and stays bedded rock where it is steep.
     */
    private static void hill(SiteShaping shape, long seed, RockWork.Strata strata) {
        int w = HILL.x2() - HILL.x1() + 1;
        int d = HILL.z2() - HILL.z1() + 1;
        int[][] natural = new int[w][d];
        int[][] raised = new int[w][d];
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < d; j++) {
                int x = HILL.x1() + i;
                int z = HILL.z1() + j;
                natural[i][j] = shape.ground(x, z);
                boolean alcove = z >= 1 && x >= -4 && x <= 4;
                raised[i][j] = alcove ? natural[i][j] : Math.max(natural[i][j], dome(seed, x, z));
            }
        }
        int[][] top = new int[w][d];
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < d; j++) {
                double sum = 0;
                int count = 0;
                for (int a = -1; a <= 1; a++) {
                    for (int b = -1; b <= 1; b++) {
                        int ii = Math.clamp(i + a, 0, w - 1);
                        int jj = Math.clamp(j + b, 0, d - 1);
                        sum += raised[ii][jj];
                        count++;
                    }
                }
                top[i][j] = Math.max(natural[i][j], (int) Math.round(sum / count));
            }
        }
        for (int i = 0; i < w; i++) {
            for (int j = 0; j < d; j++) {
                int x = HILL.x1() + i;
                int z = HILL.z1() + j;
                if (Math.abs(x) <= TUNNEL_X + 4 && z >= BACK_Z - 2 && z <= 0) {
                    top[i][j] = Math.max(top[i][j], 8);
                }
                if (top[i][j] <= natural[i][j]) {
                    continue;
                }
                RockWork.mass(shape, x, z, top[i][j], top[i][j] + 6, strata);
                int steep = 0;
                for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int ii = Math.clamp(i + step[0], 0, w - 1);
                    int jj = Math.clamp(j + step[1], 0, d - 1);
                    steep = Math.max(steep, top[i][j] - top[ii][jj]);
                }
                if (steep <= 1 && SiteShaping.noise(seed ^ 0x5011L, x / 3.0 + 0.2, z / 3.0 + 0.4) > 0.22) {
                    shape.set(x, top[i][j], z, Material.GRASS_BLOCK);
                    shape.set(x, top[i][j] - 1, z, Material.DIRT);
                    if (RockWork.hash(seed, x, 1, z) < 0.6) {
                        shape.set(x, top[i][j] - 2, z, Material.DIRT);
                    }
                } else if (steep == 2 && RockWork.hash(seed ^ 0x5012L, x, 2, z) < 0.4) {
                    shape.set(x, top[i][j], z, Material.COARSE_DIRT);
                }
            }
        }
    }

    /**
     * The ridge east of the mouth eased into a shoulder: from the brow height at the mouth it falls about two blocks per
     * column south and east to the alcove floor, bare rock where it stays steep, grass where it lies back.
     */
    private static void shoulder(SiteShaping shape, long seed, RockWork.Strata strata) {
        for (int x = TUNNEL_X + 2; x <= TUNNEL_X + 10; x++) {
            for (int z = 1; z <= 6; z++) {
                int natural = shape.ground(x, z);
                double lie = 9.5 - (z - 1) * 2.4 - Math.max(0, x - 5) * 2.0
                        + (SiteShaping.noise(seed ^ 0x5401L, x / 2.5 + 0.2, z / 2.5 + 0.7) - 0.5) * 1.6;
                int target = Math.max(z >= 3 ? -1 : 0, (int) Math.round(lie));
                if (target >= natural) {
                    continue;
                }
                RockWork.mass(shape, x, z, target, natural + 12, strata);
                if (target <= 4 || SiteShaping.noise(seed ^ 0x5402L, x / 2.0, z / 2.0) > 0.45) {
                    shape.set(x, target, z, Material.GRASS_BLOCK);
                    shape.set(x, target - 1, z, Material.DIRT);
                }
            }
        }
    }

    /**
     * The fluted natural face west of the mouth: columns sunk two or more below the mean of their neighbours are filled
     * toward it, twice over, so the flutes read as one weathered face and not a row of pipes. The cleft and the ground in
     * front of it stay open.
     */
    private static void grooves(SiteShaping shape, long seed, RockWork.Strata strata) {
        DemoSite.Rect area = new DemoSite.Rect(-15, -3, -5, 10);
        for (int pass = 0; pass < 2; pass++) {
            int w = area.x2() - area.x1() + 1;
            int d = area.z2() - area.z1() + 1;
            int[][] heights = new int[w + 2][d + 2];
            for (int i = 0; i < w + 2; i++) {
                for (int j = 0; j < d + 2; j++) {
                    heights[i][j] = shape.ground(area.x1() - 1 + i, area.z1() - 1 + j);
                }
            }
            for (int i = 1; i <= w; i++) {
                for (int j = 1; j <= d; j++) {
                    int x = area.x1() - 1 + i;
                    int z = area.z1() - 1 + j;
                    if (x >= CLEFT.x1() - 2 && x <= CLEFT.x2() + 2 && z >= CLEFT.z1() - 1) {
                        continue;
                    }
                    int sum = 0;
                    for (int a = -1; a <= 1; a++) {
                        for (int b = -1; b <= 1; b++) {
                            sum += heights[i + a][j + b];
                        }
                    }
                    int mean = (int) Math.round((sum - heights[i][j]) / 8.0);
                    int natural = heights[i][j];
                    if (mean - natural < 2 || natural < 1) {
                        continue;
                    }
                    int target = mean - 1;
                    RockWork.mass(shape, x, z, target, target + 6, strata);
                    if (shape.block(x + 1, target, z).getType() == Material.GRASS_BLOCK
                            || shape.block(x - 1, target, z).getType() == Material.GRASS_BLOCK || RockWork.hash(seed, x, target, z) < 0.3) {
                        shape.set(x, target, z, Material.GRASS_BLOCK);
                        shape.set(x, target - 1, z, Material.DIRT);
                    }
                }
            }
        }
    }

    /**
     * The alcove floor: an organic pad of grass in front of the mouth, levelled only where the ladder and the shaft need
     * their footing and eased into the slope south. The track into the mine wanders up from the south and is trodden bare
     * at the mouth.
     */
    private static void alcove(SiteShaping shape, Nature nature) {
        Nature.Cover turf = (x, z, depth, worn) -> {
            if (depth == 0) {
                return Material.GRASS_BLOCK.createBlockData();
            }
            return (depth < 3 ? Material.DIRT : Material.STONE).createBlockData();
        };
        nature.pad(ALCOVE, 0, 5, 5, turf, 0.6, (x, z) -> z >= 2 && !(z <= 3 && Math.abs(x) >= 5));
        nature.path(List.of(new SiteShaping.Point(1, 2), new SiteShaping.Point(-1, 6), new SiteShaping.Point(1, 10), new SiteShaping.Point(4, 14)),
                0.6, 1.8, 4.0);
        nature.trample(new SiteShaping.Point(0, 2), 1.6);
    }

    /**
     * The drive: x -2..2, y 0..3 open from the mouth to the back, under a bedded roof. Its walls are pitted where rock came
     * away (a block back here and there, low and high), the roof has pockets, and the floor is gritty with rock, gravel and
     * loose cobble; spalled stones lie in the wall pits.
     */
    private static void tunnel(SiteShaping shape, long seed, RockWork.Strata strata) {
        BlockData air = Material.AIR.createBlockData();
        for (int z = BACK_Z - 1; z <= MOUTH_Z; z++) {
            for (int x = -TUNNEL_X - 2; x <= TUNNEL_X + 2; x++) {
                boolean inside = Math.abs(x) <= TUNNEL_X && z >= BACK_Z;
                for (int y = -1; y <= 5; y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (inside && y >= 0 && y <= 3) {
                        shape.set(x, y, z, air);
                    } else if (z < MOUTH_Z && (!type.isSolid() || RockWork.SOIL.contains(type))) {
                        shape.set(x, y, z, strata.pick(x, y, z));
                    }
                }
                if (inside) {
                    shape.set(x, -1, z, floor(seed, x, z, strata));
                }
            }
        }
        for (int z = BACK_Z; z <= MOUTH_Z - 1; z++) {
            if (ROOM.grow(1).contains(0, z) && z >= ROOM.z1() - 1 && z <= ROOM.z2() + 1) {
                continue;
            }
            for (int side : new int[] {-1, 1}) {
                int wall = side * (TUNNEL_X + 1);
                for (int y = 0; y <= 3; y++) {
                    double pit = SiteShaping.noise(seed ^ 0x9175L, z / 1.6 + 0.3 + side, y / 1.4 + 0.5);
                    if (pit > 0.66 && RockWork.rock(shape.block(wall + side, y, z).getType())) {
                        shape.set(wall, y, z, air);
                        if (y == 0 && RockWork.hash(seed ^ 0x9176L, wall, y, z) < 0.6) {
                            shape.set(wall, 0, z, SPOIL.get((int) (RockWork.hash(seed ^ 0x9177L, wall, 0, z) * SPOIL.size())));
                        }
                    }
                }
            }
            for (int x = -TUNNEL_X; x <= TUNNEL_X; x++) {
                if (SiteShaping.noise(seed ^ 0x9178L, x / 1.5 + 0.2, z / 1.5 + 0.7) > 0.7 && RockWork.rock(shape.block(x, 5, z).getType())) {
                    shape.set(x, 4, z, air);
                }
            }
        }
    }

    private static BlockData floor(long seed, int x, int z, RockWork.Strata strata) {
        double scatter = RockWork.hash(seed, x, -1, z);
        if (SiteShaping.noise(seed ^ 0x77L, x / 2.5, z / 2.5) > 0.7) {
            return Material.GRAVEL.createBlockData();
        }
        if (scatter < 0.12) {
            return Material.COBBLESTONE.createBlockData();
        }
        return strata.pick(x, -1, z);
    }

    /**
     * The old dungeon the drive broke into: a room of mossy cobblestone, open y 0..3 over x -4..6 and z -9..-3, its shell
     * a block thick wherever the hill's rock meets it. Cobwebs hang in the corners and from the ceiling, the chest stands
     * against the west wall, and the north-east corner has fallen in, its rubble heaped on the floor. No light of its own:
     * what reaches it comes from the drive.
     */
    private static void dungeon(SiteShaping shape, long seed) {
        BlockData air = Material.AIR.createBlockData();
        for (int x = ROOM.x1() - 1; x <= ROOM.x2() + 1; x++) {
            for (int z = ROOM.z1() - 1; z <= ROOM.z2() + 1; z++) {
                for (int y = -1; y <= 4; y++) {
                    boolean inside = ROOM.contains(x, z) && y >= 0 && y <= 3;
                    if (inside) {
                        shape.set(x, y, z, air);
                        continue;
                    }
                    if (TUNNEL.contains(x, z) && y >= 0 && y <= 3) {
                        continue;
                    }
                    double pick = RockWork.hash(seed ^ 0xD6L, x, y, z);
                    shape.set(x, y, z, pick < 0.6 ? Material.MOSSY_COBBLESTONE : pick < 0.93 ? Material.COBBLESTONE : Material.STONE);
                }
            }
        }
        for (int[] cell : new int[][] {{ROOM.x2() + 1, 2, ROOM.z1()}, {ROOM.x2() + 1, 3, ROOM.z1()}, {ROOM.x2() + 1, 3, ROOM.z1() + 1},
                {ROOM.x2(), 4, ROOM.z1()}, {ROOM.x2() - 1, 4, ROOM.z1()}}) {
            shape.set(cell[0], cell[1], cell[2], air);
        }
        int[][] rubble = {{ROOM.x2(), ROOM.z1(), 2}, {ROOM.x2() - 1, ROOM.z1(), 1}, {ROOM.x2(), ROOM.z1() + 1, 1}};
        for (int[] cell : rubble) {
            for (int y = 0; y < cell[2]; y++) {
                shape.set(cell[0], y, cell[1], SPOIL.get((int) (RockWork.hash(seed ^ 0xD7L, cell[0], y, cell[1]) * SPOIL.size())));
            }
        }
        int[][] webs = {{ROOM.x1(), 3, ROOM.z2()}, {ROOM.x2(), 3, ROOM.z2()}, {ROOM.x1(), 3, ROOM.z1() + 2}, {ROOM.x1() + 1, 3, ROOM.z1()},
                {4, 3, -6}, {ROOM.x1(), 0, ROOM.z2()}};
        for (int[] web : webs) {
            if (shape.block(web[0], web[1], web[2]).getType().isAir()) {
                shape.set(web[0], web[1], web[2], Material.COBWEB);
            }
        }
        Chest chest = (Chest) Material.CHEST.createBlockData();
        chest.setFacing(BlockFace.EAST);
        shape.set(ROOM.x1(), 0, ROOM.z1() + 1, chest);
    }

    /**
     * The mouth: a ragged break in the face at z 0, not a doorway. The brow sits higher in the west and wanders a block or
     * two over the drive, the jambs are knocked back a block at different heights, and spoil from the drive lies heaped
     * east of the entrance, off the alcove floor. Soil the cut left showing round the break turns to rock. The drive's
     * first row (z 1) lies in the open alcove with no roof.
     */
    private static void mouth(SiteShaping shape, long seed, RockWork.Strata strata) {
        for (int z = MOUTH_Z - 1; z <= MOUTH_Z - 1; z++) {
            for (int x = -TUNNEL_X - 1; x <= TUNNEL_X + 1; x++) {
                double lift = SiteShaping.noise(seed ^ 0xB0L, x / 1.7 + 0.3, z / 1.3 + 0.6);
                int brow = 3 + (int) Math.round(lift * 2.2) + (x < 0 ? 1 : 0);
                boolean jamb = Math.abs(x) > TUNNEL_X;
                if (jamb && SiteShaping.noise(seed ^ 0xB3L, z / 1.2 + 0.4, x / 2.0 + 0.1) < 0.45) {
                    continue;
                }
                int low = jamb ? 1 + (RockWork.hash(seed ^ 0xB1L, x, 0, z) < 0.5 ? 1 : 0) : 0;
                int high = jamb ? brow - 1 : brow;
                for (int y = low; y <= high; y++) {
                    shape.set(x, y, z, Material.AIR);
                }
                if (!shape.block(x, high + 1, z).getType().isSolid()) {
                    shape.set(x, high + 1, z, strata.pick(x, high + 1, z));
                }
            }
        }
        shape.set(-TUNNEL_X - 1, 0, MOUTH_Z + 1, Material.MOSSY_COBBLESTONE);
        for (int x = -TUNNEL_X - 3; x <= TUNNEL_X + 3; x++) {
            for (int y = 0; y <= 9; y++) {
                for (int z = MOUTH_Z - 2; z <= MOUTH_Z; z++) {
                    Material type = shape.block(x, y, z).getType();
                    boolean open = shape.block(x, y, z + 1).getType().isAir() || shape.block(x, y - 1, z).getType().isAir();
                    if (open && RockWork.SOIL.contains(type) && !shape.block(x, y + 1, z).getType().isAir()) {
                        shape.set(x, y, z, strata.pick(x, y, z));
                    }
                }
            }
        }
        int[][] spoil = {{4, 1, 1}, {4, 2, 2}, {4, 3, 1}, {5, 2, 1}, {5, 3, 1}};
        for (int[] cell : spoil) {
            RockWork.rubble(shape, seed ^ 0x5B0L, cell[0], cell[1], cell[2], SPOIL);
        }
    }

    /**
     * The cleft in the mountain's south face west of the mine: a slot two wide (x -9..-8) running from z 6 in to z -2,
     * open to the sky, with a gritty floor and a scree fan where it opens onto the slope. Its walls are the mountain's own
     * rock: banded, blotched with andesite, tuff and gravel, mossy low down, with soil and roots near the top. The corridor
     * set's walls stay exactly here, so the set builder finds them solid and keeps them.
     */
    private static void cleft(SiteShaping shape, long seed) {
        BlockData air = Material.AIR.createBlockData();
        for (int z = CLEFT.z1(); z <= CLEFT.z2() + 1; z++) {
            for (int x = CLEFT.x1(); x <= CLEFT.x2(); x++) {
                for (int y = 0; y <= 30; y++) {
                    if (!shape.block(x, y, z).getType().isAir()) {
                        shape.set(x, y, z, air);
                    }
                }
                double pick = RockWork.hash(seed ^ 0xC1EL, x, -1, z);
                shape.set(x, -1, z, pick < 0.35 ? Material.GRAVEL : pick < 0.5 ? Material.COBBLESTONE : pick < 0.6 ? Material.MOSSY_COBBLESTONE
                        : Material.STONE);
                shape.set(x, -2, z, Material.STONE);
            }
            for (int x : new int[] {CLEFT.x1() - 1, CLEFT.x2() + 1}) {
                int top = shape.ground(x, z);
                for (int y = -1; y <= top; y++) {
                    if (RockWork.rock(shape.block(x, y, z).getType()) || RockWork.SOIL.contains(shape.block(x, y, z).getType())) {
                        shape.set(x, y, z, wallRock(seed, x, y, z, top));
                    }
                }
            }
        }
        for (int z = CLEFT.z2() - 1; z <= CLEFT.z2() + 3; z++) {
            for (int x = CLEFT.x1() - 4; x <= CLEFT.x2() + 3; x++) {
                if (x > CLEFT.x1() - 3 && x < CLEFT.x2() + 3 || RockWork.hash(seed ^ 0xC1FL, x, 0, z) < 0.45) {
                    continue;
                }
                int ground = shape.ground(x, z);
                if (ground <= 1 && shape.block(x, ground + 1, z).getType().isAir()) {
                    shape.set(x, ground + 1, z, SPOIL.get((int) (RockWork.hash(seed ^ 0xC20L, x, ground, z) * SPOIL.size())));
                }
            }
        }
    }

    /**
     * The rock of an exposed wall: the bedding of the hill broken by blotches of andesite and tuff, pockets of gravel with
     * rock under them, moss low down where water runs, a thin coal streak, and dirt and rooted dirt in the top three rows.
     */
    private static BlockData wallRock(long seed, int x, int y, int z, int top) {
        if (y >= top - 2) {
            return (y == top ? Material.GRASS_BLOCK : RockWork.hash(seed ^ 0x3A1L, x, y, z) < 0.35 ? Material.ROOTED_DIRT : Material.DIRT)
                    .createBlockData();
        }
        double blot = SiteShaping.noise(seed ^ 0x3A2L, (x + z) / 2.2 + y * 0.21, y / 2.0 + 0.4);
        double pocket = SiteShaping.noise(seed ^ 0x3A3L, (x - z) / 1.8 + 0.3, y / 1.6 + 0.8);
        if (NaturalPlan.seam(seed ^ 0x3A4L, z, y, 9.0, 1.0)) {
            return Material.COAL_ORE.createBlockData();
        }
        if (y <= 2 && SiteShaping.noise(seed ^ 0x3A5L, z / 1.7 + 0.5, y / 1.3) > 0.45) {
            return (RockWork.hash(seed, x, y, z) < 0.6 ? Material.MOSSY_COBBLESTONE : Material.MOSS_BLOCK).createBlockData();
        }
        if (pocket > 0.8 && y > 0) {
            return Material.GRAVEL.createBlockData();
        }
        if (blot > 0.68) {
            return Material.ANDESITE.createBlockData();
        }
        if (blot < 0.25) {
            return Material.TUFF.createBlockData();
        }
        if (RockWork.hash(seed ^ 0x3A6L, x, y, z) < 0.06) {
            return Material.COBBLESTONE.createBlockData();
        }
        return RockWork.rock(seed, x, y, z);
    }

    /**
     * The corner of the west face the ladder set climbs: the cell in front of the face at x -4, z 1 open from the floor up,
     * the buttress west of it stepping down and the jamb east of it falling away above the mouth, so the ladder runs up a
     * corner of the face and not a slot.
     */
    private static void ladderCorner(SiteShaping shape) {
        for (int y = 0; y <= 22; y++) {
            if (!shape.block(-4, y, 1).getType().isAir()) {
                shape.set(-4, y, 1, Material.AIR);
            }
            if (y >= 6 && !shape.block(-3, y, 1).getType().isAir()) {
                shape.set(-3, y, 1, Material.AIR);
            }
            if (y >= 11 && !shape.block(-5, y, 1).getType().isAir()) {
                shape.set(-5, y, 1, Material.AIR);
            }
        }
        shape.set(-4, -1, 1, Material.GRASS_BLOCK);
    }

    /**
     * Weathers the bare rock of the faces in the box: exposed stone takes andesite and tuff blotches and the odd cobble,
     * rock with open air over it grows moss here and there so the flutes and steps read as ledges, and moss creeps up the
     * lowest rows. The drive, the cleft, the alcove and the ladder corner stay as they are.
     */
    private static void weatherFace(SiteShaping shape, long seed, DemoSite.Box box, List<DemoSite.Rect> keep) {
        for (int x = box.x1(); x <= box.x2(); x++) {
            for (int z = box.z1(); z <= box.z2(); z++) {
                boolean kept = false;
                for (DemoSite.Rect rect : keep) {
                    kept |= rect.grow(1).contains(x, z);
                }
                if (kept) {
                    continue;
                }
                for (int y = box.y1(); y <= box.y2(); y++) {
                    Material type = shape.block(x, y, z).getType();
                    if (type != Material.STONE && type != Material.ANDESITE && type != Material.TUFF) {
                        continue;
                    }
                    boolean above = shape.block(x, y + 1, z).getType().isAir();
                    boolean side = shape.block(x + 1, y, z).getType().isAir() || shape.block(x - 1, y, z).getType().isAir()
                            || shape.block(x, y, z + 1).getType().isAir() || shape.block(x, y, z - 1).getType().isAir();
                    if (above && RockWork.hash(seed ^ 0x7E0L, x, y, z) < 0.35) {
                        shape.set(x, y, z, Material.MOSS_BLOCK);
                        continue;
                    }
                    if (!side) {
                        continue;
                    }
                    double blot = SiteShaping.noise(seed ^ 0x7E2L, x / 2.4 + y * 0.17, z / 2.4 - y * 0.23);
                    if (y <= 1 && SiteShaping.noise(seed ^ 0x7E3L, x / 2.0, z / 2.0) > 0.55) {
                        shape.set(x, y, z, Material.MOSSY_COBBLESTONE);
                    } else if (blot > 0.72) {
                        shape.set(x, y, z, Material.ANDESITE);
                    } else if (blot < 0.2) {
                        shape.set(x, y, z, Material.TUFF);
                    } else if (RockWork.hash(seed ^ 0x7E4L, x, y, z) < 0.05) {
                        shape.set(x, y, z, Material.COBBLESTONE);
                    }
                }
            }
        }
    }

    /**
     * Where the excavation shaft sinks: ground trodden bare round the spot someone has been digging, and the dug soil
     * heaped in a low mound beside it.
     */
    private static void shaft(SiteShaping shape, Nature nature, long seed) {
        nature.trample(SHAFT, 2.6);
        int[][] heap = {{SHAFT.x() + 3, SHAFT.z() - 1}, {SHAFT.x() + 3, SHAFT.z()}, {SHAFT.x() + 4, SHAFT.z()}, {SHAFT.x() + 3, SHAFT.z() + 1}};
        for (int[] cell : heap) {
            int ground = shape.ground(cell[0], cell[1]);
            if (shape.block(cell[0], ground + 1, cell[1]).getType().isAir() || SiteShaping.vegetation(shape.block(cell[0], ground + 1, cell[1]).getType())) {
                double pick = RockWork.hash(seed ^ 0x5AFL, cell[0], ground, cell[1]);
                shape.set(cell[0], ground + 1, cell[1], pick < 0.6 ? Material.COARSE_DIRT : pick < 0.85 ? Material.DIRT : Material.GRAVEL);
            }
        }
    }

    /** Grass, ferns and the odd flower on the hill's soil, kept off the alcove floor where the sets stand. */
    private static void slopes(SiteShaping shape, Nature nature) {
        DemoSite.Rect area = new DemoSite.Rect(-16, -20, 16, 14);
        SiteShaping.Mask soil = new SiteShaping.Mask(area);
        for (int x = area.x1(); x <= area.x2(); x++) {
            for (int z = area.z1(); z <= area.z2(); z++) {
                int ground = shape.ground(x, z);
                boolean grass = shape.block(x, ground, z).getType() == Material.GRASS_BLOCK;
                boolean kept = ALCOVE.grow(1).contains(x, z) || TUNNEL.contains(x, z) || CLEFT.grow(1).contains(x, z)
                        || new DemoSite.Rect(SHAFT.x() - 2, SHAFT.z() - 2, SHAFT.x() + 2, SHAFT.z() + 2).contains(x, z);
                soil.put(x, z, grass && !kept);
            }
        }
        nature.flora(soil, 0.3, 4.0, SLOPE_FLORA);
    }

    /**
     * Timber sets of spruce fence and plank where the drive needs propping: one just inside the mouth (its east post rotted to a stub)
     * with a lantern on its beam, one past the dungeon with the drive's other lantern. Nothing lights the dungeon.
     */
    private static void frames(SiteShaping shape, Nature nature) {
        frame(shape, -1, false);
        nature.hangingLantern(-1, 3, -1);
        frame(shape, BACK_Z + 2, true);
        nature.hangingLantern(1, 3, BACK_Z + 2);
    }

    private static void frame(SiteShaping shape, int z, boolean whole) {
        BlockData post = Material.SPRUCE_FENCE.createBlockData();
        BlockData beam = Material.SPRUCE_PLANKS.createBlockData();
        for (int y = 0; y <= 3; y++) {
            shape.set(-TUNNEL_X - 1, y, z, post);
            if (whole || y <= 1) {
                shape.set(TUNNEL_X + 1, y, z, post);
            }
        }
        for (int x = -TUNNEL_X - 1; x <= TUNNEL_X + 1; x++) {
            shape.set(x, 4, z, beam);
        }
    }
}
