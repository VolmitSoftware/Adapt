package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.ChronosBind;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Chronos effect rows of the realism pass, drawn headless. */
class ChronosRowCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);
    private static final int GROUND_CELL = 63;
    private static final Vec3 SOUTH = new Vec3(0.0D, 0.0D, 1.0D);

    record Particle(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    record Sound(Id id, float volume, float pitch) {
    }

    record Vertex(Vec3 at, int alpha, int rgb) {
    }

    static final class Recorder implements CueKit.Sink {
        final List<Particle> particles = new ArrayList<>();
        final List<Sound> sounds = new ArrayList<>();
        final Map<Object, WorldMeshes.Mesh> meshes = new HashMap<>();
        Vec3 look = SOUTH;
        Vec3 motion = Vec3.ZERO;
        boolean rightHanded = true;
        boolean firstPerson;
        int ground = GROUND_CELL;
        boolean self;

        @Override
        public boolean self(int entityId) {
            return self;
        }

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= ground ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(new Particle(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(new Sound(sound, volume, pitch));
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
            return look;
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
        public boolean rightHanded(int entityId) {
            return rightHanded;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.put(key, mesh);
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }

        boolean played(String sound) {
            return sounds.stream().anyMatch((Sound one) -> one.id().equals(Id.parseAdapt(sound)));
        }

        List<Particle> of(String type) {
            return particles.stream().filter((Particle one) -> one.spec().type().equals(Id.parseAdapt(type))).toList();
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    static CueKit kit(Recorder sink, Vec3 anchor, int age, int lifetime, int entity, FxArgs args) {
        return new CueKit(sink, age, lifetime, false, anchor, args, entity, Id.adapt("chronos"), new Random(7));
    }

    static List<Vertex> frame() {
        List<Vertex> points = new ArrayList<>();
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            float[] v = BatchPoints.fromCamera(batch, 0.0D, 0.0D, 0.0D);
            for (int at = 0, index = 0; at < v.length; at += WorldMeshes.STRIDE, index++) {
                int argb = batch.colors()[index];
                points.add(new Vertex(new Vec3(v[at], v[at + 1], v[at + 2]), argb >>> 24, argb & 0xFFFFFF));
            }
        }
        return points;
    }

    // chronos-hunter:2 Rooted Prey

    @Test
    void rootedPreyThreadIsBrassAndWiderWhileOtherBindsKeepTheirs() {
        assertEquals(SkillMaterial.CHRONOS_BRASS.packed(), ChronosBind.ROOTED_PREY.tint);
        assertEquals(0.5F, ChronosBind.ROOTED_PREY.volume);
        for (ChronosBind bind : ChronosBind.values()) {
            if (bind != ChronosBind.ROOTED_PREY) {
                assertEquals(0.38F, bind.volume, bind.name());
            }
        }
        Recorder sink = new Recorder();
        ChronosCues.root(kit(sink, FEET, 4, ChronosCues.ROOT_TICKS, 5, bindArgs(ChronosBind.ROOTED_PREY)));
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.rgb() == SkillMaterial.CHRONOS_BRASS.packed()));
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.rgb() == SkillMaterial.HUNTER_BONE.packed()));
        Recorder first = new Recorder();
        ChronosCues.root(kit(first, FEET, 0, ChronosCues.ROOT_TICKS, 5, bindArgs(ChronosBind.ROOTED_PREY)));
        assertTrue(first.played("minecraft:block.bone_block.place"));
    }

    @Test
    void rootedPreyLeavesBloodAfterTheThreadWhileOtherBindsDrawNoneOfIt() {
        Recorder sink = new Recorder();
        ChronosCues.root(kit(sink, FEET, 10, ChronosCues.ROOT_TICKS, 5, bindArgs(ChronosBind.ROOTED_PREY)));
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.rgb() == SkillMaterial.HUNTER_BLOOD.packed()));
        WorldMeshes.clear();
        for (ChronosBind bind : ChronosBind.values()) {
            if (bind == ChronosBind.ROOTED_PREY) {
                continue;
            }
            for (int age = 0; age < ChronosCues.ROOT_TICKS; age++) {
                ChronosCues.root(kit(new Recorder(), FEET, age, ChronosCues.ROOT_TICKS, 5, bindArgs(bind)));
                int tick = age;
                assertTrue(frame().stream().noneMatch((Vertex v) -> v.rgb() == SkillMaterial.HUNTER_BLOOD.packed()
                        || v.rgb() == SkillMaterial.HUNTER_BONE.packed()), bind + " " + tick);
                if (age >= 13) {
                    assertTrue(frame().isEmpty(), bind + " " + tick);
                }
                WorldMeshes.clear();
            }
        }
    }

    private static FxArgs bindArgs(ChronosBind bind) {
        return FxArgs.builder().text("bind", bind.name()).number("width", 0.6D).vector("direction", SOUTH).build();
    }

    // chronos-stealth:3 Frozen Prey

    @Test
    void frozenPreySmokeCurlsToBothSidesOutsideTheBodyInStealthColours() {
        Vec3 hit = new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 struck = FEET.add(0.0D, 1.2D, 0.0D);
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("direction", hit).number("height", 1.95D).build();
        ChronosPairHoldCues.frozenPrey(kit(sink, struck, 0, ChronosPairHoldCues.FROZEN_PREY_TICKS, -1, args));
        List<Vertex> drawn = frame();
        assertFalse(drawn.isEmpty());
        Vec3 axis = struck.add(hit.multiply(0.3D));
        for (Vertex v : drawn) {
            assertTrue(v.rgb() == SkillMaterial.STEALTH_SMOKE.packed() || v.rgb() == SkillMaterial.STEALTH_WOOL.packed());
            double across = Math.hypot(v.at().x() - axis.x(), v.at().z() - axis.z());
            assertTrue(across >= 0.3D - 0.04D, "inside the body: " + across);
        }
        assertFalse(sink.played("minecraft:entity.illusioner.mirror_move"));
        assertTrue(sink.played("minecraft:block.wool.hit"));
        Vec3 side = CueKit.side(hit);
        Vec3[] one = ChronosPairHoldCues.tongueKnots(side, hit, 0.0D);
        Vec3[] two = ChronosPairHoldCues.tongueKnots(side.multiply(-1.0D), hit, 0.0D);
        assertTrue(one[3].dot(side) > 0.0D && two[3].dot(side) < 0.0D);
    }

    // chronos-taming:2 Pack in Stasis

    @Test
    void packInStasisJawsCloseInHideAndReadEveryArgument() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("radius", 0.3D).id("pet", Id.minecraft("wolf")).vector("direction", SOUTH).build();
        ChronosPairHoldCues.packInStasis(kit(sink, FEET.add(0.0D, 0.8D, 0.0D), 0, ChronosPairHoldCues.PACK_BITE_TICKS, -1, args));
        assertEquals(2, sink.meshes.size());
        List<Vertex> open = frame();
        assertTrue(open.stream().allMatch((Vertex v) -> v.rgb() == SkillMaterial.TAMING_HIDE.packed()));
        double openSpan = open.stream().mapToDouble((Vertex v) -> v.at().y()).max().orElse(0)
                - open.stream().mapToDouble((Vertex v) -> v.at().y()).min().orElse(0);
        assertTrue(sink.played("minecraft:entity.wolf.growl"));
        assertTrue(sink.played("minecraft:block.sand.break"));
        WorldMeshes.clear();
        ChronosPairHoldCues.packInStasis(kit(new Recorder(), FEET.add(0.0D, 0.8D, 0.0D), 2, ChronosPairHoldCues.PACK_BITE_TICKS, -1, args));
        List<Vertex> shut = frame();
        double shutSpan = shut.stream().mapToDouble((Vertex v) -> v.at().y()).max().orElse(0)
                - shut.stream().mapToDouble((Vertex v) -> v.at().y()).min().orElse(0);
        assertEquals(0.1D, openSpan - shutSpan, 1.0E-3D);
        for (Vertex v : shut) {
            assertEquals(FEET.z(), v.at().z(), 1.0E-6D);
        }

        Recorder fox = new Recorder();
        ChronosPairHoldCues.packInStasis(kit(fox, FEET, 0, 10, -1, FxArgs.builder().id("pet", Id.minecraft("parrot")).build()));
        assertTrue(fox.played("minecraft:entity.fox.bite"));
    }

    @Test
    void aFreePetLeavesPrintsOnlyWhileItMoves() {
        Recorder still = new Recorder();
        ChronosPairHoldCues.packInStasisFree(kit(still, FEET, 8, 2400, 4, FxArgs.EMPTY));
        assertTrue(frame().isEmpty());
        Recorder walking = new Recorder();
        walking.motion = new Vec3(0.0D, 0.0D, 0.2D);
        ChronosPairHoldCues.packInStasisFree(kit(walking, FEET, 8, 2400, 4, FxArgs.EMPTY));
        List<Vertex> print = frame();
        assertFalse(print.isEmpty());
        for (Vertex v : print) {
            assertEquals(FEET.y() + CueKit.GROUND_LIFT, v.at().y(), 1.0E-4D);
            assertEquals(SkillMaterial.CHRONOS_SAND.packed(), v.rgb());
        }
        WorldMeshes.clear();
        ChronosPairHoldCues.packInStasisFree(kit(walking, FEET, 9, 2400, 4, FxArgs.EMPTY));
        assertTrue(frame().isEmpty());
    }

    // chronos-tragoul:1 Echoed Deaths

    @Test
    void echoedDeathsBurstsInOneBloodAndBoneWithNoInk() {
        FxArgs args = FxArgs.builder().number("radius", 4.0D).build();
        for (int age = 0; age < ChronosUndoPairCues.ECHOED_DEATHS_TICKS; age++) {
            Recorder sink = new Recorder();
            ChronosUndoPairCues.echoedDeaths(kit(sink, FEET.add(0.0D, 0.5D, 0.0D), age, ChronosUndoPairCues.ECHOED_DEATHS_TICKS, -1, args));
            for (Vertex v : frame()) {
                assertTrue(v.rgb() != TimeThreads.INK, "age " + age);
                int red = v.rgb() >> 16 & 0xFF;
                int blue = v.rgb() & 0xFF;
                assertTrue(red >= blue, "a blood or bone colour at age " + age + ": " + Integer.toHexString(v.rgb()));
            }
            WorldMeshes.clear();
        }
        Recorder first = new Recorder();
        ChronosUndoPairCues.echoedDeaths(kit(first, FEET.add(0.0D, 0.5D, 0.0D), 0, ChronosUndoPairCues.ECHOED_DEATHS_TICKS, -1, args));
        assertEquals(3, first.of(ChronosArt.SAND).size());
        assertTrue(first.sounds.stream().anyMatch((Sound sound) -> sound.id().equals(Id.minecraft("entity.generic.explode"))
                && sound.pitch() == 1.0F));
        assertTrue(first.played("minecraft:block.bone_block.break"));
    }

    @Test
    void echoedDeathsPoolGrowsWithTheBlastAndCaps() {
        assertEquals(0.6D, ChronosUndoPairCues.poolRadius(2.0D), 1.0E-9D);
        assertEquals(ChronosUndoPairCues.POOL_CAP, ChronosUndoPairCues.poolRadius(10.0D), 1.0E-9D);
    }

    @Test
    void splintersStaySilent() {
        Recorder sink = new Recorder();
        TragOulCues.splinters(kit(sink, FEET, 0, 14, -1, FxArgs.EMPTY), 0, 4.0D, 1, 2);
        assertTrue(sink.sounds.isEmpty());
    }

    // base stasis_field

    private static final Vec3 FIELD = FEET.add(0.0D, 1.0D, 0.0D);

    @Test
    void stasisShowsAFaintSandShellAndAGroundRingWithoutPetalRibbons() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("radius", 4.0D).build();
        ChronosFieldCues.held(kit(sink, FIELD, 20, 2400, -1, args), StoppedTime.STASIS);

        List<Vertex> points = frame();
        assertTrue(points.stream().noneMatch((Vertex v) -> v.rgb() == 0xE8BBFF));
        boolean shell = false;
        boolean ring = false;
        for (Vertex v : points) {
            double distance = v.at().distance(FIELD);
            if (Math.abs(distance - 4.0D) < 0.05D && v.at().y() > 64.5D) {
                assertTrue(v.alpha() <= 52, "shell alpha " + v.alpha());
                shell |= v.alpha() > 0;
            }
            double across = Math.hypot(v.at().x() - FIELD.x(), v.at().z() - FIELD.z());
            if (Math.abs(v.at().y() - 64.02D) < 1.0E-3D && across > 3.7D && across < 4.01D) {
                ring |= v.alpha() > 0 && v.alpha() <= 103;
            }
            if (v.alpha() == 255) {
                assertTrue(v.at().y() >= 64.0D - 1.0E-3D, "piece under the floor at " + v.at());
            }
        }
        assertTrue(shell);
        assertTrue(ring);
    }

    @Test
    void fromInsideTheFieldOnlyTheFarHalfOfTheShellShows() {
        Recorder sink = new Recorder();
        sink.self = true;
        FxArgs args = FxArgs.builder().number("radius", 4.0D).build();
        ChronosFieldCues.held(kit(sink, FIELD, 20, 2400, 3, args), StoppedTime.STASIS);

        boolean any = false;
        for (Vertex v : frame()) {
            if (Math.abs(v.at().distance(FIELD) - 4.0D) < 0.05D && v.at().y() > 64.5D && v.alpha() > 0) {
                assertTrue(v.at().z() - FIELD.z() > -0.2D, "near shell at " + v.at());
                any = true;
            }
        }
        assertTrue(any);
    }

    // upgrade frozen_moment

    @Test
    void frozenSplitsRunAlongTheGroundInViolet() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("radius", 4.0D).build();
        ChronosFieldCues.split(kit(sink, FIELD.add(0.0D, 0.2D, 0.0D), 0, 7, -1, args));
        ChronosFieldCues.split(kit(sink, FIELD.add(0.0D, 0.2D, 0.0D), 3, 7, -1, args));

        List<Vertex> points = frame();
        assertFalse(points.isEmpty());
        for (Vertex v : points) {
            assertEquals(0xB58AE6, v.rgb());
            assertEquals(64.05D, v.at().y(), 0.05D);
        }
        assertTrue(sink.played("minecraft:block.amethyst_block.break"));
        assertFalse(sink.played("minecraft:block.glass.break"));
    }

    @Test
    void frozenSplitsNeedGroundUnderTheShard() {
        Recorder sink = new Recorder();
        sink.ground = 50;
        ChronosFieldCues.split(kit(sink, FIELD, 3, 7, -1, FxArgs.builder().number("radius", 4.0D).build()));
        assertTrue(frame().isEmpty());
    }

    @Test
    void frozenCrystalsStandKneeToChestHighOnTheGround() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("radius", 6.0D).build();
        ChronosFieldCues.held(kit(sink, FIELD.add(0.0D, 0.2D, 0.0D), 20, 2400, -1, args), StoppedTime.FROZEN);

        List<Vertex> points = frame();
        assertFalse(points.isEmpty());
        for (Vertex v : points) {
            assertTrue(v.at().y() >= 64.0D - 1.0E-3D && v.at().y() <= 65.3D + 1.0E-3D, "crystal at " + v.at());
            assertTrue(Math.hypot(v.at().x() - FIELD.x(), v.at().z() - FIELD.z()) <= 3.2D);
        }
    }

    @Test
    void theGripIsSandAndTheReleaseCracksAmethyst() {
        Recorder sink = new Recorder();
        ChronosFieldCues.grip(kit(sink, FEET, 0, 9, -1, FxArgs.EMPTY));
        for (Vertex v : frame()) {
            assertEquals(StoppedTime.SAND_TINT, v.rgb());
        }
        assertTrue(sink.played("minecraft:block.amethyst_cluster.place"));

        Recorder end = new Recorder();
        ChronosFieldCues.release(kit(end, FIELD, 4, StoppedTime.FROZEN.release(), -1, FxArgs.EMPTY), StoppedTime.FROZEN);
        assertTrue(end.played("minecraft:block.small_amethyst_bud.break"));
        assertFalse(end.played("minecraft:block.glass.break"));
    }

    // upgrade time_lord

    @Test
    void timeLordClosesADialOnTheTopFaceAndSettlesSand() {
        Vec3 top = new Vec3(4.5D, 64.0D, 0.5D);
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().number("radius", 4.0D).integer("count", 9).build();
        ChronosCues.timeLordRestored(kit(sink, top, 0, ChronosCues.TIME_LORD_TICKS, -1, args));

        List<Vertex> dial = frame();
        assertFalse(dial.isEmpty());
        for (Vertex v : dial) {
            assertEquals(top.y(), v.at().y(), 0.1D);
        }
        assertTrue(sink.played("minecraft:block.bell.resonate"));

        Recorder later = new Recorder();
        ChronosCues.timeLordRestored(kit(later, top, 2, ChronosCues.TIME_LORD_TICKS, -1, args));
        assertEquals(6, later.of(ChronosArt.SAND).size());
        for (Particle grain : later.of(ChronosArt.SAND)) {
            assertTrue(grain.at().y() > top.y() + 0.2D);
        }
    }

    // chronos-brewing:2 Steeped Bomb

    @Test
    void steepedBombBreaksTheBottleIntoGlassAndAPotionSplash() {
        Vec3 rim = FEET.add(0.0D, 1.0D, 0.0D);
        FxArgs args = FxArgs.builder().color("color", Rgb.of(0x484D48))
                .vector("direction", new Vec3(-1.0D, 0.0D, 0.0D)).build();
        Recorder sink = new Recorder();
        ChronosPairCues.steepedBomb(kit(sink, rim, 0, ChronosPairCues.STEEPED_BOMB_TICKS, -1, args));
        assertTrue(sink.played("minecraft:entity.splash_potion.break"));
        assertTrue(sink.played("minecraft:block.sand.step"));
        WorldMeshes.clear();

        Recorder later = new Recorder();
        ChronosPairCues.steepedBomb(kit(later, rim, 3, ChronosPairCues.STEEPED_BOMB_TICKS, -1, args));
        List<Vertex> points = frame();
        assertTrue(points.stream().anyMatch((Vertex v) -> v.rgb() == 0x484D48 && v.at().x() < rim.x() - 0.05D));
        assertTrue(points.stream().noneMatch((Vertex v) -> v.rgb() == 0x484D48 && v.at().x() > rim.x() + 0.05D));
        assertTrue(points.stream().anyMatch((Vertex v) -> v.rgb() != 0x484D48));
        assertTrue(later.sounds.isEmpty());

        Recorder grains = new Recorder();
        ChronosPairCues.steepedBomb(kit(grains, rim, 1, ChronosPairCues.STEEPED_BOMB_TICKS, -1, args));
        assertEquals(3, grains.of(ChronosArt.SAND).size());

        WorldMeshes.clear();
        ChronosPairCues.steepedBomb(kit(new Recorder(), rim, ChronosPairCues.STEEPED_BOMB_TICKS - 1, ChronosPairCues.STEEPED_BOMB_TICKS, -1, args));
        assertTrue(frame().isEmpty());
    }
}
