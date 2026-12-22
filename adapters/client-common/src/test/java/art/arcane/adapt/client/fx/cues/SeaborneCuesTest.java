package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeaborneCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private record Vertex(Vec3 at, int alpha, int rgb, Id texture) {
    }

    private static final class Recorder implements CueKit.Sink {
        private final List<Id> particles = new ArrayList<>();
        private final List<Vec3> particleAt = new ArrayList<>();
        private Vec3 motion = Vec3.ZERO;
        private final List<String> sounds = new ArrayList<>();
        private final Map<Object, WorldMeshes.Mesh> meshes = new HashMap<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private int groundCell = 63;
        private boolean firstPerson;
        private boolean self;
        private CueKit.Camera camera;
        private int lavaFrom = Integer.MAX_VALUE;
        private int lavaTo = Integer.MIN_VALUE;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec.type());
            particleAt.add(new Vec3(x, y, z));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound.toString());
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
            return motion;
        }

        @Override
        public Vec3 look(int entityId) {
            return new Vec3(0.0D, 0.0D, 1.0D);
        }

        @Override
        public Vec3 position(UUID entity) {
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return firstPerson;
        }

        @Override
        public boolean self(int entityId) {
            return self;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= groundCell ? 1.0D : Double.NaN;
        }

        @Override
        public CueKit.Fluid fluid(int x, int y, int z) {
            return y >= lavaFrom && y <= lavaTo ? new CueKit.Fluid(Id.minecraft("lava"), 1.0D) : null;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.put(key, mesh);
            WorldMeshes.show(key, mesh);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args, Consumer<Recorder> setup) {
        WorldMeshes.clear();
        Recorder recorder = new Recorder();
        setup.accept(recorder);
        cue.accept(new CueKit(recorder, age, lifetime, true, FEET, args, 7, Id.adapt("seaborne"), new Random(age)));
        return recorder;
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        return draw(cue, age, lifetime, args, (Recorder r) -> {
        });
    }

    private static CueKit kit(Recorder recorder, int age, int lifetime, FxArgs args) {
        return new CueKit(recorder, age, lifetime, true, FEET, args, 7, Id.adapt("seaborne"), new Random(age));
    }

    private static List<Vertex> frame() {
        List<Vertex> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0, index = 0; at < v.length; at += WorldMeshes.STRIDE, index++) {
                int argb = batch.colors()[index];
                points.add(new Vertex(new Vec3(v[at], v[at + 1], v[at + 2]), argb >>> 24, argb & 0xFFFFFF, batch.texture()));
            }
        }
        return points;
    }

    private static CueKit.Camera cameraAt(Vec3 at, boolean firstPerson) {
        return new CueKit.Camera(new UiCamera(at.x(), at.y(), at.z(), 0.0F, 0.0F, 70.0D), 1920, 1080, firstPerson);
    }

    @Test
    void brineFilmFlaresOnTheStruckSideAndFoamsAfterAFall() {
        FxArgs source = FxArgs.builder().entity("source", OTHER).build();
        Recorder struck = draw(SeaborneBodyCues::brineFilm, 0, 10, source, (Recorder r) -> r.positions.put(OTHER, FEET.add(3.0D, 0.0D, 0.0D)));
        assertFalse(struck.meshes.isEmpty());
        assertTrue(struck.sounds.contains("minecraft:entity.generic.splash"));
        double side = frame().stream().mapToDouble((Vertex v) -> v.at().x()).average().orElse(0.0D);
        assertTrue(side > FEET.x(), "the patch sits on the side the blow came from");

        assertFalse(draw(SeaborneBodyCues::brineFilm, 2, 10, FxArgs.builder().vector("from", FEET.add(0, 0, -2)).build()).meshes.isEmpty());
        assertFalse(draw(SeaborneBodyCues::brineFilm, 2, 10, FxArgs.builder().flag("fall", true).build()).meshes.isEmpty());
        assertTrue(draw(SeaborneBodyCues::brineFilm, 2, 10, FxArgs.EMPTY).meshes.isEmpty());
    }

    @Test
    void brineFilmStaysBelowWaistHeightInFirstPerson() {
        FxArgs source = FxArgs.builder().entity("source", OTHER).build();
        for (int age = 0; age < 10; age++) {
            draw(SeaborneBodyCues::brineFilm, age, 10, source, (Recorder r) -> {
                r.positions.put(OTHER, FEET.add(3.0D, 0.0D, 0.0D));
                r.firstPerson = true;
            });
            for (Vertex vertex : frame()) {
                assertTrue(vertex.at().y() <= FEET.y() + 0.8D, "age " + age + " drew at " + vertex.at());
            }
        }
    }

    @Test
    void inkCloudSwellsBillowsInsideAVeilShell() {
        FxArgs field = FxArgs.builder().number("radius", 4.0D).integer("ticks", 60).build();
        for (int age = 0; age <= 4; age++) {
            Recorder recorder = draw(SeaborneBodyCues::inkCloud, age, 1, field);
            assertTrue(recorder.meshes.size() >= 7, "shell, floor and billows at age " + age);
        }
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.texture().equals(Shells.texture("veil"))));
        assertTrue(draw(SeaborneBodyCues::inkCloud, 0, 1, field).sounds.contains("minecraft:entity.squid.squirt"));
    }

    @Test
    void inkCloudClearsEveryBillowNearTheCamera() {
        double radius = 4.0D;
        SeaborneBodyCues.Billow inside = SeaborneBodyCues.billow(FEET, radius, 2, 20, 60);
        List<Vec3> cameras = List.of(inside.center(), FEET.add(0.2D, 0.0D, 0.1D),
                inside.center().add(inside.radius(), 0.0D, 0.0D));
        for (Vec3 camera : cameras) {
            for (boolean owner : new boolean[] {true, false}) {
                FxArgs field = FxArgs.builder().number("radius", radius).integer("ticks", 60).build();
                Recorder recorder = draw(SeaborneBodyCues::inkCloud, 20, 1, field, (Recorder r) -> {
                    r.camera = cameraAt(camera, true);
                    r.firstPerson = owner;
                });
                int expected = 0;
                for (int index = 0; index < 6; index++) {
                    SeaborneBodyCues.Billow billow = SeaborneBodyCues.billow(FEET, radius, index, 20, 60);
                    if (SeaborneBodyCues.billowClear(camera, billow)) {
                        expected++;
                    } else {
                        assertTrue(camera.distance(billow.center()) < billow.radius() + 1.5D);
                    }
                }
                assertEquals(expected + 2, recorder.meshes.size(), "only billows clear of the camera are drawn");
            }
        }
        assertFalse(SeaborneBodyCues.billowClear(inside.center(), inside));
    }

    @Test
    void stormlordSoakSplashesOnceAndDripsUntilTheEnd() {
        FxArgs first = FxArgs.builder().integer("ticks", 100).flag("first", true).number("width", 0.6D).number("height", 1.9D).build();
        Recorder start = draw(SeaborneBodyCues::stormlordSoak, 0, 100, first);
        assertFalse(start.meshes.isEmpty());
        assertTrue(start.sounds.contains("minecraft:entity.player.splash"));
        assertTrue(draw(SeaborneBodyCues::stormlordSoak, 0, 100, FxArgs.builder().integer("ticks", 100).build()).sounds.isEmpty());
        assertTrue(draw(SeaborneBodyCues::stormlordSoak, 16, 100, first).particles.contains(Id.minecraft("dripping_water")));
        assertTrue(draw(SeaborneBodyCues::stormlordSoak, 88, 100, first).particles.isEmpty());
        assertTrue(draw(SeaborneBodyCues::stormlordSoak, 96, 100, first).particles.contains(Id.minecraft("dripping_water")));
    }

    @Test
    void floodgateSheetSinksOnADrainAndRisesOnAFlood() {
        Vec3 min = FEET.add(-2.0D, 0.0D, -2.0D);
        Vec3 max = FEET.add(3.0D, 0.0D, 3.0D);
        FxArgs drain = FxArgs.builder().vector("min", min).vector("max", max).number("drop", 4.0D).integer("walls", 6).build();
        Recorder start = draw(SeaborneArchitectCues::floodgate, 0, 40, drain);
        assertTrue(start.sounds.contains("minecraft:item.bucket.fill"));
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.rgb() == SkillMaterial.ARCHITECT_CHALK.packed()));
        assertTrue(draw(SeaborneArchitectCues::floodgate, 3, 40, drain).sounds.contains("minecraft:block.stone.place"));
        double early = sheetY(drain, 2);
        double late = sheetY(drain, 38);
        assertTrue(late < early - 3.0D, "the sheet sinks through the drained depth");

        FxArgs flood = FxArgs.builder().vector("min", min).vector("max", max).number("drop", 4.0D).flag("flood", true).build();
        assertTrue(draw(SeaborneArchitectCues::floodgate, 0, 40, flood).sounds.contains("minecraft:item.bucket.empty"));
        assertTrue(sheetY(flood, 38) > sheetY(flood, 2) + 3.0D, "the sheet rises on a flood");
        assertFalse(draw(SeaborneArchitectCues::floodgate, 3, 40, flood).sounds.contains("minecraft:block.stone.place"));
    }

    private static double sheetY(FxArgs args, int age) {
        draw(SeaborneArchitectCues::floodgate, age, 40, args);
        return frame().stream().filter((Vertex v) -> v.rgb() == SkillMaterial.SEABORNE_WATER.packed())
                .mapToDouble((Vertex v) -> v.at().y()).average().orElse(Double.NaN);
    }

    @Test
    void masonsTridentSplashesThenSetsTheSquare() {
        FxArgs args = FxArgs.builder().vector("normal", new Vec3(-1.0D, 0.0D, 0.0D)).integer("side", 3).integer("laid", 9)
                .id("block", Id.minecraft("stone_bricks")).build();
        Recorder strike = draw(SeaborneArchitectCues::masonsTrident, 0, 12, args);
        assertTrue(strike.sounds.contains("minecraft:entity.player.splash"));
        assertFalse(strike.meshes.isEmpty());
        assertTrue(draw(SeaborneArchitectCues::masonsTrident, 3, 12, args).sounds.contains("minecraft:block.stone.place"));
        draw(SeaborneArchitectCues::masonsTrident, 6, 12, args);
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.rgb() == SkillMaterial.ARCHITECT_MORTAR.packed()));
        FxArgs none = FxArgs.builder().vector("normal", new Vec3(-1.0D, 0.0D, 0.0D)).integer("side", 3).integer("laid", 0).build();
        assertFalse(draw(SeaborneArchitectCues::masonsTrident, 3, 12, none).sounds.contains("minecraft:block.stone.place"));
    }

    @Test
    void pierDriverClimbsFromTheSeabedAndOnlyTheLeadPileSounds() {
        FxArgs lead = FxArgs.builder().integer("height", 7).id("block", Id.minecraft("stone")).flag("lead", true).build();
        Recorder landing = draw(SeaborneArchitectCues::pierDriver, 0, 14, lead);
        assertTrue(landing.sounds.contains("minecraft:block.stone.place"));
        assertTrue(landing.particles.contains(Id.minecraft("bubble")));
        draw(SeaborneArchitectCues::pierDriver, 10, 14, lead);
        double top = frame().stream().filter((Vertex v) -> v.rgb() == SkillMaterial.ARCHITECT_MORTAR.packed())
                .mapToDouble((Vertex v) -> v.at().y()).max().orElse(Double.NaN);
        assertTrue(top > FEET.y() + 6.0D, "the shell reaches the surface");
        FxArgs follower = FxArgs.builder().integer("height", 7).build();
        assertTrue(draw(SeaborneArchitectCues::pierDriver, 0, 14, follower).sounds.isEmpty());
    }

    @Test
    void breachBurstFlingsIronShardsAndLandsAnAnvil() {
        FxArgs args = FxArgs.builder().integer("stacks", 3).build();
        Recorder start = draw(SeaborneAxesCues::breachBurst, 0, 10, args);
        assertTrue(start.sounds.contains("minecraft:block.anvil.land"));
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(Id.minecraft("iron_block")))));
        assertTrue(draw(SeaborneAxesCues::breachBurst, 4, 10, args).sounds.isEmpty());
    }

    @Test
    void timberTideChipsReadTheLogAndOneCrackSounds() {
        FxArgs args = FxArgs.builder().id("block", Id.minecraft("birch_log")).number("height", 6.0D).build();
        Recorder start = draw(SeaborneAxesCues::timberTide, 0, 20, args);
        assertTrue(start.sounds.contains("minecraft:block.wood.break"));
        assertEquals(1, start.sounds.size());
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(Id.minecraft("birch_log")))));
        assertTrue(draw(SeaborneAxesCues::timberTide, 8, 20, args).sounds.isEmpty());
    }

    @Test
    void stormHatchetForksABoltToEachArcTargetAndShardsOnSpentStacks() {
        FxArgs plain = FxArgs.builder().integer("stacks", 0).build();
        draw(SeaborneAxesCues::stormHatchet, 1, 12, plain);
        int bare = frame().size();
        FxArgs forked = FxArgs.builder().integer("stacks", 3).vector("arc0", FEET.add(3.0D, 1.0D, 0.0D))
                .vector("arc1", FEET.add(-3.0D, 1.0D, 0.0D)).build();
        Recorder start = draw(SeaborneAxesCues::stormHatchet, 1, 12, forked);
        assertTrue(frame().size() > bare);
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.texture().equals(TradeArt.blockTexture(Id.minecraft("iron_block")))));
        assertTrue(draw(SeaborneAxesCues::stormHatchet, 0, 12, plain).sounds.contains("minecraft:entity.lightning_bolt.impact"));
        assertTrue(start.sounds.isEmpty());
    }

    @Test
    void echoTridentFliesInAlongTheThrowAndStrikeSplashes() {
        Vec3 dir = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 centre = FEET.add(0.0D, 0.9D, 0.0D);
        assertEquals(2.5D, SeaborneWorldCues.echoPosition(centre, dir, 5, 0).distance(centre), 1.0E-9D);
        assertEquals(0.0D, SeaborneWorldCues.echoPosition(centre, dir, 5, 5).distance(centre), 1.0E-9D);
        FxArgs args = FxArgs.builder().vector("dir", dir).integer("pre", 3).build();
        assertEquals(5, draw(SeaborneWorldCues::echoTrident, 1, 11, args).meshes.size());
        assertTrue(draw(SeaborneWorldCues::echoTrident, 10, 11, args).meshes.isEmpty());
        assertTrue(draw(SeaborneWorldCues::echoTrident, 0, 11, args).sounds.isEmpty());
        Recorder strike = draw(SeaborneWorldCues::echoStrike, 0, 8, FxArgs.EMPTY);
        assertTrue(strike.sounds.contains("minecraft:item.trident.hit"));
        assertTrue(draw(SeaborneWorldCues::echoStrike, 2, 8, FxArgs.EMPTY).sounds.contains("minecraft:block.sand.fall"));
    }

    @Test
    void frozenBoltLocksHoldsAndReleasesTwelveTicksBeforeTheEnd() {
        assertEquals(28, SeaborneWorldCues.releaseAt(40));
        assertEquals(12, SeaborneWorldCues.releaseAt(16));
        FxArgs args = FxArgs.builder().integer("ticks", 40).number("radius", 0.9D).build();
        assertFalse(draw(SeaborneWorldCues::frozenBolt, 5, 40, args).meshes.isEmpty());
        assertTrue(draw(SeaborneWorldCues::frozenBolt, 28, 40, args).sounds.contains("minecraft:block.sand.fall"));
        assertTrue(draw(SeaborneWorldCues::frozenBolt, 0, 40, args).sounds.contains("minecraft:block.bell.resonate"));
    }

    @Test
    void guttingSalvageAndSiphonDrawGeometry() {
        Recorder cut = draw(SeaborneWorldCues::guttingCut, 0, 8, FxArgs.EMPTY);
        assertFalse(cut.meshes.isEmpty());
        assertTrue(cut.sounds.contains("minecraft:ui.stonecutter.take_result"));
        assertFalse(draw(SeaborneWorldCues::salvageMend, 2, 10, FxArgs.builder().number("yaw", 90.0D).build()).meshes.isEmpty());
        assertEquals(-1.0D, SeaborneWorldCues.faceNormal(90.0D).x(), 1.0E-9D);

        FxArgs water = FxArgs.builder().vector("from", FEET.add(5.0D, 1.2D, 0.0D)).flag("water", true).build();
        for (int age = 0; age < 12; age++) {
            draw(SeaborneWorldCues::drownedSiphon, age, 12, water);
            for (Vertex vertex : frame()) {
                assertTrue(vertex.at().distance(FEET) <= 2.0D, "age " + age + " drew at " + vertex.at());
                assertFalse(vertex.texture().equals(SeaborneBodyCues.FOAM_TEXTURE));
            }
        }
        assertTrue(draw(SeaborneWorldCues::drownedSiphon, 8, 12, water).sounds.contains("minecraft:block.enchantment_table.use"));
        assertFalse(draw(SeaborneWorldCues::drownedSiphon, 4, 12, FxArgs.builder().vector("from", FEET.add(1, 1, 0)).build()).meshes.isEmpty());
    }

    @Test
    void brineDropsGlintAtTheMendedSlotAndSkipTheHeadInFirstPerson() {
        Recorder recorder = new Recorder();
        CueKit k = kit(recorder, 0, 10, FxArgs.EMPTY);
        assertEquals(FEET.y() + 1.75D, SeaborneBodyCues.slotPoint(k, "HEAD").y(), 1.0E-9D);
        assertEquals(FEET.y() + 0.15D, SeaborneBodyCues.slotPoint(k, "FEET").y(), 1.0E-9D);
        draw(SeaborneBodyCues::brineDrops, 7, 10, FxArgs.builder().text("slot", "LEGS").build());
        List<Vertex> glint = frame();
        assertFalse(glint.isEmpty());
        double y = glint.stream().mapToDouble((Vertex v) -> v.at().y()).average().orElse(0.0D);
        assertEquals(FEET.y() + 0.8D, y, 0.1D);
        assertTrue(draw(SeaborneBodyCues::brineDrops, 7, 10, FxArgs.builder().text("slot", "HEAD").build(),
                (Recorder r) -> r.firstPerson = true).meshes.isEmpty());
    }

    @Test
    void spadeClodsRestRoundTheMouthOrFallBackIn() {
        for (int depth = 1; depth <= 3; depth++) {
            TradeArt.Chips spec = SeaborneWorldCues.spadeClods(FEET.y(), depth);
            for (int age = 0; age < 12; age++) {
                for (TradeArt.Chip chip : TradeArt.flight(spec, FEET, Vec3.UP, age, 12)) {
                    boolean overHole = Math.abs(chip.at().x() - FEET.x()) <= 0.5D && Math.abs(chip.at().z() - FEET.z()) <= 0.5D;
                    assertTrue(chip.at().y() >= FEET.y() - depth - 1.0E-6D);
                    assertTrue(overHole || chip.at().y() >= FEET.y() - 1.0E-6D);
                }
            }
        }
        assertFalse(draw(SeaborneWorldCues::spadeSpray, 3, 12, FxArgs.builder().id("block", Id.minecraft("sand")).integer("depth", 2).build())
                .meshes.isEmpty());
    }

    @Test
    void chumReadsBaitAndBonus() {
        assertEquals(0xE07A2A, SeaborneWorldCues.baitTint(Id.minecraft("carrot")));
        assertEquals(0xC8B070, SeaborneWorldCues.baitTint(Id.minecraft("wheat_seeds")));
        FxArgs bait = FxArgs.builder().id("bait", Id.minecraft("carrot")).build();
        draw(SeaborneWorldCues::chumSink, 3, 16, bait);
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.rgb() == 0xE07A2A));
        int plain = draw(SeaborneWorldCues::chumSink, 5, 16, bait).meshes.size();
        int bonus = draw(SeaborneWorldCues::chumSink, 5, 16, FxArgs.builder(bait).flag("bonus", true).build()).meshes.size();
        assertEquals(plain + 1, bonus);
    }

    @Test
    void airRiseLeansNoMoreThanAFewInchesAndFadesNearTheCamera() {
        Vec3 base = FEET.add(0.0D, -0.4D, 0.0D);
        for (int index = 0; index < 6; index++) {
            for (int age = 0; age < 10; age++) {
                Vec3 at = SeaborneWorldCues.airBubble(base, FEET.add(6.0D, 0.0D, 0.0D), index, age);
                assertTrue(CueKit.flat(at.subtract(base)).length() <= 0.15D + 1.0E-9D);
            }
        }
        Vec3 camera = FEET.add(0.0D, 0.6D, 0.0D);
        for (boolean target : new boolean[] {true, false}) {
            FxArgs args = target ? FxArgs.builder().entity("target", OTHER).integer("count", 4).build() : FxArgs.builder().integer("count", 4).build();
            draw(SeaborneWorldCues::airRise, 3, 12, args, (Recorder r) -> {
                r.camera = cameraAt(camera, true);
                r.positions.put(OTHER, camera.add(0.0D, -1.6D, 0.0D));
            });
            for (Vertex vertex : frame()) {
                if (vertex.at().distance(camera) < 1.5D) {
                    assertTrue(vertex.alpha() < 127, "a bubble near the camera is faded");
                }
            }
        }
    }

    @Test
    void harpoonRopeHoldsForTicksAndTheTrailFollowsOnlyASeenTarget() {
        FxArgs rope = FxArgs.builder().entity("from", OTHER).entity("to", SECOND).integer("ticks", 30).build();
        Consumer<Recorder> placed = (Recorder r) -> {
            r.positions.put(OTHER, FEET);
            r.positions.put(SECOND, FEET.add(6.0D, 0.0D, 0.0D));
        };
        for (int age = 0; age < 30; age += 7) {
            assertEquals(4, draw(SeaborneBodyCues::harpoon, age, 30, rope, placed).meshes.size());
        }
        assertTrue(draw(SeaborneBodyCues::harpoon, 0, 30, rope, placed).sounds.contains("minecraft:entity.fishing_bobber.retrieve"));
        FxArgs trail = FxArgs.builder().entity("target", SECOND).integer("ticks", 40).build();
        assertTrue(draw(SeaborneBodyCues::harpoonTrail, 3, 40, trail).meshes.isEmpty());
        draw(SeaborneBodyCues::harpoonTrail, 3, 40, trail, placed);
        draw(SeaborneBodyCues::harpoonTrail, 4, 40, trail, (Recorder r) -> r.positions.put(SECOND, FEET.add(6.5D, 0.0D, 0.0D)));
        assertTrue(SeaborneBodyCues.trails() > 0);
        draw(SeaborneBodyCues::harpoonTrail, 39, 40, trail, placed);
        assertEquals(0, SeaborneBodyCues.trails());
    }

    @Test
    void ropeDefaultIsWhite() {
        draw((CueKit k) -> GearMeshes.rope(k, 0, FEET, FEET.add(3.0D, 0.0D, 0.0D), 0.2D, 0.05D, 1.0D), 0, 1, FxArgs.EMPTY);
        assertTrue(frame().stream().allMatch((Vertex v) -> v.rgb() == 0xFFFFFF));
    }

    @Test
    void gustRingLiesOnTheGroundOrAtTheSwimmersHeight() {
        Recorder recorder = new Recorder();
        Vec3 grounded = SeaborneWorldCues.gustCentre(kit(recorder, 0, 10, FxArgs.builder().flag("grounded", true).build()));
        assertEquals(64.02D, grounded.y(), 1.0E-6D);
        Vec3 swimming = SeaborneWorldCues.gustCentre(kit(recorder, 0, 10, FxArgs.builder().number("plane", 68.9D).build()));
        assertEquals(68.9D, swimming.y(), 1.0E-9D);
        assertTrue(draw(SeaborneWorldCues::gustTrident, 0, 10, FxArgs.builder().number("radius", 3.0D).flag("grounded", true).build())
                .sounds.contains("minecraft:entity.phantom.flap"));
    }

    @Test
    void hydroJetLaysItsWakeBehindTheFeetAlongTheTravelAndNothingInFrontOfTheCamera() {
        Vec3 eye = FEET.add(0.0D, 0.4D, 0.0D);
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).build();
        Recorder recorder = draw(SeaborneCues::jet, 0, 10, args, (Recorder r) -> {
            r.motion = new Vec3(0.0D, 0.0D, 1.5D);
            r.camera = cameraAt(eye, true);
        });
        assertEquals(2, recorder.meshes.size());
        assertTrue(recorder.sounds.contains("minecraft:entity.player.splash"));
        assertTrue(recorder.particles.contains(Id.adapt("bubble_stream")));
        List<Vertex> wake = frame();
        assertFalse(wake.isEmpty());
        double far = FEET.z();
        for (Vertex v : wake) {
            assertTrue(v.at().z() < FEET.z() - 0.5D, "wake vertex behind the swimmer: " + v.at());
            far = Math.min(far, v.at().z());
        }
        assertTrue(far < FEET.z() - 3.0D, "a fast jet leaves a wake over two blocks long");
        for (Vec3 at : recorder.particleAt) {
            assertTrue(at.z() < eye.z() - 0.4D, "bubble behind the camera: " + at);
        }
        assertTrue(wake.stream().allMatch((Vertex v) -> v.rgb() == SkillMaterial.SEABORNE_WATER.packed()
                || v.rgb() == SkillMaterial.SEABORNE_FOAM.packed()));
    }

    @Test
    void hydroJetWakeTurnsWithTheRealTravelNotTheLaunchLook() {
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).build();
        draw(SeaborneCues::jet, 3, 10, args, (Recorder r) -> r.motion = new Vec3(1.2D, -0.4D, 0.0D));
        List<Vertex> wake = frame();
        assertFalse(wake.isEmpty());
        assertTrue(wake.stream().allMatch((Vertex v) -> v.at().x() < FEET.x() - 0.5D), "wake trails the real travel");
        assertTrue(wake.stream().mapToDouble((Vertex v) -> v.at().y()).average().orElse(0.0D) > FEET.y() + 0.3D,
                "a diving swimmer's wake rises behind them");
    }

    @Test
    void hydroJetWakeShrinksAsTheJetRunsOut() {
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).build();
        draw(SeaborneCues::jet, 2, 10, args, (Recorder r) -> r.motion = new Vec3(0.0D, 0.0D, 1.5D));
        double fast = frame().stream().mapToDouble((Vertex v) -> FEET.z() - v.at().z()).max().orElse(0.0D);
        draw(SeaborneCues::jet, 9, 10, args, (Recorder r) -> r.motion = new Vec3(0.0D, 0.0D, 0.1D));
        double slow = frame().stream().mapToDouble((Vertex v) -> FEET.z() - v.at().z()).max().orElse(0.0D);
        assertTrue(slow < fast - 1.5D, "slow " + slow + " fast " + fast);
    }

    @Test
    void lavaJetCrustsOnlyNearTheSurfaceAndNeverBubbles() {
        FxArgs args = FxArgs.EMPTY;
        Recorder near = draw(SeaborneBodyCues::lavaJet, 0, 14, args, (Recorder r) -> {
            r.groundCell = 50;
            r.lavaFrom = 60;
            r.lavaTo = 64;
        });
        assertFalse(near.particles.contains(Id.minecraft("bubble")));
        Vec3 crust = SeaborneBodyCues.crust(7);
        assertNotNull(crust);
        assertEquals(65.02D, crust.y(), 1.0E-6D);
        Recorder deep = draw(SeaborneBodyCues::lavaJet, 0, 14, args, (Recorder r) -> {
            r.groundCell = 50;
            r.lavaFrom = 60;
            r.lavaTo = 68;
        });
        assertNull(SeaborneBodyCues.crust(7));
    }

    @Test
    void cursedInkRingsAndOneSculkSound() {
        FxArgs first = FxArgs.builder().integer("ticks", 80).flag("first", true).build();
        Recorder recorder = draw(SeaborneBodyCues::cursedInk, 0, 80, first);
        assertEquals(3, recorder.meshes.size());
        assertTrue(recorder.sounds.contains("minecraft:block.sculk.spread"));
        assertTrue(draw(SeaborneBodyCues::cursedInk, 0, 80, FxArgs.builder().integer("ticks", 80).build()).sounds.isEmpty());
        assertTrue(draw(SeaborneBodyCues::cursedInk, 14, 80, first).meshes.size() > 3);
    }

    @Test
    void thunderPyreSplatsLieOnTheGround() {
        draw(SeaborneWorldCues::thunderPyre, 2, 14, FxArgs.builder().number("radius", 3.0D).build());
        List<Vertex> splats = frame().stream().filter((Vertex v) -> v.texture().equals(Shells.texture("gear_splat"))).toList();
        assertFalse(splats.isEmpty());
        for (Vertex vertex : splats) {
            assertEquals(64.0D, vertex.at().y(), 0.1D);
        }
    }

    @Test
    void airDomeFromInsideDrawsNoSkinAcrossTheView() {
        FxArgs field = FxArgs.builder().number("radius", 1.5D).text("shape", "SPHERE").build();
        Vec3 eye = FEET.add(0.0D, 0.5D, 0.0D);
        Recorder recorder = draw(FieldLookCues::airDome, 3, 1, field, (Recorder r) -> r.camera = cameraAt(eye, true));
        CueKit k = kit(recorder, 3, 1, field);
        List<Vertex> drawn = frame();
        assertFalse(drawn.isEmpty());
        for (Vertex vertex : drawn) {
            assertFalse(k.inCentreThird(vertex.at()), "inside view drew at " + vertex.at());
        }
        assertEquals(2, recorder.meshes.size());
        Recorder outside = draw(FieldLookCues::airDome, 3, 1, field, (Recorder r) -> r.camera = cameraAt(FEET.add(6.0D, 0.0D, 0.0D), false));
        assertEquals(1, outside.meshes.size());
    }
}
