package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TradeArtTest {
    private static final Vec3 ORIGIN = new Vec3(10.5D, 64.0D, 10.5D);
    private static final double EPSILON = 1.0E-6D;

    private static final class Recorder implements CueKit.Sink {
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
        }

        @Override
        public boolean known(Id particle) {
            return true;
        }

        @Override
        public double density() {
            return 1.0D;
        }

        @Override
        public Vec3 motion(int entityId) {
            return null;
        }

        @Override
        public Vec3 look(int entityId) {
            return null;
        }

        @Override
        public Vec3 position(UUID entity) {
            return null;
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return false;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(mesh);
        }
    }

    private static CueKit kit(Recorder sink, Vec3 anchor, int age) {
        return new CueKit(sink, age, 20, false, anchor, FxArgs.EMPTY, -1, Id.adapt("excavation"), new Random(3));
    }

    private static List<WorldMeshes.Batch> drawn(WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        return WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F);
    }

    private static List<Vec3> points(WorldMeshes.Mesh mesh) {
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : drawn(mesh)) {
            float[] vertices = batch.vertices();
            for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(batch.originX() + vertices[at], batch.originY() + vertices[at + 1],
                        batch.originZ() + vertices[at + 2]));
            }
        }
        return points;
    }

    private static Id texture(String name) {
        return Id.minecraft("textures/block/" + name + ".png");
    }

    private static Predicate<Id> only(String... names) {
        Set<Id> present = new java.util.HashSet<>();
        for (String name : names) {
            present.add(texture(name));
        }
        return present::contains;
    }

    @AfterEach
    void clearMeshes() {
        WorldMeshes.clear();
    }

    @Test
    void blockTextureUsesTheBlocksOwnTextureWithoutAnAllowlist() {
        Predicate<Id> vanilla = only("bricks", "crying_obsidian", "purpur_block", "smooth_basalt", "nether_bricks");
        assertEquals(texture("bricks"), BlockTextures.resolve(Id.minecraft("bricks"), vanilla));
        assertEquals(texture("crying_obsidian"), BlockTextures.resolve(Id.minecraft("crying_obsidian"), vanilla));
        assertEquals(texture("purpur_block"), BlockTextures.resolve(Id.minecraft("purpur_block"), vanilla));
        assertEquals(texture("smooth_basalt"), BlockTextures.resolve(Id.minecraft("smooth_basalt"), vanilla));
        Id modded = Id.parse("create:andesite_casing");
        Id moddedTexture = Id.parse("create:textures/block/andesite_casing.png");
        assertEquals(moddedTexture, BlockTextures.resolve(modded, moddedTexture::equals));
    }

    @Test
    void blockTextureFollowsSideAndFamilyRules() {
        Predicate<Id> vanilla = only("basalt_side", "basalt_top", "oak_log", "crimson_stem", "dirt", "grass_block_top",
                "snow", "magma", "podzol_top", "podzol_side", "stone_bricks", "oak_planks", "suspicious_sand_0",
                "copper_block", "bone_block_side", "deepslate_tiles", "quartz_block_bottom");
        assertEquals(texture("basalt_side"), BlockTextures.resolve(Id.minecraft("basalt"), vanilla));
        assertEquals(texture("bone_block_side"), BlockTextures.resolve(Id.minecraft("bone_block"), vanilla));
        assertEquals(texture("oak_log"), BlockTextures.resolve(Id.minecraft("oak_wood"), vanilla));
        assertEquals(texture("crimson_stem"), BlockTextures.resolve(Id.minecraft("crimson_hyphae"), vanilla));
        assertEquals(texture("dirt"), BlockTextures.resolve(Id.minecraft("grass_block"), vanilla));
        assertEquals(texture("snow"), BlockTextures.resolve(Id.minecraft("snow_block"), vanilla));
        assertEquals(texture("magma"), BlockTextures.resolve(Id.minecraft("magma_block"), vanilla));
        assertEquals(texture("podzol_top"), BlockTextures.resolve(Id.minecraft("podzol"), vanilla));
        assertEquals(texture("stone_bricks"), BlockTextures.resolve(Id.minecraft("stone_brick_stairs"), vanilla));
        assertEquals(texture("deepslate_tiles"), BlockTextures.resolve(Id.minecraft("deepslate_tile_wall"), vanilla));
        assertEquals(texture("oak_planks"), BlockTextures.resolve(Id.minecraft("oak_slab"), vanilla));
        assertEquals(texture("quartz_block_bottom"), BlockTextures.resolve(Id.minecraft("smooth_quartz_slab"), vanilla));
        assertEquals(texture("suspicious_sand_0"), BlockTextures.resolve(Id.minecraft("suspicious_sand"), vanilla));
        assertEquals(texture("copper_block"), BlockTextures.resolve(Id.minecraft("waxed_copper_block"), vanilla));
    }

    @Test
    void blockTextureFallsBackToStoneOnlyWhenNoTextureExists() {
        Predicate<Id> vanilla = only("stone");
        assertEquals(texture("stone"), BlockTextures.resolve(Id.minecraft("not_a_block"), vanilla));
        assertEquals(texture("stone"), BlockTextures.resolve(Id.parse("create:missing"), vanilla));
        assertEquals(texture("stone"), BlockTextures.resolve(null, vanilla));
    }

    @Test
    void chipsOutDrawsEachChipInTheBlocksTextureAndTheSpecTint() {
        Recorder sink = new Recorder();
        TradeArt.chipsOut(kit(sink, ORIGIN, 2), 0, ORIGIN, Vec3.UP, Id.minecraft("bricks"),
                TradeArt.Chips.thrown(5, 0.1D).tint(0xFFFFFF), 2, 12);
        assertEquals(5, sink.meshes.size());
        for (WorldMeshes.Mesh mesh : sink.meshes) {
            List<WorldMeshes.Batch> batches = drawn(mesh);
            assertEquals(1, batches.size());
            assertEquals(texture("bricks"), batches.getFirst().texture());
            for (int color : batches.getFirst().colors()) {
                assertEquals(0xFFFFFF, color & 0xFFFFFF);
            }
        }

        Recorder grey = new Recorder();
        TradeArt.chipsOut(kit(grey, ORIGIN, 2), 0, ORIGIN, Vec3.UP, Id.minecraft("bricks"), TradeArt.Chips.thrown(2, 0.1D), 2, 12);
        for (int color : drawn(grey.meshes.getFirst()).getFirst().colors()) {
            assertEquals(0xC8C8C8, color & 0xFFFFFF);
        }
    }

    @Test
    void thrownChipsFlyFreeUnderGravityAlongTheNormal() {
        TradeArt.Chips spec = TradeArt.Chips.thrown(6, 0.12D);
        Vec3 normal = new Vec3(1.0D, 0.0D, 0.0D);
        List<TradeArt.Chip> early = TradeArt.flight(spec, ORIGIN, normal, 1, 12);
        List<TradeArt.Chip> late = TradeArt.flight(spec, ORIGIN, normal, 9, 12);
        assertEquals(6, early.size());
        for (int index = 0; index < 6; index++) {
            assertTrue(late.get(index).at().x() > early.get(index).at().x());
            assertTrue(late.get(index).at().y() < early.get(index).at().y());
            double size = early.get(index).size();
            assertTrue(size >= 0.06D - EPSILON && size <= 0.11D + EPSILON);
        }
        for (TradeArt.Chip chip : TradeArt.flight(spec, ORIGIN, normal, 12, 12)) {
            assertEquals(0.0D, chip.size(), EPSILON);
        }
    }

    @Test
    void chipsAreSeededByTheirOriginNotTheCueAnchor() {
        TradeArt.Chips spec = TradeArt.Chips.thrown(4, 0.1D);
        Recorder first = new Recorder();
        Recorder moved = new Recorder();
        TradeArt.chipsOut(kit(first, ORIGIN, 3), 0, ORIGIN, Vec3.UP, Id.minecraft("stone"), spec, 3, 12);
        TradeArt.chipsOut(kit(moved, ORIGIN.add(3.0D, 1.0D, -2.0D), 3), 0, ORIGIN, Vec3.UP, Id.minecraft("stone"), spec, 3, 12);
        for (int index = 0; index < 4; index++) {
            assertEquals(points(first.meshes.get(index)), points(moved.meshes.get(index)));
        }
    }

    @Test
    void scatterSkidsAlongItsFloorAndNeverDropsBelowIt() {
        double floor = ORIGIN.y() - 0.05D;
        TradeArt.Chips spec = TradeArt.Chips.scatter(7, 0.09D, 0.1D, floor);
        for (int age = 0; age < 12; age++) {
            for (TradeArt.Chip chip : TradeArt.flight(spec, ORIGIN, null, age, 12)) {
                assertTrue(chip.at().y() >= floor - EPSILON);
            }
        }
        List<TradeArt.Chip> landed = TradeArt.flight(spec, ORIGIN, null, 8, 12);
        List<TradeArt.Chip> later = TradeArt.flight(spec, ORIGIN, null, 9, 12);
        for (int index = 0; index < 7; index++) {
            Vec3 a = landed.get(index).at();
            Vec3 b = later.get(index).at();
            assertEquals(floor, b.y(), EPSILON);
            assertTrue(Math.hypot(b.x() - ORIGIN.x(), b.z() - ORIGIN.z()) > Math.hypot(a.x() - ORIGIN.x(), a.z() - ORIGIN.z()));
        }
    }

    @Test
    void settleBouncesOnceThenRestsOnTheFloor() {
        double floor = ORIGIN.y() - 1.2D;
        TradeArt.Chips spec = TradeArt.Chips.settle(5, 0.1D, 0.12D, floor);
        int life = 30;
        boolean bounced = false;
        List<TradeArt.Chip> previous = TradeArt.flight(spec, ORIGIN, null, 0, life);
        boolean[] touched = new boolean[5];
        for (int age = 1; age < life - 4; age++) {
            List<TradeArt.Chip> now = TradeArt.flight(spec, ORIGIN, null, age, life);
            for (int index = 0; index < 5; index++) {
                double y = now.get(index).at().y();
                assertTrue(y >= floor - EPSILON);
                if (touched[index] && y > previous.get(index).at().y() + EPSILON) {
                    bounced = true;
                }
                if (Math.abs(previous.get(index).at().y() - floor) < EPSILON) {
                    touched[index] = true;
                }
            }
            previous = now;
        }
        assertTrue(bounced);
        List<TradeArt.Chip> rest = TradeArt.flight(spec, ORIGIN, null, life - 6, life);
        List<TradeArt.Chip> still = TradeArt.flight(spec, ORIGIN, null, life - 5, life);
        for (int index = 0; index < 5; index++) {
            assertEquals(floor, still.get(index).at().y(), EPSILON);
            assertEquals(rest.get(index).at(), still.get(index).at());
            assertEquals(rest.get(index).spin(), still.get(index).spin(), EPSILON);
        }
    }

    @Test
    void settleAlongADirectionStaysInItsSpread() {
        double floor = ORIGIN.y() - 1.0D;
        Vec3 along = new Vec3(0.0D, 0.0D, 1.0D);
        TradeArt.Chips spec = TradeArt.Chips.settle(8, 0.08D, 0.06D, floor);
        for (TradeArt.Chip chip : TradeArt.flight(spec, ORIGIN, along, 3, 8)) {
            Vec3 offset = chip.at().subtract(ORIGIN);
            assertTrue(offset.z() > 0.0D);
            assertTrue(Math.abs(offset.x()) <= offset.z() * Math.tan(Math.toRadians(40.0D)) + EPSILON);
        }
    }

    @Test
    void clodsRestRoundTheMouthOrFallBackIntoTheHole() {
        double mouth = ORIGIN.y();
        double hole = mouth - 3.0D;
        TradeArt.Chips spec = TradeArt.Chips.clods(6, 0.25D, 25.0D, 0.08D, 0.14D, mouth, hole);
        int life = 40;
        boolean fellIn = false;
        for (int age = 0; age < life; age++) {
            for (TradeArt.Chip chip : TradeArt.flight(spec, ORIGIN, Vec3.UP, age, life)) {
                Vec3 at = chip.at();
                boolean over = Math.abs(at.x() - ORIGIN.x()) <= 0.5D && Math.abs(at.z() - ORIGIN.z()) <= 0.5D;
                assertTrue(at.y() >= hole - EPSILON);
                if (!over) {
                    assertTrue(at.y() >= mouth - EPSILON);
                }
                if (at.y() < mouth - EPSILON) {
                    fellIn = true;
                }
            }
        }
        assertTrue(fellIn);
        for (TradeArt.Chip chip : TradeArt.flight(spec, ORIGIN, Vec3.UP, 2, life)) {
            assertTrue(chip.size() >= 0.08D - EPSILON && chip.size() <= 0.14D + EPSILON);
        }
    }

    @Test
    void floatingChipsRiseEveryTickAndNeverDropBelowTheOrigin() {
        TradeArt.Chips spec = TradeArt.Chips.floating(4, 0.06D, 0.03D, 0.02D);
        List<TradeArt.Chip> previous = TradeArt.flight(spec, ORIGIN, null, 0, 14);
        for (int age = 1; age < 14; age++) {
            List<TradeArt.Chip> now = TradeArt.flight(spec, ORIGIN, null, age, 14);
            for (int index = 0; index < 4; index++) {
                assertTrue(now.get(index).at().y() > previous.get(index).at().y());
                assertTrue(now.get(index).at().y() >= ORIGIN.y());
            }
            previous = now;
        }
        List<TradeArt.Chip> drift = TradeArt.flight(spec, ORIGIN, null, 30, 60);
        List<TradeArt.Chip> later = TradeArt.flight(spec, ORIGIN, null, 31, 60);
        for (int index = 0; index < 4; index++) {
            Vec3 a = drift.get(index).at();
            Vec3 b = later.get(index).at();
            assertTrue(Math.hypot(a.x() - ORIGIN.x(), a.z() - ORIGIN.z()) < 0.06D / (1.0D - 0.8D) * 1.2D + 0.03D);
            assertFalse(a.equals(b));
        }
        for (TradeArt.Chip chip : TradeArt.flight(spec, ORIGIN, null, 1, 14)) {
            assertTrue(chip.size() >= 0.08D - EPSILON && chip.size() <= 0.12D + EPSILON);
        }
    }

    @Test
    void fractureMeshKeepsItsOwnTurnOnTheFace() {
        Vec3 center = new Vec3(4.0D, 70.0D, -3.0D);
        Vec3 normal = new Vec3(0.0D, 0.0D, -1.0D);
        WorldMeshes.Mesh one = TradeArt.fractureMesh(center, normal, 0.22D, 1.3D, TradeArt.CRACK, 1.0D);
        WorldMeshes.Mesh two = TradeArt.fractureMesh(center, normal, 0.22D, 1.3D, TradeArt.CRACK, 1.0D);
        List<Vec3> points = points(one);
        assertFalse(points.isEmpty());
        assertEquals(points, points(two));
        for (Vec3 point : points) {
            Vec3 offset = point.subtract(center);
            assertEquals(0.03D, offset.dot(normal), 1.0E-4D);
            assertTrue(offset.length() <= 0.23D);
        }
        List<WorldMeshes.Batch> batches = drawn(one);
        assertEquals(TradeArt.FRACTURE, batches.getFirst().texture());
        float[] turned = batches.getFirst().vertices().clone();
        float[] straight = drawn(TradeArt.fractureMesh(center, normal, 0.22D, 0.0D, TradeArt.CRACK, 1.0D)).getFirst().vertices();
        boolean differs = false;
        for (int at = 0; at < turned.length; at++) {
            differs |= Math.abs(turned[at] - straight[at]) > 1.0E-4F;
        }
        assertTrue(differs);
    }

    @Test
    void strapOverloadStandsOnItsAxisInItsTextureAndTint() {
        Recorder sink = new Recorder();
        Vec3 center = new Vec3(0.0D, 65.0D, 0.0D);
        Vec3 heading = new Vec3(1.0D, 0.0D, 0.0D);
        Id iron = texture("iron_block");
        TradeArt.strap(kit(sink, center, 0), 0, center, heading, 0.5D, 1.0D, 0xC8CCD0, iron);
        assertEquals(1, sink.meshes.size());
        List<WorldMeshes.Batch> batches = drawn(sink.meshes.getFirst());
        assertEquals(iron, batches.getFirst().texture());
        for (int color : batches.getFirst().colors()) {
            assertEquals(0xC8CCD0, color & 0xFFFFFF);
        }
        for (Vec3 point : points(sink.meshes.getFirst())) {
            Vec3 offset = point.subtract(center);
            assertTrue(Math.abs(offset.x()) <= 0.125D + 1.0E-4D);
            assertEquals(0.5D, Math.hypot(offset.y(), offset.z()), 1.0E-3D);
        }
    }
}
