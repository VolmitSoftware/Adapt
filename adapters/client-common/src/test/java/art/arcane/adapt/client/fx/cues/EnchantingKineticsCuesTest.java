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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Enchanting leading Kinetics cues: Weighted Books, Gravity Well and Joust. */
class EnchantingKineticsCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64.0D, 10.5D);
    private static final Id SKILL = Id.adapt("enchanting");

    private static final class Recorder implements CueKit.Sink {
        private final List<ParticleSpec> particles = new ArrayList<>();
        private final List<Id> sounds = new ArrayList<>();
        private int meshes;

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles.add(spec);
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
            return Vec3.ZERO;
        }

        @Override
        public Vec3 look(int entityId) {
            return new Vec3(0.0D, 0.0D, 1.0D);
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
        public CueKit.Camera camera() {
            return null;
        }

        @Override
        public CueKit.Fluid fluid(int x, int y, int z) {
            return null;
        }

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes++;
            WorldMeshes.show(key, mesh);
        }
    }

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static CueKit kit(Recorder sink, int age, int lifetime, FxArgs args) {
        return new CueKit(sink, age, lifetime, true, ANCHOR, args, 7, SKILL, new Random(3));
    }

    @Test
    void maceWeightSinksGlyphsAndSoundsTheAnvil() {
        Recorder start = new Recorder();
        EnchantingPairCuesF.maceWeight(kit(start, 0, EnchantingPairCuesF.WEIGHT_LIFE, FxArgs.builder().build()));
        assertTrue(start.meshes >= 1, "the first glyph draws");
        assertTrue(start.sounds.contains(Id.minecraft("block.anvil.land")));
        Recorder done = new Recorder();
        EnchantingPairCuesF.maceWeight(kit(done, 9, EnchantingPairCuesF.WEIGHT_LIFE, FxArgs.builder().build()));
        assertEquals(0, done.meshes, "all glyphs have sunk");
    }

    @Test
    void gravityWellSpiralsInThenHoldsARingForTheHoldTime() {
        FxArgs args = FxArgs.builder().number("radius", 8.0D).integer("hold", 12).build();
        Recorder pull = new Recorder();
        EnchantingPairCuesF.gravityWell(kit(pull, 2, EnchantingPairCuesF.WELL_LIFE, args));
        assertTrue(pull.meshes >= EnchantingPairCuesF.WELL_GLYPHS, "a glyph each on the spiral");
        Recorder hold = new Recorder();
        EnchantingPairCuesF.gravityWell(kit(hold, 10, EnchantingPairCuesF.WELL_LIFE, args));
        assertEquals(1, hold.meshes, "the ring alone while holding");
        Recorder gone = new Recorder();
        EnchantingPairCuesF.gravityWell(kit(gone, 30, EnchantingPairCuesF.WELL_LIFE, args));
        assertEquals(0, gone.meshes, "released");
    }

    @Test
    void gravityWellSoundsThePullThenTheHold() {
        FxArgs args = FxArgs.builder().number("radius", 8.0D).integer("hold", 12).build();
        Recorder pull = new Recorder();
        EnchantingPairCuesF.gravityWell(kit(pull, 0, EnchantingPairCuesF.WELL_LIFE, args));
        assertTrue(pull.sounds.contains(Id.minecraft("entity.warden.sonic_charge")));
        Recorder hold = new Recorder();
        EnchantingPairCuesF.gravityWell(kit(hold, 4, EnchantingPairCuesF.WELL_LIFE, args));
        assertTrue(hold.sounds.contains(Id.minecraft("block.heavy_core.place")));
    }

    @Test
    void joustStreakDrawsForTheWindowAndFadesAfter() {
        FxArgs args = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).integer("ticks", 20).build();
        Recorder during = new Recorder();
        EnchantingPairCuesF.joust(kit(during, 8, EnchantingPairCuesF.JOUST_LIFE, args));
        assertEquals(2, during.meshes, "a rune streak and its air edge");
        Recorder over = new Recorder();
        EnchantingPairCuesF.joust(kit(over, 30, EnchantingPairCuesF.JOUST_LIFE, args));
        assertEquals(0, over.meshes, "the streak is gone");
    }

    @Test
    void joustHitVoicesOnlyTheAccentedStrikes() {
        FxArgs loud = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).flag("voice", true).build();
        FxArgs quiet = FxArgs.builder().vector("direction", new Vec3(0.0D, 0.0D, 1.0D)).flag("voice", false).build();
        Recorder voiced = new Recorder();
        EnchantingPairCuesF.joustHit(kit(voiced, 0, EnchantingPairCuesF.JOUST_HIT_LIFE, loud));
        Recorder silent = new Recorder();
        EnchantingPairCuesF.joustHit(kit(silent, 0, EnchantingPairCuesF.JOUST_HIT_LIFE, quiet));
        assertTrue(voiced.sounds.contains(Id.minecraft("entity.player.attack.knockback")));
        assertTrue(silent.sounds.isEmpty());
        assertTrue(voiced.meshes >= 1, "the thrust line draws");
    }
}
