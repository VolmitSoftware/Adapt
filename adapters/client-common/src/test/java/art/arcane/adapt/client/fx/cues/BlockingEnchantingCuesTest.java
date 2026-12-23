package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

class BlockingEnchantingCuesTest {
    private static final Vec3 ANCHOR = new Vec3(10.5D, 64D, 10.5D);

    private static final class Recorder implements CueKit.Sink {
        private final Map<Integer, Integer> meshes = new HashMap<>();
        private final Map<Integer, Integer> strongest = new HashMap<>();
        private final Map<Integer, List<Vec3>> points = new HashMap<>();
        private final List<Id> sounds = new ArrayList<>();
        private final List<Integer> soundTicks = new ArrayList<>();
        private int particles;
        private int age;

        @Override
        public void mesh(Object key, WorldMeshes.Mesh mesh) {
            meshes.merge(age, 1, Integer::sum);
            WorldMeshes.clear();
            WorldMeshes.show(key, mesh);
            for (WorldMeshes.Batch batch : WorldMeshes.frame(0.0D, 0.0D, 0.0D, 1.0F)) {
                for (int color : batch.colors()) {
                    strongest.merge(age, color >>> 24, Math::max);
                }
            }
            WorldMeshes.clear();
        }

        @Override
        public void play(Object key, int ticks, IntFunction<WorldMeshes.Mesh> frames) {
        }

        @Override
        public void particle(ParticleSpec spec, boolean forced, double x, double y, double z, double vx, double vy, double vz) {
            particles++;
            points.computeIfAbsent(age, (Integer ignored) -> new ArrayList<>()).add(new Vec3(x, y, z));
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            sounds.add(sound);
            soundTicks.add(age);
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
        public boolean self(UUID entity) {
            return false;
        }
    }

    private static Recorder play(CueSet.Drawing drawing, int lifetime, FxArgs args) {
        Recorder sink = new Recorder();
        for (int age = 0; age < lifetime; age++) {
            sink.age = age;
            drawing.draw(new CueKit(sink, age, lifetime, false, ANCHOR, args, -1, Id.adapt("blocking"), new Random(5)));
        }
        return sink;
    }

    @Test
    void arcaneAegisSwirlsGlyphsIntoTheShieldWithTheTableAndTheBlockTogether() {
        Recorder sink = play(BlockingEnchantingCues::arcaneAegis, BlockingEnchantingCues.AEGIS_TICKS, FxArgs.builder()
                .vector("dir", new Vec3(0D, 0D, 1D)).number("stopped", 6D).integer("points", 24).build());

        assertTrue(sink.meshes.getOrDefault(0, 0) >= 6, "glyphs and swirl on the first tick");
        assertTrue(sink.meshes.getOrDefault(BlockingEnchantingCues.AEGIS_TICKS - 2, 0) >= 1);
        assertTrue(sink.particles > 0, "experience motes");
        assertEquals(List.of(Id.minecraft("block.enchantment_table.use"), Id.minecraft("item.shield.block")), sink.sounds);
        assertEquals(List.of(0, 0), sink.soundTicks);
    }

    @Test
    void runicRiposteFliesTheRingTowardTheAttackerAndFlicksFlameAndGust() {
        Recorder plain = play(BlockingEnchantingCues::runicRiposte, BlockingEnchantingCues.RIPOSTE_TICKS, FxArgs.builder()
                .vector("to", new Vec3(0D, 0D, 3D)).build());
        Recorder both = play(BlockingEnchantingCues::runicRiposte, BlockingEnchantingCues.RIPOSTE_TICKS, FxArgs.builder()
                .vector("to", new Vec3(0D, 0D, 3D)).flag("fire", true).flag("gust", true).build());

        assertTrue(plain.meshes.getOrDefault(0, 0) >= 1);
        assertTrue(both.meshes.getOrDefault(7, 0) > plain.meshes.getOrDefault(7, 0), "flame and gust on arrival");
        assertTrue(plain.points.get(5).stream().allMatch((Vec3 p) -> p.z() > ANCHOR.z() + 2D), "glyph burst at the attacker");
        assertEquals(List.of(Id.minecraft("enchant.thorns.hit")), both.sounds);
    }

    @Test
    void unweavingBashDrainsTheGlintAndLeavesARingForTheWindow() {
        Recorder sink = play(BlockingEnchantingCues::unweavingBash, 80, FxArgs.builder().number("height", 1.95D)
                .integer("ticks", 80).flag("cut", true).build());

        assertTrue(sink.meshes.getOrDefault(0, 0) >= 2);
        assertTrue(sink.meshes.getOrDefault(60, 0) >= 1, "ring at the feet while the armor stays dark");
        assertTrue(sink.particles > 0);
        assertEquals(List.of(Id.minecraft("block.beacon.deactivate")), sink.sounds);
    }

    @Test
    void theInkRingOfACutDrinkIsStillSolidHalfwayThroughTheCue() {
        FxArgs plain = FxArgs.builder().number("height", 1.95D).integer("ticks", 80).build();
        Recorder uncut = play(BlockingEnchantingCues::unweavingBash, 80, plain);
        Recorder cut = play(BlockingEnchantingCues::unweavingBash, 80, FxArgs.builder(plain).flag("cut", true).build());

        assertEquals(uncut.meshes.get(7) + 1, cut.meshes.get(7));
        assertEquals(0.9D * 255.0D, cut.strongest.get(7), 1.0D);
        assertEquals(uncut.meshes.get(15), cut.meshes.get(15));
    }

    @Test
    void anUnmadeVexPuffsAndLeavesNoRing() {
        Recorder sink = play(BlockingEnchantingCues::unweavingBash, BlockingEnchantingCues.UNWEAVE_TICKS, FxArgs.builder()
                .number("height", 0.8D).integer("ticks", BlockingEnchantingCues.UNWEAVE_TICKS).flag("unmade", true).build());

        assertTrue(sink.particles >= 6);
        assertFalse(sink.meshes.getOrDefault(BlockingEnchantingCues.UNWEAVE_TICKS - 1, 0) > 0);
    }
}
