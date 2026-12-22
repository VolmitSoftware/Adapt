package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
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

/** The protected rewind and escape trails keep their colour when the Chronos palette moves to brass. */
class ChronosShadeTintTest {
    private static final Rgb SHADE = Rgb.of(0x42ADAA);

    private static final class Recorder implements CueKit.Sink {
        private final List<ParticleSpec> drawn = new ArrayList<>();

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            drawn.add(spec);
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
            return new Vec3(0.3D, 0.0D, 0.0D);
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
        public ParticleSpec tinted(Id skill, ParticleSpec spec) {
            return new ParticleSpec(spec.type(), new ParticleData.Color(SkillMaterial.CHRONOS_BRASS));
        }

        private List<ParticleSpec> of(String type) {
            return drawn.stream().filter((ParticleSpec spec) -> spec.type().equals(Id.parseAdapt(type))).toList();
        }
    }

    private static CueKit kit(Recorder sink, int age, FxArgs args) {
        return new CueKit(sink, age, 10, true, new Vec3(0, 64, 0), args, 7, Id.adapt("chronos"), new Random(5));
    }

    @Test
    void theRewindTrailKeepsItsColour() {
        Recorder sink = new Recorder();
        FxArgs path = FxArgs.builder().number("dx", 6.0D).number("dy", 0.0D).number("dz", 0.0D).build();
        for (int age = 0; age < 10; age++) {
            ChronosStateCues.rewindTrail(kit(sink, age, path));
        }

        assertShade(sink.of("adapt:chrono_hand"));
    }

    @Test
    void theEscapeHourTrailKeepsItsColour() {
        Recorder sink = new Recorder();
        for (int age = 0; age < 10; age++) {
            ChronosStateCues.escapeHourTrail(kit(sink, age, FxArgs.EMPTY));
        }

        assertShade(sink.of("adapt:chrono_sweep"));
    }

    private static void assertShade(List<ParticleSpec> streaks) {
        assertFalse(streaks.isEmpty());
        for (ParticleSpec streak : streaks) {
            assertEquals(new ParticleData.Color(SHADE), streak.data());
        }
    }
}
