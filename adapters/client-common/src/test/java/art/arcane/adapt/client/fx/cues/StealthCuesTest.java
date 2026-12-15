package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.client.fx.CueDefinition;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StealthCuesTest {
    private static final Id SKILL = Id.adapt("stealth");

    private static final class Capture implements CueKit.Sink, CueDefinition.Output {
        final List<Id> sprites = new ArrayList<>();
        final List<Id> sounds = new ArrayList<>();
        final Random random = new Random(42);
        boolean vanilla;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z,
                             double vx, double vy, double vz) {
            assertFalse(forced);
            assertTrue(vy > 0 && vy < 0.03D);
            sprites.add(spec.type());
        }

        @Override
        public void shape(FxShape shape, Vec3 at, Id skill) {
            FxShape.Point point = assertInstanceOf(FxShape.Point.class, shape);
            for (int i = 0; i < point.count(); i++) {
                sprites.add(point.particle().type());
            }
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            assertEquals("minecraft", sound.namespace());
            sounds.add(sound);
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            fail("Unexpected surface in a Stealth cue");
        }

        @Override public boolean known(Id id) { return !vanilla || id.namespace().equals("minecraft"); }
        @Override public double density() { return 3D; }
        @Override public Vec3 motion(int entityId) { return null; }
        @Override public Vec3 look(int entityId) { return null; }
        @Override public Vec3 position(UUID entity) { return null; }
        @Override public boolean firstPersonActor(int entityId, Vec3 anchor) { return false; }

        void play(CueSet.Drawing drawing, int lifetime, FxArgs args) {
            for (int age = 0; age < 160; age++) {
                drawing.draw(new CueKit(this, age, lifetime, true, Vec3.ZERO, args, 2, SKILL, random));
            }
        }

        void data(String name) throws IOException {
            try (var stream = getClass().getResourceAsStream("/assets/adapt/adapt_fx/cues/stealth/" + name + ".json")) {
                assertNotNull(stream, name);
                CueDefinition cue = CueDefinition.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                for (int age = 0; age < 160; age++) {
                    cue.run(age, true, Vec3.ZERO, FxArgs.EMPTY, SKILL, this);
                }
            }
        }
    }

    @Test
    void aDecoyOnlyLeavesThreeRisingWispsEvenAtFullDensity() {
        for (boolean vanilla : List.of(true, false)) {
            Capture out = new Capture();
            out.vanilla = vanilla;
            out.play(StealthCues::dissolve, 4, FxArgs.EMPTY);
            Id expected = vanilla ? Id.minecraft("smoke") : Id.adapt("stealth/smoke");
            assertEquals(List.of(expected, expected, expected), out.sprites);
            assertEquals(1, out.sounds.size());
        }
    }

    @Test
    void smokeDoesNotMultiplyWithRadiusOrOutliveTheCloud() {
        for (double radius : List.of(1D, 3.5D, 40D)) {
            Capture out = new Capture();
            out.play(StealthCues::smokeCloud, 24, FxArgs.builder().number("radius", radius).build());
            assertEquals(10, out.sprites.size());
            assertTrue(out.sprites.stream().allMatch(Id.adapt("stealth/haze")::equals));
            assertTrue(out.sounds.isEmpty());
        }
        Capture lace = new Capture();
        lace.play(StealthCues::smokeCloud, 24, FxArgs.builder().flag("overlay", true).color("tint", Rgb.of(0x405040)).build());
        assertEquals(2, lace.sprites.size());
    }

    @Test
    void aConcealedFieldDoesNotDrawASecondScreenOrAMarker() {
        Capture out = new Capture();
        FxArgs invisible = FxArgs.builder().number("alpha", 0D).build();
        out.play(FieldLookCues::smokeField, 120, invisible);
        out.play(FieldLookCues::stillDome, 120, invisible);
        assertTrue(out.sprites.isEmpty());
        assertTrue(out.sounds.isEmpty());
    }

    @Test
    void quietMovementAndPreloadedGearLeaveNoTrail() throws IOException {
        Capture out = new Capture();
        for (String cue : List.of("ender_orbit", "felt_pips", "coated_drip", "glint_trail", "low_glide",
                "lunge_smear", "rewind_trail")) {
            out.data(cue);
        }
        assertTrue(out.sprites.isEmpty());
        assertTrue(out.sounds.isEmpty());
    }

    @Test
    void theHandsPerformTheAction() throws IOException {
        Capture out = new Capture();
        for (String cue : List.of("decoy_shield", "decoy_counter", "decoy_draw")) {
            out.data(cue);
        }
        assertTrue(out.sprites.isEmpty());
        assertEquals(List.of(Id.minecraft("item.shield.block"), Id.minecraft("entity.player.attack.sweep"),
                Id.minecraft("entity.arrow.shoot")), out.sounds);
    }
}
