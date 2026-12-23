package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.ui.UiCamera;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GolemancyRealismCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10, 64, 10);

    private static final class Recorder implements CueKit.Sink {
        private final Map<Object, WorldMeshes.Mesh> meshes = new LinkedHashMap<>();
        private final List<String> sounds = new ArrayList<>();
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final CueKit.Camera camera;

        private Recorder(CueKit.Camera camera) {
            this.camera = camera;
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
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
            return camera != null && camera.firstPerson();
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

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args) {
        return draw(cue, age, lifetime, args, null);
    }

    private static Recorder draw(Consumer<CueKit> cue, int age, int lifetime, FxArgs args, CueKit.Camera camera) {
        WorldMeshes.clear();
        Recorder sink = new Recorder(camera);
        cue.accept(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("golemancy"), new Random(5)));
        return sink;
    }

    /** The highest vertex alpha drawn this frame, 0 to 255. */
    private static int peakAlpha() {
        int peak = 0;
        for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
            for (int color : batch.colors()) {
                peak = Math.max(peak, color >>> 24);
            }
        }
        return peak;
    }

    @Test
    void golemCleaveDrawsOneNickPerSweptTargetAndNoneWithoutTargets() {
        FxArgs bare = FxArgs.builder().number("yaw", 0.0D).number("radius", 3.0D).number("half", 60.0D).number("height", 2.7D).build();
        FxArgs swept = FxArgs.builder(bare).vector("t0", new Vec3(0.2D, 1.0D, 2.0D)).vector("t1", new Vec3(-0.5D, 1.0D, 2.0D)).build();
        int bands = draw(GolemancyHitCues::golemCleave, 3, 10, bare).meshes.size();
        int nicked = draw(GolemancyHitCues::golemCleave, 3, 10, swept).meshes.size();

        assertEquals(bands + 2, nicked);
        assertTrue(draw(GolemancyHitCues::golemCleave, 0, 10, swept).sounds.contains("minecraft:item.axe.scrape"));
        assertFalse(draw(GolemancyHitCues::golemCleave, 0, 10, bare).sounds.contains("minecraft:item.axe.scrape"));
    }

    @Test
    void golemCleaveLeavesAnOwnerInsideTheConeNoBandAfterTickFour() {
        FxArgs bare = FxArgs.builder().number("yaw", 0.0D).number("radius", 3.0D).number("half", 60.0D).number("height", 2.7D).build();
        CueKit.Camera inside = new CueKit.Camera(new UiCamera(ANCHOR.x(), ANCHOR.y() + 1.6D, ANCHOR.z() + 1.0D, 0F, 0F, 70D), 1920, 1080, true);

        assertTrue(draw(GolemancyHitCues::golemCleave, 5, 10, bare).meshes.size() > 0);
        assertEquals(0, draw(GolemancyHitCues::golemCleave, 5, 10, bare, inside).meshes.size());
    }

    @Test
    void bastionBraceHoldsItsAlphaAcrossUpdatesAndShowsHealLightOnlyWhileHealing() {
        FxArgs held = FxArgs.builder().number("height", 2.7D).vector("facing", new Vec3(1, 0, 0)).integer("at", 40).build();
        draw(GolemancyPairCues::bastionBrace, 30, 20, held);
        int early = peakAlpha();
        draw(GolemancyPairCues::bastionBrace, 90, 20, held);

        assertEquals(early, peakAlpha());
        assertEquals(2, draw(GolemancyPairCues::bastionBrace, 30, 20, held).meshes.size());
        FxArgs healing = FxArgs.builder(held).flag("healing", true).build();
        assertEquals(3, draw(GolemancyPairCues::bastionBrace, 30, 20, healing).meshes.size());
    }

    @Test
    void copperArcIsVisibleForFourTicksAtMost() {
        FxArgs args = FxArgs.builder().number("height", 1.0D).number("side", -1.0D).build();
        int visible = 0;
        for (int age = 0; age < 5; age++) {
            if (!draw(GolemancyCues::copperArc, age, 5, args).meshes.isEmpty()) {
                visible++;
            }
        }

        assertTrue(visible <= 4);
    }

    @Test
    void frameVentLiftsPlatesOnlyOffIronAndCopperFrames() {
        FxArgs from = FxArgs.builder().number("height", 2.7D).vector("from", new Vec3(1, 0, 0)).build();
        int copper = draw(GolemancyPairCues::frameVent, 2, 16, FxArgs.builder(from).text("body", "COPPER").build()).meshes.size();
        int bone = draw(GolemancyPairCues::frameVent, 2, 16, FxArgs.builder(from).text("body", "BONE").build()).meshes.size();

        assertEquals(bone + 2, copper);
        assertTrue(draw(GolemancyPairCues::frameVent, 0, 16, from).sounds.contains("minecraft:block.fire.extinguish"));
    }

    @Test
    void shadowStepDrawsAPoolAndNeverPlaysTheEndermanSound() {
        Recorder step = draw(GolemancyCues::shadowStep, 0, 14, FxArgs.builder().number("height", 2.7D).build());

        assertFalse(step.meshes.isEmpty());
        assertFalse(step.sounds.contains("minecraft:entity.enderman.teleport"));
        assertTrue(step.particles.isEmpty());
    }

    @Test
    void bladeTrailDrawsOneStripePerBladeSkill() {
        FxArgs none = FxArgs.builder().number("yaw", 0.0D).build();
        FxArgs all = FxArgs.builder(none).flag("poison", true).flag("slow", true).build();
        int plain = draw(GolemancyCues::bladeTrail, 2, 10, none).meshes.size();

        assertEquals(plain + 2, draw(GolemancyCues::bladeTrail, 2, 10, all).meshes.size());
        assertTrue(draw(GolemancyCues::bladeTrail, 2, 10, all).particles.isEmpty());
    }

    @Test
    void golemClapRollsItsRingOutOnlyFromTickTen() {
        FxArgs args = FxArgs.builder().vector("from", new Vec3(4, 0, 0)).number("radius", 4.0D).build();

        assertEquals(0, draw(GolemancyHitCues::golemClap, 6, 18, args).meshes.size());
        assertEquals(1, draw(GolemancyHitCues::golemClap, 12, 18, args).meshes.size());
        assertTrue(draw(GolemancyHitCues::golemClap, 7, 18, args).sounds.contains("minecraft:entity.iron_golem.attack"));
    }

    @Test
    void lastStandHoldKeepsTheBandAndCoreSteadyOnceFadedIn() {
        FxArgs args = FxArgs.builder().number("height", 2.7D).integer("ticks", 100).build();
        Recorder held = draw(GolemancyCues::lastStandHold, 20, 100, args);

        assertEquals(2, held.meshes.size());
        assertTrue(peakAlpha() > 0);
    }

    @Test
    void reapingFramesPuffsOncePerCropUpToSixteenUnderOneWave() {
        FxArgs field = FxArgs.builder().number("reach", 4.0D).integer("crops", 40).build();
        Recorder start = draw(GolemancyPairCues::reapingFrames, 0, 12, field);
        Recorder later = draw(GolemancyPairCues::reapingFrames, 5, 12, field);

        assertEquals(16, start.particles.size());
        assertEquals(List.of("minecraft:block.crop.break"), start.sounds);
        assertEquals(1, later.meshes.size());
        assertTrue(later.particles.isEmpty());
        assertTrue(later.sounds.isEmpty());
        assertEquals(3, draw(GolemancyPairCues::reapingFrames, 0, 12, FxArgs.builder(field).integer("crops", 3).build()).particles.size());
    }

    @Test
    void larderLinkKeepsItsCrumbsOutOfTheEatersOwnView() {
        FxArgs food = FxArgs.builder().id("food", Id.minecraft("bread")).build();
        CueKit.Camera eater = new CueKit.Camera(new UiCamera(ANCHOR.x(), ANCHOR.y() + 0.32D, ANCHOR.z(), 0F, 0F, 70D), 1920, 1080, true);
        Recorder seen = draw(GolemancyPairCues::larderLink, 0, 1, food);
        Recorder own = draw(GolemancyPairCues::larderLink, 0, 1, food, eater);

        assertEquals(6, seen.particles.size());
        assertTrue(own.particles.isEmpty());
        assertEquals(List.of("minecraft:entity.generic.eat"), seen.sounds);
        assertEquals(seen.sounds, own.sounds);
    }
}
