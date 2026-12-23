package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CueKitTest {
    private record Drawn(ParticleSpec spec, Vec3 at, Vec3 velocity) {
    }

    private static class Recorder implements CueKit.Sink {
        private final List<Drawn> drawn = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private double density = 1.0D;
        private Vec3 motion;
        private Vec3 look;
        private int viewer = -1;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(new Drawn(spec, new Vec3(x, y, z), new Vec3(vx, vy, vz)));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
        }

        @Override
        public boolean known(Id particle) {
            return particle.namespace().equals(Id.MINECRAFT) || particle.path().equals("gust");
        }

        @Override
        public double density() {
            return density;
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
            return entityId == viewer;
        }

        @Override
        public ParticleSpec tinted(Id skill, ParticleSpec spec) {
            return spec.type().equals(Id.adapt("gust")) && skill.equals(Id.adapt("agility"))
                    ? new ParticleSpec(spec.type(), new ParticleData.Color(new Rgb(7, 8, 9))) : spec;
        }
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, boolean attached, FxArgs args) {
        return new CueKit(sink, age, lifetime, attached, new Vec3(10, 64, 10), args, 7, Id.adapt("agility"), new Random(3));
    }

    @Test
    void loopIsHeldOnTheFollowedEntityAtTheAnchor() {
        List<String> held = new ArrayList<>();
        Recorder sink = new Recorder() {
            @Override
            public void loop(Id sound, int entityId, Vec3 at, float volume, float pitch) {
                held.add(sound + " " + entityId + " " + at + " " + volume + " " + pitch);
            }
        };
        CueKit kit = kit(sink, 3, 10, true, FxArgs.EMPTY);
        kit.loop("adapt:kinetics.wind_loop", 0.5D, 1.25D);

        assertEquals(List.of(Id.adapt("kinetics.wind_loop") + " 7 " + kit.anchor() + " 0.5 1.25"), held);
    }

    @Test
    void loopVolumeEasesToItsTargetWithoutOvershoot() {
        float volume = 0.0F;
        int ticks = 0;
        while (volume < 0.5F && ticks < 100) {
            float next = LoopSounds.eased(volume, 0.5F);
            assertTrue(next > volume && next <= 0.5F);
            volume = next;
            ticks++;
        }
        assertEquals(0.5F, volume, 1.0E-6F);
        assertTrue(ticks > 4, "fades in over several ticks");
        int fade = 0;
        while (volume > 0.0F && fade < 100) {
            float next = LoopSounds.eased(volume, 0.0F);
            assertTrue(next < volume && next >= 0.0F);
            volume = next;
            fade++;
        }
        assertEquals(0.0F, volume, 1.0E-6F);
        assertTrue(fade > 6, "fades out over several ticks");
    }

    @Test
    void loopThatNeverPlayedIsStartedAgainOnlyAfterItsChance() {
        assertFalse(LoopSounds.lapsed(105, 100));
        assertTrue(LoopSounds.lapsed(100 + LoopSounds.RESTART_TICKS, 100));
        assertTrue(LoopSounds.lapsed(3, 100), "a tick count that started over");
    }

    @Test
    void firstPersonActorIsOnlyTheFollowedViewer() {
        Recorder sink = new Recorder();
        assertFalse(kit(sink, 0, 10, false, FxArgs.EMPTY).firstPersonActor());
        sink.viewer = 7;
        assertTrue(kit(sink, 0, 10, false, FxArgs.EMPTY).firstPersonActor());
    }

    @Test
    void ringSitsOnItsRadiusAndMovesOutward() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 0, 10, false, FxArgs.EMPTY);
        kit.ring(kit.brush("gust"), kit.anchor(), 2.0D, 12, 0.1D, 0.05D);

        assertEquals(12, sink.drawn.size());
        for (Drawn drawn : sink.drawn) {
            Vec3 offset = drawn.at().subtract(kit.anchor());
            assertEquals(2.0D, Math.hypot(offset.x(), offset.z()), 1.0E-9D);
            assertEquals(0.0D, offset.y(), 1.0E-9D);
            assertEquals(0.1D, Math.hypot(drawn.velocity().x(), drawn.velocity().z()), 1.0E-9D);
            assertTrue(offset.x() * drawn.velocity().x() + offset.z() * drawn.velocity().z() > 0.0D);
            assertEquals(0.05D, drawn.velocity().y(), 1.0E-9D);
        }
    }

    @Test
    void discFacesItsNormal() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 0, 10, false, FxArgs.EMPTY);
        Vec3 normal = new Vec3(1, 0, 0);
        kit.disc(kit.brush("gust"), kit.anchor(), normal, 1.5D, 16, 0.0D, 0.2D);

        for (Drawn drawn : sink.drawn) {
            Vec3 offset = drawn.at().subtract(kit.anchor());
            assertEquals(0.0D, offset.dot(normal), 1.0E-9D);
            assertEquals(1.5D, offset.length(), 1.0E-9D);
            assertEquals(0.2D, drawn.velocity().x(), 1.0E-9D);
        }
    }

    @Test
    void coneStaysInsideItsAngleAndSpeeds() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 0, 10, false, FxArgs.EMPTY);
        Vec3 direction = new Vec3(0, 1, 1).normalize();
        kit.cone(kit.brush("gust"), kit.anchor(), direction, 20.0D, 200, 0.2D, 0.4D);

        assertEquals(200, sink.drawn.size());
        double limit = Math.cos(Math.toRadians(20.0D)) - 1.0E-9D;
        for (Drawn drawn : sink.drawn) {
            double speed = drawn.velocity().length();
            assertTrue(speed >= 0.2D - 1.0E-9D && speed <= 0.4D + 1.0E-9D);
            assertTrue(drawn.velocity().normalize().dot(direction) >= limit);
        }
    }

    @Test
    void lineAndSpiralSpanTheirLength() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 0, 10, false, FxArgs.EMPTY);
        Vec3 from = kit.anchor();
        Vec3 to = kit.at(4, 0, 0);
        kit.line(kit.brush("gust"), from, to, 5, Vec3.ZERO);

        assertEquals(from, sink.drawn.get(0).at());
        assertEquals(to, sink.drawn.get(4).at());

        sink.drawn.clear();
        kit.spiral(kit.brush("gust"), from, Vec3.UP, 1.0D, 3.0D, 2.0D, 9, 0.0D, 0.0D, 0.0D);
        assertEquals(64.0D, sink.drawn.get(0).at().y(), 1.0E-9D);
        assertEquals(67.0D, sink.drawn.get(8).at().y(), 1.0E-9D);
        for (Drawn drawn : sink.drawn) {
            Vec3 offset = drawn.at().subtract(from);
            assertEquals(1.0D, Math.hypot(offset.x(), offset.z()), 1.0E-9D);
        }
    }

    @Test
    void countsFollowDensityAndStrength() {
        Recorder sink = new Recorder();
        sink.density = 0.5D;
        CueKit kit = kit(sink, 0, 10, false, FxArgs.EMPTY);

        assertEquals(5, kit.count(10));
        assertEquals(1, kit.count(1));
        assertEquals(0, kit.count(10, 0.0D));
        assertEquals(3, kit.count(10, 0.5D));
    }

    @Test
    void envelopeRisesHoldsAndFalls() {
        Recorder sink = new Recorder();
        assertEquals(0.25D, kit(sink, 0, 20, false, FxArgs.EMPTY).envelope(4, 5), 1.0E-9D);
        assertEquals(1.0D, kit(sink, 10, 20, false, FxArgs.EMPTY).envelope(4, 5), 1.0E-9D);
        assertEquals(0.2D, kit(sink, 19, 20, false, FxArgs.EMPTY).envelope(4, 5), 1.0E-9D);
        assertEquals(1.0D, kit(sink, 19, 20, true, FxArgs.EMPTY).envelope(4, 5), 1.0E-9D);
    }

    @Test
    void headingPrefersTheDirectionArgumentThenMotionThenLook() {
        Recorder sink = new Recorder();
        FxArgs aimed = FxArgs.builder().vector("direction", new Vec3(3, 5, 0)).build();
        assertEquals(new Vec3(1, 0, 0), kit(sink, 0, 10, false, aimed).heading());

        sink.motion = new Vec3(0, -1, 0.5D);
        assertEquals(new Vec3(0, 0, 1), kit(sink, 0, 10, false, FxArgs.EMPTY).heading());

        sink.motion = Vec3.ZERO;
        sink.look = new Vec3(-1, 0, 0);
        assertEquals(new Vec3(-1, 0, 0), kit(sink, 0, 10, false, FxArgs.EMPTY).heading());
    }

    @Test
    void aCueAtABarePositionTakesTheLookOfItsCause() {
        Recorder sink = new Recorder();
        FxArgs caused = FxArgs.builder().vector(FxFrame.CAUSE_LOOK, new Vec3(-2, 0, 0)).build();
        assertEquals(new Vec3(-1, 0, 0), kit(sink, 0, 10, false, caused).look());
        assertEquals(new Vec3(-1, 0, 0), kit(sink, 0, 10, false, caused).heading());

        FxArgs aimed = FxArgs.builder(caused).vector("direction", new Vec3(3, 0, 0)).build();
        assertEquals(new Vec3(1, 0, 0), kit(sink, 0, 10, false, aimed).look());
    }

    @Test
    void brushesFallBackTintAndCrack() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 0, 10, false, FxArgs.EMPTY);

        assertEquals(Id.adapt("gust"), kit.brush("gust").spec().type());
        assertEquals(Id.minecraft("poof"), kit.brush("speedline").spec().type());
        assertEquals(Id.minecraft("crit"), kit.brush("speedline", "minecraft:crit").spec().type());

        assertEquals(new ParticleData.Color(new Rgb(7, 8, 9)), kit.brush("gust").spec().data());
        CueKit.Brush tinted = kit.brush("gust").tint(new Rgb(1, 2, 3));
        assertEquals(new ParticleData.Color(new Rgb(1, 2, 3)), tinted.spec().data());
        CueKit.Brush dust = kit.dust(new Rgb(9, 9, 9), 2.0F).tint(new Rgb(4, 5, 6));
        assertEquals(new ParticleData.Dust(new Rgb(4, 5, 6), 2.0F), dust.spec().data());

        ParticleData.Block crack = assertInstanceOf(ParticleData.Block.class, kit.block(Id.minecraft("sand")).spec().data());
        assertEquals(Id.minecraft("sand"), crack.state().type());
    }

    @Test
    void timingHelpers() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 6, 13, false, FxArgs.EMPTY);

        assertTrue(kit.at(6));
        assertTrue(kit.every(3));
        assertTrue(kit.during(4, 6));
        assertEquals(0.5D, kit.progress(), 1.0E-9D);
        kit.sound("agility.roll", 1.0D, 1.0D);
        assertEquals(Id.adapt("agility.roll"), sink.sounds.get(0));
    }

    @Test
    void laidSpritesCarryTheirFacingAndFallbacksStayAtRest() {
        Recorder sink = new Recorder();
        CueKit kit = kit(sink, 0, 1, false, FxArgs.EMPTY);
        CueKit.Brush sprite = kit.brush("adapt:gust", "minecraft:cloud");
        CueKit.Brush fallback = kit.brush("adapt:missing", "minecraft:cloud");
        Vec3 at = new Vec3(1.0D, 2.0D, 3.0D);

        kit.lay(sprite, at, new Vec3(0.0D, 4.0D, 0.0D));
        kit.streak(sprite, at, new Vec3(3.0D, 0.0D, 0.0D));
        kit.lay(fallback, at, Vec3.UP);
        kit.streak(fallback, at, new Vec3(3.0D, 0.0D, 0.0D));

        assertEquals(Vec3.UP, sink.drawn.get(0).velocity());
        assertEquals(new Vec3(1.0D, 0.0D, 0.0D), sink.drawn.get(1).velocity());
        assertEquals(Vec3.ZERO, sink.drawn.get(2).velocity());
        assertEquals(Vec3.ZERO, sink.drawn.get(3).velocity());
        assertEquals(at, sink.drawn.get(3).at());
    }
}
