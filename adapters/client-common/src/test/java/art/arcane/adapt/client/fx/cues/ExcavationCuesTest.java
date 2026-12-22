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
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcavationCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    /** Blocks below this height are solid in the test world. */
    private static final int FLOOR = 64;
    private static final Pattern SLOT = Pattern.compile("slot=(-?\\d+)]$");

    private static final class Recorder implements CueKit.Sink {
        private final List<Id> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<WorldMeshes.Mesh> meshes = new ArrayList<>();
        private final List<Integer> slots = new ArrayList<>();
        private final List<IntFunction<WorldMeshes.Mesh>> plays = new ArrayList<>();
        private int floor = FLOOR;
        private boolean firstPerson;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec.type());
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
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
            return firstPerson;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.add(mesh);
            Matcher slot = SLOT.matcher(key.toString());
            slots.add(slot.find() ? Integer.parseInt(slot.group(1)) : -1);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            plays.add(frames);
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y < floor ? 1.0D : Double.NaN;
        }

        private boolean heard(String sound) {
            return sounds.contains(Id.parse(sound));
        }

        private boolean heardAny(String namespacePath) {
            for (Id sound : sounds) {
                if (sound.toString().contains(namespacePath)) {
                    return true;
                }
            }
            return false;
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, Vec3 anchor, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, anchor, args, -1, Id.adapt("excavation"), new Random(3));
    }

    private static List<Vec3> points(WorldMeshes.Mesh mesh) {
        WorldMeshes.clear();
        WorldMeshes.show("probe", mesh);
        List<Vec3> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] vertices = batch.vertices();
            for (int at = 0; at < vertices.length; at += WorldMeshes.STRIDE) {
                points.add(new Vec3(batch.originX() + vertices[at], batch.originY() + vertices[at + 1], batch.originZ() + vertices[at + 2]));
            }
        }
        return points;
    }

    /** Solid everywhere except a straight tunnel along x at y 0, z 2, from x 0 to 14, and the dug cell at the origin. */
    private static boolean tunnel(int x, int y, int z) {
        boolean inTunnel = y == 0 && z == 2 && x >= 0 && x <= 14;
        boolean dug = x == 0 && y == 0 && z == 0;
        return !(inTunnel || dug);
    }

    @Test
    void seismicFrontReachesStepJOnTickJAndNeverPassesTheTarget() {
        assertEquals(0, ExcavationCues.pingArrive(0.5D, 0.8D));
        assertEquals(9, ExcavationCues.pingArrive(8.0D, 0.8D));
        assertEquals(ExcavationCues.pingArrive(8.0D, 0.8D) + 1, (int) Math.ceil(8.0D / 0.8D));
    }

    @Test
    void seismicWallFacesBesideTheLineEachGetOneDecalAtMostTwoPerStep() {
        Vec3 origin = new Vec3(0.5D, 0.5D, 0.5D);
        Vec3 target = new Vec3(10.5D, 0.5D, 0.5D);
        double speed = 0.8D;
        Vec3 direction = target.subtract(origin).normalize();
        int arrive = ExcavationCues.pingArrive(target.subtract(origin).length(), speed);
        Set<Vec3> seen = new HashSet<>();
        int total = 0;
        for (int step = 0; step < arrive; step++) {
            List<ExcavationCues.PingFace> faces = ExcavationCues.pingFaces(origin, direction, (step + 1.0D) * speed, speed,
                    ExcavationCuesTest::tunnel);
            assertTrue(faces.size() <= ExcavationCues.PING_FACES_PER_STEP);
            for (ExcavationCues.PingFace face : faces) {
                assertTrue(seen.add(face.at()), "face cracked twice: " + face.at());
                assertTrue(face.fromLine() <= ExcavationCues.PING_REACH);
            }
            total += faces.size();
        }
        assertTrue(total > 0, "the tunnel beside a line through rock gets cracks");
        assertTrue(total <= 2 * arrive);
    }

    @Test
    void seismicDecalsStayPutWhenTheAnchorMoves() {
        FxArgs args = FxArgs.builder().vector("origin", new Vec3(0.5D, 0.5D, 0.5D)).vector("target", new Vec3(10.5D, 0.5D, 0.5D))
                .number("speed", 0.8D).vector("face", new Vec3(-1.0D, 0.0D, 0.0D)).build();
        Recorder here = new Recorder();
        Recorder there = new Recorder();
        for (int age = 0; age < 6; age++) {
            ExcavationCues.seismicPing(kit(here, age, 40, ANCHOR, args), ExcavationCuesTest::tunnel);
            ExcavationCues.seismicPing(kit(there, age, 40, ANCHOR.add(5.0D, 2.0D, -3.0D), args), ExcavationCuesTest::tunnel);
        }
        assertFalse(here.plays.isEmpty());
        assertEquals(here.plays.size(), there.plays.size());
        for (int index = 0; index < here.plays.size(); index++) {
            assertEquals(points(here.plays.get(index).apply(2)), points(there.plays.get(index).apply(2)));
        }
    }

    @Test
    void seismicKnocksOnStoneAndNeverRingsANote() {
        FxArgs args = FxArgs.builder().vector("origin", new Vec3(0.5D, 0.5D, 0.5D)).vector("target", new Vec3(6.5D, 0.5D, 2.5D))
                .number("speed", 0.8D).vector("face", new Vec3(-1.0D, 0.0D, 0.0D)).build();
        Recorder sink = new Recorder();
        for (int age = 0; age < 40; age++) {
            ExcavationCues.seismicPing(kit(sink, age, 40, ANCHOR, args), ExcavationCuesTest::tunnel);
        }
        assertTrue(sink.heard("minecraft:block.stone.hit"));
        assertFalse(sink.heardAny("note_block"));
        assertFalse(sink.heardAny("amethyst"));
    }

    @Test
    void softCushionHeavesAMoundAndChipsThatGrowWithTheDamageTaken() {
        assertEquals(3, ExcavationCues.cushionChips(0.0D));
        assertEquals(7, ExcavationCues.cushionChips(1.0D));
        Recorder small = new Recorder();
        Recorder big = new Recorder();
        FxArgs light = FxArgs.builder().id("block", Id.minecraft("sand")).number("prevented", 1.0D).build();
        FxArgs heavy = FxArgs.builder().id("block", Id.minecraft("sand")).number("prevented", 40.0D).build();
        assertEquals(1.0D, ExcavationCues.absorbed(kit(big, 0, 12, ANCHOR, heavy)));
        for (int age = 0; age < 12; age++) {
            ExcavationCues.softCushion(kit(small, age, 12, ANCHOR, light));
            ExcavationCues.softCushion(kit(big, age, 12, ANCHOR, heavy));
        }
        assertFalse(small.meshes.isEmpty());
        assertTrue(big.meshes.size() > small.meshes.size());
        assertTrue(small.heard("minecraft:block.rooted_dirt.step"));
    }

    @Test
    void landshaperSlamRunsOneStepATickWithNoStoneOrBlast() {
        assertFalse(ExcavationCues.slamReached(2, 3, 8));
        assertTrue(ExcavationCues.slamReached(3, 3, 8));
        assertFalse(ExcavationCues.slamReached(12, 9, 8));
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(1.0D, 0.0D, 0.0D)).integer("length", 6)
                .id("block", Id.minecraft("grass_block")).build();
        for (int age = 0; age < 14; age++) {
            ExcavationCues.landshaperSlam(kit(sink, age, 14, ANCHOR, args));
        }
        assertFalse(sink.particles.contains(Id.adapt("rock_chip")));
        assertFalse(sink.heard("minecraft:entity.generic.explode"));
        assertTrue(sink.heard("minecraft:block.gravel.fall"));
    }

    @Test
    void gradeRingsStayInsideTheShortSides() {
        List<ExcavationHitCues.GradeRing> strip = ExcavationHitCues.gradeRings(6.0D, 1.5D);
        assertTrue(strip.size() > 1 && strip.size() <= 6);
        for (ExcavationHitCues.GradeRing ring : strip) {
            assertTrue(Math.abs(ring.offset().x()) + ring.radius() <= 6.0D + 1.0E-9D);
            assertTrue(ring.radius() <= 1.5D);
            assertEquals(0.0D, ring.offset().z());
        }
        assertEquals(1, ExcavationHitCues.gradeRings(2.5D, 2.5D).size());
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("hx", 6.0D).number("hz", 1.5D).id("block", Id.minecraft("dirt")).build();
        for (int age = 0; age < ExcavationHitCues.GRADE_TICKS; age++) {
            ExcavationHitCues.gradeSettle(kit(sink, age, ExcavationHitCues.GRADE_TICKS, ANCHOR, args));
        }
        assertFalse(sink.meshes.isEmpty());
    }

    @Test
    void hangingColumnStopsShortOfTheFeetAndIsSkippedPastTheGap() {
        Recorder sink = new Recorder();
        Vec3 feet = new Vec3(10.5D, 67.0D, 10.5D);
        Vec3 floor = ExcavationCues.hangFloor(kit(sink, 0, 30, feet, FxArgs.EMPTY), feet);
        assertNotNull(floor);
        for (int age = 0; age < 30; age++) {
            assertTrue(ExcavationCues.hangHeight(age, 30, 2.9D) <= 2.9D);
        }
        sink.floor = 50;
        assertNull(ExcavationCues.hangFloor(kit(sink, 0, 30, feet, FxArgs.EMPTY), feet));

        Recorder column = new Recorder();
        FxArgs args = FxArgs.builder().integer("ticks", 30).id("block", Id.minecraft("dirt")).build();
        for (int age = 0; age < 30; age++) {
            ExcavationCues.hangingLaunch(kit(column, age, 30, feet, args));
        }
        assertTrue(column.slots.contains(0));
        for (int index = 0; index < column.meshes.size(); index++) {
            if (column.slots.get(index) != 0) {
                continue;
            }
            for (Vec3 point : points(column.meshes.get(index))) {
                assertTrue(point.y() <= feet.y() - 0.1D + 1.0E-6D, "column top reaches " + point.y());
            }
        }
    }

    @Test
    void dugInRimLeavesTheDiggersOwnViewWithinFourTicks() {
        Recorder own = new Recorder();
        own.firstPerson = true;
        FxArgs args = FxArgs.builder().vector("shot", new Vec3(0.0D, 0.0D, 1.0D)).id("block", Id.minecraft("dirt")).build();
        for (int age = 0; age < ExcavationBlockingCues.DUG_TICKS; age++) {
            int before = own.meshes.size();
            ExcavationBlockingCues.dugIn(kit(own, age, ExcavationBlockingCues.DUG_TICKS, ANCHOR, args));
            boolean rim = own.slots.subList(before, own.slots.size()).contains(0);
            assertEquals(age < ExcavationBlockingCues.DUG_FIRST_PERSON, rim, "rim on tick " + age);
        }
        assertTrue(ExcavationBlockingCues.DUG_FIRST_PERSON <= 4);
    }

    @Test
    void counterHeaveBankJumpsSoilOffTheFeetWithAThud() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().flag("bank", true).integer("braces", 3).id("block", Id.minecraft("dirt")).build();
        for (int age = 0; age < ExcavationBlockingCues.BANK_TICKS; age++) {
            ExcavationBlockingCues.counterHeave(kit(sink, age, ExcavationBlockingCues.HEAVE_TICKS, ANCHOR, args));
        }
        assertTrue(sink.heard("minecraft:item.shield.block"));
        assertFalse(sink.meshes.isEmpty());
    }

    @Test
    void counterHeaveReleaseRunsACrackOutToTheEndOfTheLine() {
        Recorder shortLine = new Recorder();
        Recorder longLine = new Recorder();
        for (int age = 0; age < ExcavationBlockingCues.HEAVE_TICKS; age++) {
            ExcavationBlockingCues.counterHeave(kit(shortLine, age, ExcavationBlockingCues.HEAVE_TICKS, ANCHOR, release(6)));
            ExcavationBlockingCues.counterHeave(kit(longLine, age, ExcavationBlockingCues.HEAVE_TICKS, ANCHOR, release(16)));
        }
        assertTrue(shortLine.heard("minecraft:item.shield.block"));
        assertTrue(longLine.heard("minecraft:block.gravel.break"));
        assertTrue(longLine.meshes.size() > shortLine.meshes.size(), "a longer line draws more of the crack");
    }

    private static FxArgs release(int length) {
        return FxArgs.builder().flag("bank", false).integer("braces", 2).integer("length", length)
                .vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).id("block", Id.minecraft("dirt")).build();
    }

    @Test
    void rampartLiftsInTwoStepsWithAGrindingRumble() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().id("block", Id.minecraft("dirt")).vector("direction", new Vec3(0.0D, 0.0D, 1.0D))
                .integer("width", 7).integer("height", 3).integer("heaved", 1).number("distance", 2.0D).build();
        for (int age = 0; age < ExcavationBlockingCues.RAMPART_TICKS; age++) {
            ExcavationBlockingCues.rampart(kit(sink, age, ExcavationBlockingCues.RAMPART_TICKS, ANCHOR, args));
        }
        assertTrue(sink.heard("minecraft:block.rooted_dirt.break"));
        assertTrue(sink.heard("minecraft:block.gravel.break"));
        assertFalse(sink.meshes.isEmpty());
    }

    @Test
    void dugInSoundsTheShieldAndDrawsTheRimForOthers() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("shot", new Vec3(0.0D, 0.0D, 1.0D)).id("block", Id.minecraft("dirt")).build();
        ExcavationBlockingCues.dugIn(kit(sink, 0, ExcavationBlockingCues.DUG_TICKS, ANCHOR, args));
        assertTrue(sink.heard("minecraft:item.shield.block"));
        assertTrue(sink.slots.contains(0));
    }

    @Test
    void curseStainsTheFloorWhenSolidElseTheBackWall() {
        Vec3 center = new Vec3(0.5D, 0.5D, 0.5D);
        ExcavationCues.Stain floor = ExcavationCues.stain(center, new Vec3(1.0D, -0.2D, 0.0D), (int x, int y, int z) -> y < 0);
        assertNotNull(floor);
        assertTrue(floor.floor());
        assertEquals(Vec3.UP, floor.normal());
        ExcavationCues.Stain wall = ExcavationCues.stain(center, new Vec3(1.0D, -0.2D, 0.0D), (int x, int y, int z) -> x > 0);
        assertNotNull(wall);
        assertFalse(wall.floor());
        assertEquals(-1.0D, wall.normal().x());
        assertEquals(0.0D, Math.abs(wall.normal().y()) + Math.abs(wall.normal().z()));
        assertNull(ExcavationCues.stain(center, new Vec3(1.0D, 0.0D, 0.0D), (int x, int y, int z) -> false));

        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().id("block", Id.minecraft("dirt")).vector("into", new Vec3(1.0D, -0.2D, 0.0D)).build();
        for (int age = 0; age < ExcavationCues.CURSE_TICKS; age++) {
            ExcavationCues.curseSurface(kit(sink, age, ExcavationCues.CURSE_TICKS, center, args), (int x, int y, int z) -> y < 0);
        }
        assertFalse(sink.heardAny("amethyst"));
        for (WorldMeshes.Mesh mesh : sink.meshes) {
            for (Vec3 point : points(mesh)) {
                assertTrue(point.y() < 0.6D, "the slump sits low in the cell");
            }
        }
    }

    @Test
    void plagueClotLandsOnTheNextMobOnTickEight() {
        Vec3 from = new Vec3(0.0D, 65.0D, 0.0D);
        Vec3 to = new Vec3(4.0D, 65.0D, 3.0D);
        assertEquals(to, ExcavationHitCues.clotAt(from, to, ExcavationHitCues.CLOT_FLIGHT));
        assertTrue(ExcavationHitCues.clotAt(from, to, ExcavationHitCues.CLOT_FLIGHT / 2).y() > from.y());
        Recorder seep = new Recorder();
        for (int age = 0; age < ExcavationHitCues.SEEP_TICKS; age++) {
            ExcavationHitCues.plagueSeep(kit(seep, age, ExcavationHitCues.SEEP_TICKS, ANCHOR.add(0.0D, 1.0D, 0.0D), FxArgs.EMPTY));
        }
        assertFalse(seep.heardAny("slime"));
        assertTrue(seep.heard("minecraft:block.pointed_dripstone.drip_lava"));
    }

    @Test
    void ambushLaunchOnlyCracksAndRollsSmoke() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("contact", ANCHOR.add(-0.3D, 1.1D, 0.0D)).build();
        for (int age = 0; age < ExcavationCues.AMBUSH_TICKS; age++) {
            ExcavationCues.ambushLaunch(kit(sink, age, ExcavationCues.AMBUSH_TICKS, ANCHOR, args));
        }
        assertEquals(List.of(Id.minecraft("entity.player.attack.crit")), sink.sounds);
        assertFalse(sink.meshes.isEmpty());
    }
}
