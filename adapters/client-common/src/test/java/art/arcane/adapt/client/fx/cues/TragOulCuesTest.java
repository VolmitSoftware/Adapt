package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TragOulCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final Pattern SLOT = Pattern.compile("slot=(-?\\d+)");

    private static final class Recorder implements CueKit.Sink {
        private final Map<Integer, WorldMeshes.Mesh> meshes = new LinkedHashMap<>();
        private final List<WorldMeshes.Mesh> played = new ArrayList<>();
        private final List<Id> heard = new ArrayList<>();
        private final Map<UUID, Vec3> positions = new HashMap<>();
        private final List<UUID> selves = new ArrayList<>();
        private CueKit.Camera camera;
        private Vec3 motion = Vec3.ZERO;
        private boolean floor = true;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            heard.add(sound);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            Matcher slot = SLOT.matcher(String.valueOf(key));
            meshes.put(slot.find() ? Integer.parseInt(slot.group(1)) : Integer.MIN_VALUE, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.Mesh first = frames.apply(0);
            if (first != null) {
                played.add(first);
            }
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
            return NORTH;
        }

        @Override
        public Vec3 position(UUID entity) {
            return positions.get(entity);
        }

        @Override
        public boolean firstPersonActor(int entityId, Vec3 anchor) {
            return camera != null && camera.firstPerson();
        }

        @Override
        public boolean self(UUID entity) {
            return selves.contains(entity);
        }

        @Override
        public CueKit.Camera camera() {
            return camera;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return floor && y == 63 ? 64.0D : Double.NaN;
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static Recorder run(Consumer<CueKit> cue, int age, int lifetime, FxArgs args, Consumer<Recorder> setup) {
        Recorder recorder = new Recorder();
        setup.accept(recorder);
        cue.accept(new CueKit(recorder, age, lifetime, true, ANCHOR, args, 7, Id.adapt("tragoul"), new Random(age)));
        return recorder;
    }

    private static Recorder run(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        return run(cue, age, lifetime, args, (Recorder r) -> {
        });
    }

    private static boolean drawsAMesh(Consumer<CueKit> cue, int lifetime, FxArgs args) {
        for (int age = 0; age < lifetime; age++) {
            Recorder recorder = run(cue, age, lifetime, args);
            if (!recorder.meshes.isEmpty() || !recorder.played.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static List<Id> heardOver(Consumer<CueKit> cue, int lifetime, FxArgs args) {
        List<Id> heard = new ArrayList<>();
        for (int age = 0; age < lifetime; age++) {
            heard.addAll(run(cue, age, lifetime, args).heard);
        }
        return heard;
    }

    /** Whether the mesh puts any vertex on screen once drawn. */
    private static boolean visible(WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        boolean seen = !WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F).isEmpty();
        WorldMeshes.clear();
        return seen;
    }

    private static FxArgs attackerArgs() {
        return FxArgs.builder().number("dx", 0.0D).number("dy", 1.0D).number("dz", -2.0D).number("h", 1.8D).build();
    }

    @Test
    void everyTragoulRowCueDrawsGeometry() {
        assertTrue(drawsAMesh(TragOulRowCues::thorns, 8, attackerArgs()));
        assertTrue(drawsAMesh(TragOulRowCues::stoneThorns, 9, attackerArgs()));
        assertTrue(drawsAMesh(TragOulRowCues::marrowCrack, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::nova, 14, FxArgs.builder().number("radius", 4.0D).build()));
        assertTrue(drawsAMesh(TragOulRowCues::novaHit, 8, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::novaPlagueJump, 16,
                FxArgs.builder().integer("count", 1).vector("h0", ANCHOR.add(3.0D, 1.0D, 0.0D)).build()));
        assertTrue(drawsAMesh(TragOulRowCues::lanceBody, 1, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::lanceLaunch, 7, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::lanceHit, 7, FxArgs.builder().flag("fist", true).build()));
        assertTrue(drawsAMesh(TragOulRowCues::fistLance, 1, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulPairCuesA::runThemDry, 10, FxArgs.builder().integer("hit", 1).number("dx", 1.0D).build()));
        assertTrue(drawsAMesh(TragOulPairCuesA::runThemDry, 10, FxArgs.builder().integer("yaw", 90).build()));
        assertTrue(drawsAMesh(TragOulPairCuesA::boneRebuke, 10, FxArgs.builder().integer("phase", 0).number("dx", 3.0D).build()));
        assertTrue(drawsAMesh(TragOulPairCuesA::boneRebuke, 10, FxArgs.builder().integer("phase", 1).build()));
        assertTrue(drawsAMesh(TragOulPairCuesA::ossuaryWall, 16, FxArgs.builder().integer("width", 7).integer("height", 3).build()));
        assertTrue(drawsAMesh(TragOulPairCuesA::bloodMasonry, 16, FxArgs.builder().integer("sizeX", 5).integer("sizeZ", 4).integer("rows", 4).build()));
        assertTrue(drawsAMesh(TragOulPairCuesA::sentinelPost, 40, FxArgs.builder().number("radius", 0.7D).build()));
        assertTrue(drawsAMesh(TragOulRowCues::bloodTrail, 40, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::trailStep, 20, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::bleedDrips, 22, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulBloodGuardCues::charnelWall, 14, FxArgs.builder().integer("width", 5).integer("height", 3).number("fx", 0.0D).number("fz", 1.0D).build()));
        assertTrue(drawsAMesh(TragOulBloodGuardCues::charnelWall, 14, FxArgs.builder(attackerArgs()).integer("phase", 1).number("px", 2.0D).number("pz", 1.0D).build()));
        assertTrue(drawsAMesh(TragOulBloodGuardCues::boneRiposte, 12, FxArgs.builder().integer("phase", 0).build()));
        assertTrue(drawsAMesh(TragOulBloodGuardCues::boneRiposte, 12, FxArgs.builder(attackerArgs()).integer("phase", 1).build()));
        assertTrue(drawsAMesh(TragOulRowCues::curseGlyphs, 12, FxArgs.builder().integer("curses", 2).build()));
        assertTrue(drawsAMesh(TragOulRowCues::soulSoil, 10, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::fishScales, 12, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::darkSlash, 7, FxArgs.EMPTY));
        assertTrue(drawsAMesh(TragOulRowCues::siphonLink, 10, attackerArgs()));
        assertTrue(drawsAMesh(TragOulRowCues::petLink, 10, attackerArgs()));
    }

    @Test
    void thornTipsStopShortOfTheAttackerAndShrinkWhenFar() {
        Vec3 chest = new Vec3(0.0D, 65.0D, 0.0D);
        Vec3 body = new Vec3(0.0D, 65.0D, 2.0D);
        Vec3[] tips = TragOulArt.thornTips(chest, body);
        assertEquals(3, tips.length);
        assertTrue(tips[1].subtract(body).length() < 0.3D, "the middle tip ends about 0.2 short of the body");
        assertTrue(tips[0].x() * tips[2].x() < 0.0D, "the outer tips fan to either side");
        Vec3 far = new Vec3(0.0D, 65.0D, 6.0D);
        Vec3 root = TragOulArt.thornRoot(chest, far);
        for (Vec3 tip : TragOulArt.thornTips(chest, far)) {
            assertEquals(TragOulArt.THORN_FAR, tip.subtract(root).withY(0.0D).length(), 0.1D);
        }
    }

    @Test
    void thornConesHoldUntilTickSixAndOnlyVanillaSoundsPlay() {
        for (int age = 0; age <= 6; age++) {
            Recorder recorder = run(TragOulRowCues::thorns, age, 8, attackerArgs());
            assertTrue(recorder.meshes.containsKey(0) && recorder.meshes.containsKey(1) && recorder.meshes.containsKey(2), "tick " + age);
        }
        Recorder gone = run(TragOulRowCues::thorns, 7, 8, attackerArgs());
        assertFalse(gone.meshes.containsKey(0) || gone.meshes.containsKey(1) || gone.meshes.containsKey(2));
        for (Id sound : heardOver(TragOulRowCues::thorns, 8, attackerArgs())) {
            assertEquals("minecraft", sound.namespace());
        }
        for (Id sound : heardOver(TragOulRowCues::stoneThorns, 9, attackerArgs())) {
            assertEquals("minecraft", sound.namespace());
        }
    }

    @Test
    void thornsSeenByTheDefenderInFirstPersonStartAwayFromTheCamera() {
        UUID defender = UUID.randomUUID();
        FxArgs args = FxArgs.builder(attackerArgs()).entity("defender", defender).build();
        Vec3 chest = ANCHOR.add(0.0D, 1.0D, -2.0D);
        Recorder near = run(TragOulRowCues::thorns, 3, 8, args, (Recorder r) -> {
            r.selves.add(defender);
            r.camera = new CueKit.Camera(new UiCamera(chest.x(), chest.y(), chest.z(), 0.0F, 0.0F, 70.0D), 800, 600, true);
        });
        assertTrue(near.meshes.containsKey(1), "the thorn still shows where it meets the attacker");
    }

    @Test
    void novaPatchesReachTheRealRadius() {
        for (double radius : new double[]{3.0D, 6.5D, 16.0D}) {
            Vec3[] patches = TragOulRowCues.novaPatches(ANCHOR, radius);
            double reach = 0.0D;
            for (int i = 0; i < patches.length; i++) {
                reach = Math.max(reach, patches[i].subtract(ANCHOR).length() + TragOulRowCues.patchRadius(i, radius));
            }
            assertTrue(reach >= 0.8D * radius && reach <= 1.05D * radius, "radius " + radius + " reached " + reach);
        }
    }

    @Test
    void novaSkipsPatchesWithoutGroundAndVeinsOnlyWhenPlagued() {
        FxArgs plain = FxArgs.builder().number("radius", 4.0D).build();
        Recorder air = run(TragOulRowCues::nova, 4, 14, plain, (Recorder r) -> r.floor = false);
        for (int slot = 2; slot < 20; slot++) {
            assertFalse(air.meshes.containsKey(slot));
        }
        Recorder clean = run(TragOulRowCues::nova, 4, 14, plain);
        assertTrue(clean.meshes.containsKey(2));
        assertFalse(clean.meshes.containsKey(30));
        Recorder plagued = run(TragOulRowCues::nova, 4, 14, FxArgs.builder(plain).flag("plagued", true).build());
        assertTrue(plagued.meshes.containsKey(30));
    }

    @Test
    void comboStacksAddWrapsAndCursesCapGlyphs() {
        assertEquals(1, TragOulRowCues.wraps(0));
        assertEquals(3, TragOulRowCues.wraps(2));
        assertEquals(5, TragOulRowCues.wraps(12));
        assertEquals(1, TragOulRowCues.glyphCount(0));
        assertEquals(6, TragOulRowCues.glyphCount(11));
        Recorder three = run(TragOulRowCues::fistLance, 0, 1, FxArgs.builder().integer("stacks", 2).build());
        assertTrue(three.meshes.containsKey(2));
        assertFalse(three.meshes.containsKey(3));
    }

    @Test
    void bloodTrailIsGoneOnItsLastTick() {
        FxArgs args = FxArgs.builder().integer("ticks", 40).build();
        assertTrue(visible(run(TragOulRowCues::bloodTrail, 10, 40, args).meshes.get(0)));
        assertFalse(visible(run(TragOulRowCues::bloodTrail, 39, 40, args).meshes.get(0)));
    }

    @Test
    void groundAndHeadPickTheirOwnSounds() {
        assertEquals("minecraft:block.soul_sand.step", TragOulRowCues.groundStep(Id.minecraft("soul_sand")));
        assertEquals("minecraft:block.gravel.step", TragOulRowCues.groundStep(Id.minecraft("diamond_block")));
        assertTrue(TragOulRowCues.soulGround(Id.minecraft("soul_soil")));
        assertFalse(TragOulRowCues.soulGround(Id.minecraft("dirt")));
        assertEquals("minecraft:entity.wither_skeleton.hurt", TragOulRowCues.skullSound(Id.minecraft("wither_skeleton_skull")));
        assertEquals("minecraft:entity.skeleton.ambient", TragOulRowCues.skullSound(Id.minecraft("skeleton_skull")));
        assertTrue(heardOver(TragOulRowCues::skullCrown, 10, FxArgs.builder().id("head", Id.minecraft("wither_skeleton_skull")).build())
                .contains(Id.minecraft("entity.wither_skeleton.hurt")));
        assertTrue(heardOver(TragOulRowCues::soulSoil, 10, FxArgs.builder().id("ground", Id.minecraft("soul_sand")).build())
                .contains(Id.minecraft("block.soul_sand.step")));
    }

    @Test
    void fishScalesTakeTheFishColour() {
        assertEquals(0xC8573C, TragOulRowCues.scaleColour(Id.minecraft("cooked_salmon")));
        assertEquals(0xB89A72, TragOulRowCues.scaleColour(Id.minecraft("cod")));
    }

    @Test
    void riftTieDrawsNothingWithoutItsMob() {
        assertFalse(drawsAMesh(TragOulRowCues::riftTie, 12, FxArgs.EMPTY));
        UUID mob = UUID.randomUUID();
        FxArgs args = FxArgs.builder().entity("mob", mob).number("h", 1.8D).build();
        Recorder recorder = run(TragOulRowCues::riftTie, 0, 12, args, (Recorder r) -> r.positions.put(mob, ANCHOR.add(2.0D, 0.0D, 0.0D)));
        assertFalse(recorder.played.isEmpty());
    }

    @Test
    void theStudiedRingStaysClosedOutsideTheArmsUntilTheExposureEnds() {
        FxArgs args = FxArgs.builder().integer("phase", 1).integer("ticks", 120).build();
        Vec3 centre = ANCHOR.add(0.0D, 0.9D, 0.0D);
        for (int age : new int[]{4, 20, 100}) {
            boolean[] sectors = new boolean[12];
            WorldMeshes.clear();
            WorldMeshes.show("probe", run(TragOulDiscoveryPairCues::studiedLance, age, 14, args).meshes.get(0));
            for (WorldMeshes.Batch batch : WorldMeshes.frame(centre.x(), centre.y(), centre.z(), 1.0F)) {
                float[] vertices = BatchPoints.fromCamera(batch, centre.x(), centre.y(), centre.z());
                for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                    double x = vertices[at];
                    double z = vertices[at + 2];
                    assertEquals(0.7D, Math.sqrt(x * x + vertices[at + 1] * vertices[at + 1] + z * z), 0.01D, "age " + age);
                    sectors[(int) ((Math.atan2(z, x) + Math.PI) / (Math.PI * 2.0D) * 11.999D)] = true;
                }
            }
            for (int sector = 0; sector < sectors.length; sector++) {
                assertTrue(sectors[sector], "a gap at age " + age + " sector " + sector);
            }
        }
    }

    @Test
    void theLanceBodyPointsAlongItsFlight() {
        Vec3 east = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3[] heading = new Vec3[1];
        run((CueKit k) -> heading[0] = TragOulRowCues.lanceHeading(k), 0, 1, FxArgs.EMPTY, (Recorder r) -> r.motion = east.multiply(1.5D));
        assertEquals(1.0D, heading[0].x(), 1.0E-9D);
    }
}
