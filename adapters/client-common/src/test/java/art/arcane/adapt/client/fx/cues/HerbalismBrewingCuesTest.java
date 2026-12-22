package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRenderer;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.BatchPoints;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cues of Herbalism with Brewing: Fermented Gut's torso rings and Physic Garden's mist. */
class HerbalismBrewingCuesTest {
    private static final Vec3 FEET = new Vec3(10.0D, 64.0D, 10.0D);
    private static final int GROUND_CELL = 63;
    private static final Id POISON = Id.minecraft("poison");
    private static final Id REGENERATION = Id.minecraft("regeneration");

    private record Vertex(Vec3 at, int alpha, int rgb) {
    }

    private static final class Recorder implements CueKit.Sink {
        final List<Id> sounds = new ArrayList<>();

        @Override
        public double collisionTop(int x, int y, int z) {
            return y <= GROUND_CELL ? 1.0D : Double.NaN;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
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
            return false;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            WorldMeshes.show(key, mesh);
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
            WorldMeshes.play(key, ticks, frames);
        }
    }

    @BeforeAll
    static void register() {
        SkillCues.registerAll();
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueSet.Coded coded(String name) {
        CueRenderer renderer = CueRuntime.coded().get(Id.adapt("herbalism/" + name));
        assertTrue(renderer instanceof CueSet.Coded, name + " is a coded cue");
        return (CueSet.Coded) renderer;
    }

    private static List<Vertex> at(Recorder sink, String name, FxArgs args, int age) {
        CueSet.Coded cue = coded(name);
        WorldMeshes.clear();
        cue.drawing().draw(new CueKit(sink, age, cue.ticks(args), false, FEET, args, -1, Id.adapt("herbalism"), new Random(7)));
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

    private static long coloured(List<Vertex> points, Rgb colour) {
        return points.stream().filter((Vertex vertex) -> vertex.rgb() == colour.packed() && vertex.alpha() > 0).count();
    }

    private static double reach(List<Vertex> points, int rgb) {
        double reach = 0.0D;
        for (Vertex vertex : points) {
            if (vertex.rgb() == rgb && vertex.alpha() > 0) {
                reach = Math.max(reach, Math.hypot(vertex.at().x() - FEET.x(), vertex.at().z() - FEET.z()));
            }
        }
        return reach;
    }

    private static int plays(Recorder sink, String sound) {
        return (int) sink.sounds.stream().filter((Id id) -> id.equals(Id.minecraft(sound))).count();
    }

    @Test
    void everyEffectTheAbilitiesNameHasItsOwnColour() {
        assertNotEquals(HerbalismBrewingCues.effectTint(POISON), HerbalismBrewingCues.effectTint(REGENERATION));
        assertEquals(SkillMaterial.BREWING_VAPOUR, HerbalismBrewingCues.effectTint(null));
        assertEquals(SkillMaterial.BREWING_VAPOUR, HerbalismBrewingCues.effectTint(Id.minecraft("luck")));
    }

    @Test
    void fermentedGutRingsTheTorsoInTheHarmfulColourWhileItWaits() {
        FxArgs waiting = FxArgs.builder().id("from", POISON).integer("ticks", 40).build();
        Recorder sink = new Recorder();

        List<Vertex> points = at(sink, "fermented_gut", waiting, 5);

        assertTrue(coloured(points, HerbalismBrewingCues.effectTint(POISON)) > 0);
        assertEquals(0, coloured(points, HerbalismBrewingCues.effectTint(REGENERATION)));
        for (Vertex vertex : points) {
            assertTrue(vertex.at().y() > FEET.y() + 0.4D && vertex.at().y() < FEET.y() + 2.0D, "rings stay on the torso");
        }
        assertTrue(sink.sounds.isEmpty());
    }

    @Test
    void fermentedGutShiftsToTheOppositeColourOnTheFlipAndBurps() {
        FxArgs flip = FxArgs.builder().id("from", POISON).id("to", REGENERATION).flag("flip", true).integer("ticks", 14).build();
        Recorder sink = new Recorder();

        List<Vertex> early = at(sink, "fermented_gut", flip, 0);
        List<Vertex> late = at(sink, "fermented_gut", flip, 9);

        assertTrue(coloured(late, HerbalismBrewingCues.effectTint(REGENERATION)) > 0);
        assertTrue(coloured(early, HerbalismBrewingCues.effectTint(REGENERATION)) < coloured(late, HerbalismBrewingCues.effectTint(REGENERATION)));
        Recorder voice = new Recorder();
        for (int age = 0; age < 4; age++) {
            at(voice, "fermented_gut", flip, age);
        }
        assertEquals(1, plays(voice, "block.brewing_stand.brew"));
        assertEquals(1, plays(voice, "entity.player.burp"));
    }

    @Test
    void physicGardenSpreadsOutToTheRimAsItGrowsAndPlaysTheAzaleaPlace() {
        FxArgs grow = FxArgs.builder().number("radius", 4.0D).color("tint", Rgb.of(0xCD5CAB)).integer("ticks", 28).build();
        Recorder sink = new Recorder();
        int leaf = SkillMaterial.HERBALISM_LEAF.packed();

        at(sink, "physic_garden", grow, 0);
        double early = reach(at(sink, "physic_garden", grow, 1), leaf);
        double late = reach(at(sink, "physic_garden", grow, 11), leaf);

        assertTrue(late > early);
        assertEquals(4.0D, late, 0.35D);
        assertEquals(1, plays(sink, "block.flowering_azalea.place"));
    }

    @Test
    void physicGardenMistTakesThePotionColourAndHangsAboveTheFlowers() {
        FxArgs pulse = FxArgs.builder().number("radius", 3.0D).color("tint", Rgb.of(0xCD5CAB)).flag("pulse", true)
                .integer("ticks", 16).build();
        Recorder sink = new Recorder();

        List<Vertex> points = at(sink, "physic_garden", pulse, 6);

        assertFalse(points.isEmpty());
        assertTrue(coloured(points, Rgb.of(0xCD5CAB)) > 0);
        for (Vertex vertex : points) {
            assertEquals(GROUND_CELL + 1.0D + 0.45D, vertex.at().y(), 0.1D);
        }
        at(sink, "physic_garden", pulse, 0);
        assertEquals(1, plays(sink, "block.beehive.work"));
    }
}
