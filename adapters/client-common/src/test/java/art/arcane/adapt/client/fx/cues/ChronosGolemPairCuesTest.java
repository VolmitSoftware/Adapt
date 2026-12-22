package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.Recorder;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.Vertex;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.frame;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.kit;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The cues of Chronos leading Golemancy, drawn headless. */
class ChronosGolemPairCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    private static FxArgs guard() {
        return FxArgs.builder().number("height", 1.95D).number("width", 0.6D).integer("ticks", 30).build();
    }

    @Test
    void clockworkGuardLaysABrassFaceOverTheHeadAndStrikesOnceQuietly() {
        Recorder start = new Recorder();
        ChronosGolemPairCues.clockworkGuard(kit(start, FEET, 0, 30, 3, guard()));
        assertTrue(start.sounds.stream().anyMatch((ChronosRowCuesTest.Sound s) ->
            s.id().toString().equals("minecraft:block.anvil.land") && s.volume() <= 0.15F && s.pitch() >= 1.79F));
        Recorder held = new Recorder();
        ChronosGolemPairCues.clockworkGuard(kit(held, FEET, 10, 30, 3, guard()));
        assertFalse(held.played("minecraft:block.anvil.land"));
        assertFalse(frame().isEmpty());
    }

    @Test
    void clockworkGuardFadesInAndOutSmoothly() {
        Recorder first = new Recorder();
        ChronosGolemPairCues.clockworkGuard(kit(first, FEET, 0, 30, 3, guard()));
        long early = frame().stream().mapToLong(Vertex::alpha).sum();
        WorldMeshes.clear();
        Recorder middle = new Recorder();
        ChronosGolemPairCues.clockworkGuard(kit(middle, FEET, 12, 30, 3, guard()));
        long full = frame().stream().mapToLong(Vertex::alpha).sum();
        assertTrue(early < full, "early " + early + " full " + full);
    }

    @Test
    void theStandingHourglassHangsOverTheSpotInTheFrameColour() {
        FxArgs args = FxArgs.builder().number("height", 2.7D).number("width", 1.4D).integer("ticks", 1200)
            .integer("tint", SkillMaterial.GOLEMANCY_COPPER.packed()).build();
        Recorder sink = new Recorder();
        ChronosGolemPairCues.golemHourglass(kit(sink, FEET, 0, 1200, 3, args));
        assertTrue(sink.played("minecraft:block.bell.resonate"));
        assertFalse(sink.meshes.isEmpty());
        assertTrue(frame().stream().anyMatch((Vertex v) -> v.at().y() > 0.5D * 2.7D - 1.0D));
        Recorder later = new Recorder();
        ChronosGolemPairCues.golemHourglass(kit(later, FEET, 30, 1200, 3, args));
        assertFalse(later.played("minecraft:block.bell.resonate"));
    }

    @Test
    void theRevivalRisesFromTheFeetAndRingsAtTheEnd() {
        FxArgs args = FxArgs.builder().number("height", 2.7D).number("width", 1.4D).integer("ticks", 30)
            .integer("tint", SkillMaterial.GOLEMANCY_IRON.packed()).build();
        Recorder start = new Recorder();
        ChronosGolemPairCues.golemRevive(kit(start, FEET, 0, 30, 3, args));
        assertTrue(start.played("minecraft:entity.iron_golem.repair"));
        Recorder late = new Recorder();
        ChronosGolemPairCues.golemRevive(kit(late, FEET, 24, 30, 3, args));
        assertTrue(late.played("minecraft:block.bell.use"));
        double low = start.of("minecraft:dust").stream().mapToDouble((ChronosRowCuesTest.Particle p) -> p.at().y()).max().orElse(0D);
        double high = late.of("minecraft:dust").stream().mapToDouble((ChronosRowCuesTest.Particle p) -> p.at().y()).max().orElse(0D);
        assertTrue(high > low, "low " + low + " high " + high);
        assertEquals(30, ChronosGolemPairCues.REVIVE_TICKS);
    }
}
