package art.arcane.adapt.gameplay.demo.sites;

import art.arcane.adapt.gameplay.demo.BuildingKit;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.gameplay.demo.NaturalPlan;
import art.arcane.adapt.gameplay.demo.Nature;
import art.arcane.adapt.gameplay.demo.SiteDresser;
import art.arcane.adapt.gameplay.demo.SiteShaping;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;

/**
 * A building lot on the north edge of village B, with five viewpoints. A stone house is going up south of the lake
 * (x -6..6, z -20..-14): stone-brick piers, the west bay of the front walled to the plate with its window opening still
 * empty, the east bay only a footing course, rafters over the west half and a scaffold tower on the east wall. The two
 * frame viewpoints stand on the trodden strip in front of it, one before each bay, so the architect sets build their
 * window, logs, plank wall, elevator wall and lamp signal into the house front instead of onto bare lawn. Home is the
 * cleared plot south of the house; verge is the grass beside the village track below the south slope; bank is the foot
 * of a spur of that slope, where the ledge set builds a rock outcrop against the rise. Bare ground comes only from feet:
 * the track from the village to the door gap, the strip along the house front, and the spots where stock is handled.
 */
public final class LotDresser implements SiteDresser {
    private static final int REACH = 6;
    private static final double RELIEF = 0.55;
    private static final int HX1 = -6;
    private static final int HX2 = 6;
    private static final int HZ_FRONT = -14;
    private static final int HZ_BACK = -20;
    private static final int PLATE = 4;
    private static final DemoSite.Rect HOUSE = new DemoSite.Rect(HX1, HZ_BACK, HX2, HZ_FRONT);
    private static final DemoSite.Rect SPUR = new DemoSite.Rect(-11, 22, 5, 31);
    private static final DemoSite.Rect SHAPED = new DemoSite.Rect(-16, -12, 30, 36);

    @Override
    public void dress(SiteShaping shape) {
        DemoSite site = shape.site();
        HomeCraft craft = new HomeCraft(shape);
        Nature nature = new Nature(shape);
        DemoSite.Pad bankPad = site.pads().stream().filter(pad -> pad.rect().contains(site.viewpoint("bank").at().x(),
                site.viewpoint("bank").at().z())).findFirst().orElseThrow();
        for (DemoSite.Pad pad : site.pads()) {
            FieldWork.removeTrees(shape, pad.rect().grow(4), pad.y() - 4, pad.y() + pad.clear());
            shape.clearVegetation(pad.rect().grow(REACH), pad.y() - 2, pad.y() + pad.clear(), false);
            fillWater(shape, pad.rect().grow(3));
        }
        nature.pad(new DemoSite.Rect(HX1 - 2, HZ_BACK - 1, HX2 + 6, HZ_FRONT + 1), 0, 8, 3, null, 0.3, (x, z) -> true);
        spur(shape, bankPad);
        for (DemoSite.Pad pad : site.pads()) {
            nature.pad(pad.rect(), pad.y(), pad.clear(), REACH, null, RELIEF,
                    (x, z) -> !HOUSE.grow(2).contains(x, z) && !SPUR.contains(x, z));
        }
        List<DemoSite.Rect> keep = new ArrayList<>();
        for (DemoSite.Pad pad : site.pads()) {
            keep.add(pad.rect().grow(1));
        }
        keep.add(HOUSE.grow(3));
        keep.add(SPUR);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            keep.add(band.rect().grow(1));
        }
        HomeCraft.warp(shape, SHAPED, keep, 3.5, 7.0, 1, 0x10E5L);
        for (DemoSite.CameraBand band : site.cameraBands()) {
            shape.clearVegetation(band.rect(), band.y1() - 1, band.y2(), true);
            FieldWork.capSoft(shape, band.rect(), band.y1() - 1, 2);
        }
        house(craft);
        scaffold(craft);
        stock(craft);
        nature.path(List.of(new SiteShaping.Point(9, 27), new SiteShaping.Point(8, 22), new SiteShaping.Point(4, 13), new SiteShaping.Point(2, 3),
                new SiteShaping.Point(4, -8), new SiteShaping.Point(3, HZ_FRONT + 1)), 0.45, 2.2, 3.0);
        nature.path(List.of(new SiteShaping.Point(HX1, HZ_FRONT + 2), new SiteShaping.Point(HX2 + 2, HZ_FRONT + 2)), 0.4, 0.8, 2.0);
        nature.trample(new SiteShaping.Point(3, HZ_FRONT + 1), 1.8);
        nature.trample(new SiteShaping.Point(HX2 + 3, -17), 1.6);
        nature.trample(new SiteShaping.Point(HX1 - 3, -17), 1.4);
        BuildingKit kit = new BuildingKit(shape);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 0)), 16, 19, BlockFace.WEST);
        kit.cluster(NaturalPlan.cluster(NaturalPlan.ordinal(shape.siteIndex(), 1)), HX1 - 6, -19, BlockFace.EAST);
        shore(shape, nature);
        regrow(shape, nature, site, bankPad);
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(-35, -14, -25, 16), 1, 6, shape.seed() ^ 0x35L), 8, 4.0,
                List.of(Nature.Species.OAK, Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(-4, 29, 16, 37), 1, 6, shape.seed() ^ 0x27L), 4, 5.0,
                List.of(Nature.Species.OAK, Nature.Species.BIRCH));
        nature.trees(SiteShaping.irregular(new DemoSite.Rect(-14, 28, -6, 36), 1, 5, shape.seed() ^ 0x28L), 2, 5.0,
                List.of(Nature.Species.OAK, Nature.Species.OAK));
        HomeCraft.clearSightLines(shape);
        craft.settleWater();
        craft.settleGround();
        craft.settleLeaves();
        craft.connect();
        FieldWork.clearOres(shape);
        FieldWork.report(shape);
    }

    /** Fills water inside the rect (a pad's work zone) to the surrounding ground so the pond stops at its edge. */
    private static void fillWater(SiteShaping shape, DemoSite.Rect rect) {
        BlockData dirt = Material.DIRT.createBlockData();
        BlockData grass = Material.GRASS_BLOCK.createBlockData();
        for (int x = rect.x1(); x <= rect.x2(); x++) {
            for (int z = rect.z1(); z <= rect.z2(); z++) {
                int ground = shape.ground(x, z);
                int surface = shape.surface(x, z);
                if (surface <= ground) {
                    continue;
                }
                for (int y = ground + 1; y < surface; y++) {
                    shape.set(x, y, z, dirt);
                }
                shape.set(x, surface, z, grass);
            }
        }
    }

    /**
     * Raises a spur of the south slope behind the bank pad: its crest stands level with the top of the ledge outcrop just
     * behind it, falls away sideways and to the south into the natural slope along a noisy edge, with stone breaking the
     * turf on its steep west and east flanks and a couple of boulders at the foot.
     */
    private static void spur(SiteShaping shape, DemoSite.Pad pad) {
        int crestX = (pad.rect().x1() + pad.rect().x2()) / 2;
        int back = pad.rect().z2() + 1;
        int crest = pad.y() + 3;
        BlockData dirt = Material.DIRT.createBlockData();
        BlockData grass = Material.GRASS_BLOCK.createBlockData();
        long seed = shape.seed() ^ 0x5B0EL;
        for (int x = SPUR.x1(); x <= SPUR.x2(); x++) {
            for (int z = SPUR.z1(); z <= SPUR.z2(); z++) {
                double side = Math.max(0, Math.abs(x - crestX) - 2.5) * 0.75;
                double along = Math.max(0, z - back - 5) * 0.35 + Math.max(0, back - z) * 3.0;
                double wobble = SiteShaping.noise(seed, x / 3.0 + 0.4, z / 3.0 + 0.2) * 1.4 - 0.4;
                int target = (int) Math.round(crest - side - along + wobble);
                int ground = shape.ground(x, z);
                if (target <= ground) {
                    continue;
                }
                Material top = shape.block(x, ground, z).getType();
                if (top != Material.GRASS_BLOCK && top != Material.DIRT && top != Material.COARSE_DIRT) {
                    continue;
                }
                HomeCraft.clearPlant(shape, x, ground + 1, z);
                for (int y = ground; y < target; y++) {
                    boolean flank = target - y >= 2 && NaturalPlan.hash(seed ^ y, x, z) < (z <= back + 1 ? 0.75 : 0.35);
                    shape.set(x, y, z, flank ? (NaturalPlan.hash(seed ^ 0x77L, x, y) < 0.5 ? Material.ANDESITE : Material.STONE).createBlockData() : dirt);
                }
                shape.set(x, target, z, grass);
            }
        }
        for (int[] rock : new int[][] {{pad.rect().x1() - 1, back - 1}, {pad.rect().x2() + 2, back}}) {
            int ground = shape.ground(rock[0], rock[1]);
            shape.set(rock[0], ground + 1, rock[1], Material.MOSSY_COBBLESTONE);
            shape.set(rock[0] + 1, ground + 1, rock[1], Material.ANDESITE);
        }
    }

    /**
     * The house frame. A cobblestone footing with the floor half boarded; stone-brick piers at the corners and at x 0 on
     * the front, oak posts at the back. The west bay of the front is stone brick to the plate with its window opening
     * still empty; the east bay is one footing course with a few boards. The west wall stands to the plate with a window
     * gap, the back wall steps down from west to east, the east wall is two courses under the scaffold. Rafters stand over
     * the west half only, the last pair on the south side alone, with boards laid on the north slope of the first bay.
     */
    private static void house(HomeCraft craft) {
        BlockData cobble = Material.COBBLESTONE.createBlockData();
        BlockData bricks = Material.STONE_BRICKS.createBlockData();
        BlockData planks = Material.SPRUCE_PLANKS.createBlockData();
        BlockData post = HomeCraft.log(Material.OAK_LOG, Axis.Y);
        craft.fill(HX1 - 1, 0, HZ_BACK - 1, HX2 + 1, 10, HZ_FRONT, Material.AIR);
        craft.fill(HX1, -2, HZ_BACK, HX2, -1, HZ_FRONT, cobble);
        for (int x = HX1 + 1; x <= HX2 - 1; x++) {
            for (int z = HZ_BACK + 1; z <= HZ_FRONT - 1; z++) {
                boolean laid = x <= 0 || SiteShaping.noise(craft.shape().seed(), x / 1.3, z / 1.3) > 0.6;
                craft.set(x, -1, z, laid ? Material.SPRUCE_PLANKS : Material.DIRT);
            }
        }
        craft.walls(HX1, HZ_BACK, HX2, HZ_FRONT, 0, 0, cobble);
        craft.set(3, 0, HZ_FRONT, Material.AIR);
        for (int x = HX1 + 1; x <= -1; x++) {
            for (int y = 1; y <= 3; y++) {
                boolean opening = x >= -4 && x <= -2 && y <= 2;
                if (!opening) {
                    craft.set(x, y, HZ_FRONT, (x * 5 + y * 3) % 7 == 0 ? Material.MOSSY_STONE_BRICKS.createBlockData()
                            : (x + y * 2) % 9 == 0 ? Material.CRACKED_STONE_BRICKS.createBlockData() : bricks);
                }
            }
        }
        craft.set(4, 1, HZ_FRONT, planks);
        craft.set(5, 1, HZ_FRONT, planks);
        craft.fill(HX1, 1, HZ_BACK + 1, HX1, 3, HZ_FRONT - 1, bricks);
        craft.set(HX1, 2, -17, Material.AIR);
        craft.set(HX1, 2, -16, Material.AIR);
        craft.fill(HX1 + 1, 1, HZ_BACK, -1, 3, HZ_BACK, planks);
        craft.fill(0, 1, HZ_BACK, 2, 2, HZ_BACK, planks);
        craft.set(3, 1, HZ_BACK, planks);
        craft.fill(HX2, 1, HZ_BACK + 1, HX2, 1, HZ_FRONT - 2, bricks);
        for (int y = 0; y <= PLATE; y++) {
            craft.set(HX1, y, HZ_FRONT, y % 2 == 0 ? Material.CHISELED_STONE_BRICKS.createBlockData() : bricks);
            craft.set(0, y, HZ_FRONT, bricks);
            craft.set(HX1, y, HZ_BACK, post);
            craft.set(0, y, HZ_BACK, post);
            if (y <= 2) {
                craft.set(HX2, y, HZ_BACK, post);
                craft.set(HX2, y, HZ_FRONT, bricks);
            }
        }
        BlockData beamX = HomeCraft.log(Material.OAK_LOG, Axis.X);
        BlockData beamZ = HomeCraft.log(Material.OAK_LOG, Axis.Z);
        craft.fill(HX1 + 1, PLATE, HZ_FRONT, -1, PLATE, HZ_FRONT, planks);
        craft.fill(HX1 + 1, PLATE, HZ_BACK, -1, PLATE, HZ_BACK, beamX);
        craft.fill(HX1, PLATE, HZ_BACK + 1, HX1, PLATE, HZ_FRONT - 3, beamZ);
        craft.fill(HX1, PLATE, HZ_FRONT - 2, HX1, PLATE, HZ_FRONT - 1, planks);
        int[] pairs = {HX1, -4, -2};
        for (int index = 0; index < pairs.length; index++) {
            int x = pairs[index];
            for (int step = 0; step < 3; step++) {
                craft.set(x, PLATE + 1 + step, HZ_FRONT - step, HomeCraft.stairs(Material.OAK_STAIRS, BlockFace.NORTH, false));
                if (index < pairs.length - 1) {
                    craft.set(x, PLATE + 1 + step, HZ_BACK + step, HomeCraft.stairs(Material.OAK_STAIRS, BlockFace.SOUTH, false));
                }
            }
        }
        craft.fill(HX1, PLATE + 4, HZ_FRONT - 3, -4, PLATE + 4, HZ_FRONT - 3, beamX);
        for (int x = HX1 + 1; x <= -5; x++) {
            for (int step = 0; step < 3; step++) {
                craft.set(x, PLATE + 1 + step, HZ_BACK + step, HomeCraft.stairs(Material.SPRUCE_STAIRS, BlockFace.SOUTH, false));
            }
        }
        craft.set(-3, 0, -18, Material.CRAFTING_TABLE);
        craft.set(-2, 0, -19, HomeCraft.facing(Material.CHEST, BlockFace.SOUTH));
        craft.set(-4, 0, -19, Material.STONE_BRICK_SLAB.createBlockData());
    }

    /** One scaffold tower against the east wall, where the next courses go up, with a short deck along the wall. */
    private static void scaffold(HomeCraft craft) {
        int x = HX2 + 1;
        int column = -17;
        craft.scaffoldColumn(x, column, 0, 3);
        for (int z = HZ_BACK + 1; z <= HZ_FRONT - 2; z++) {
            int distance = Math.abs(z - column);
            if (distance > 0 && distance <= 2) {
                craft.scaffoldDeck(x, 3, z, distance);
            }
        }
    }

    /** Timber east of the house where the scaffold is, dressed stone west of it, a part-used stack of boards by the door gap. */
    private static void stock(HomeCraft craft) {
        BlockData logX = HomeCraft.log(Material.OAK_LOG, Axis.X);
        for (int x = HX2 + 3; x <= HX2 + 6; x++) {
            for (int z = -20; z <= -18; z++) {
                craft.set(x, 0, z, logX);
            }
            if (x <= HX2 + 5) {
                craft.set(x, 1, -20, logX);
                craft.set(x, 1, -19, logX);
            }
        }
        craft.set(HX2 + 4, 0, HZ_FRONT - 1, Material.SPRUCE_PLANKS);
        craft.set(HX2 + 5, 0, HZ_FRONT - 1, HomeCraft.slab(Material.SPRUCE_SLAB, false));
        craft.set(HX2 + 4, 1, HZ_FRONT - 1, HomeCraft.slab(Material.SPRUCE_SLAB, false));
        craft.fill(HX1 - 4, 0, -18, HX1 - 3, 0, -17, Material.STONE_BRICKS);
        craft.set(HX1 - 4, 1, -18, Material.STONE_BRICKS);
        craft.set(HX1 - 3, 1, -18, HomeCraft.slab(Material.STONE_BRICK_SLAB, false));
        craft.set(HX1 - 3, 0, -19, Material.COBBLESTONE);
        craft.set(HX1 - 5, 0, -17, HomeCraft.slab(Material.STONE_BRICK_SLAB, false));
    }

    /** Reeds, ferns and lily pads along the pond west of the plot, outside every work zone. */
    private static void shore(SiteShaping shape, Nature nature) {
        Random random = new Random(shape.seed() ^ 0x5803L);
        DemoSite.Rect pond = new DemoSite.Rect(-22, -26, -11, 0);
        for (int x = pond.x1(); x <= pond.x2(); x++) {
            for (int z = pond.z1(); z <= pond.z2(); z++) {
                int ground = shape.ground(x, z);
                int surface = shape.surface(x, z);
                if (surface > ground) {
                    if (shape.block(x, surface + 1, z).getType().isAir() && random.nextDouble() < 0.07) {
                        shape.set(x, surface + 1, z, Material.LILY_PAD);
                    }
                    continue;
                }
                if (!wetEdge(shape, x, ground, z) || shape.block(x, ground, z).getType() != Material.GRASS_BLOCK
                        || !shape.block(x, ground + 1, z).getType().isAir()) {
                    continue;
                }
                double clump = SiteShaping.noise(shape.seed() ^ 0x5804L, x / 3.0, z / 3.0);
                double roll = random.nextDouble();
                if (clump > 0.6 && roll < 0.6) {
                    int height = 1 + random.nextInt(3);
                    for (int dy = 1; dy <= height; dy++) {
                        shape.set(x, ground + dy, z, Material.SUGAR_CANE);
                    }
                } else if (roll < 0.25) {
                    shape.set(x, ground + 1, z, Material.FERN);
                }
            }
        }
        Nature.Flora bank = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.FERN, Material.BLUE_ORCHID),
                List.of(18, 10, 6, 1));
        SiteShaping.Mask margin = SiteShaping.irregular(new DemoSite.Rect(-26, -24, -14, 0), 1, 5, shape.seed() ^ 0xB4L);
        margin.minus(new DemoSite.Rect(-13, -13, 13, 11));
        nature.flora(margin, 0.4, 3.0, bank);
    }

    private static boolean wetEdge(SiteShaping shape, int x, int ground, int z) {
        for (int[] side : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            Block block = shape.block(x + side[0], ground, z + side[1]);
            if (block.getType() == Material.WATER) {
                return true;
            }
        }
        return false;
    }

    /**
     * Plains grass by biome over the outlines, sparse tufts on the cores, rank grass along the back of the house and the
     * piles, and on the spur long grass, ferns and oak bushes with stone showing between.
     */
    private static void regrow(SiteShaping shape, Nature nature, DemoSite site, DemoSite.Pad bankPad) {
        Nature.Flora tufts = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.OXEYE_DAISY, Material.CORNFLOWER), List.of(28, 1, 1));
        Nature.Flora rank = new Nature.Flora(List.of(Material.SHORT_GRASS, Material.TALL_GRASS, Material.BUSH, Material.FERN), List.of(16, 12, 3, 2));
        for (DemoSite.Pad pad : site.pads()) {
            SiteShaping.Mask apron = NaturalPlan.outline(pad.rect(), REACH, shape.seed());
            for (DemoSite.Pad other : site.pads()) {
                apron.minus(other.rect());
            }
            for (DemoSite.CameraBand band : site.cameraBands()) {
                apron.minus(band.rect());
            }
            apron.minus(HOUSE.grow(2));
            nature.flora(apron, 0.36, 5.0, null);
            nature.flora(SiteShaping.Mask.of(pad.rect()), 0.16, 4.0, tufts);
        }
        SiteShaping.Mask foot = SiteShaping.Mask.of(new DemoSite.Rect(HX1 - 6, HZ_BACK - 3, HX2 + 8, HZ_BACK - 1));
        nature.flora(foot, 0.5, 3.0, rank);
        SiteShaping.Mask spur = SiteShaping.irregular(SPUR, 1, 4, shape.seed() ^ 0x22L);
        spur.minus(bankPad.rect().grow(1));
        nature.flora(spur, 0.6, 3.0, rank);
        Random random = new Random(shape.seed() ^ 0xB054L);
        for (SiteShaping.Point point : SiteShaping.scatter(spur, 3, 5.0, random)) {
            if (!bankPad.rect().grow(3).contains(point.x(), point.z())) {
                nature.bush(point.x(), point.z(), Nature.Species.OAK, random);
            }
        }
        SiteShaping.Mask rise = SiteShaping.irregular(new DemoSite.Rect(6, 24, 22, 34), 1, 6, shape.seed() ^ 0x24L);
        nature.flora(rise, 0.5, 4.0, rank);
        for (SiteShaping.Point point : SiteShaping.scatter(rise, 3, 5.0, random)) {
            nature.bush(point.x(), point.z(), Nature.Species.OAK, random);
        }
    }
}
