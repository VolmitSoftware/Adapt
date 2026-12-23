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

/** The cues of Chronos leading Crafting, drawn headless. */
class ChronosCraftPairCuesTest {
    private static final Vec3 HAND = new Vec3(10.5D, 65.0D, 11.0D);

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void heirloomGlintsBrassAndShowsOneMarkPerStage() {
        Recorder start = new Recorder();
        ChronosCraftPairCues.heirloom(kit(start, HAND, 0, ChronosCraftPairCues.HEIRLOOM_TICKS, 3,
            FxArgs.builder().number("stage", 4D).build()));
        assertTrue(start.played("minecraft:block.amethyst_block.resonate"));
        assertEquals(1, start.meshes.size());
        assertTrue(frame().stream().allMatch((Vertex v) -> v.rgb() == SkillMaterial.CHRONOS_BRASS.packed()));

        Recorder marks = new Recorder();
        ChronosCraftPairCues.heirloom(kit(marks, HAND, 6, ChronosCraftPairCues.HEIRLOOM_TICKS, 3,
            FxArgs.builder().number("stage", 4D).build()));
        assertEquals(5, marks.meshes.size());
        assertTrue(marks.of("minecraft:dust").isEmpty());

        WorldMeshes.clear();
        Recorder gone = new Recorder();
        ChronosCraftPairCues.heirloom(kit(gone, HAND, 27, ChronosCraftPairCues.HEIRLOOM_TICKS, 3,
            FxArgs.builder().number("stage", 4D).build()));
        assertEquals(1, gone.meshes.size());
        assertTrue(frame().isEmpty());
    }

    @Test
    void aSavedHeirloomRunsSandBackIntoThePiece() {
        Recorder sink = new Recorder();
        ChronosCraftPairCues.heirloom(kit(sink, HAND, 3, ChronosCraftPairCues.HEIRLOOM_TICKS, 3,
            FxArgs.builder().number("stage", 0D).flag("save", true).build()));
        assertFalse(sink.of(ChronosArt.SAND).isEmpty());
    }

    @Test
    void unlostMotesCloseOnTheHand() {
        Recorder early = new Recorder();
        ChronosCraftPairCues.unlost(kit(early, HAND, 0, ChronosCraftPairCues.UNLOST_TICKS, 3,
            FxArgs.builder().number("radius", 0.6D).build()));
        Recorder late = new Recorder();
        ChronosCraftPairCues.unlost(kit(late, HAND, 8, ChronosCraftPairCues.UNLOST_TICKS, 3,
            FxArgs.builder().number("radius", 0.6D).build()));
        assertTrue(early.played("minecraft:block.respawn_anchor.charge"));
        double far = early.of("minecraft:dust").stream().mapToDouble((ChronosRowCuesTest.Particle p) -> p.at().distance(HAND)).max().orElse(0D);
        double near = late.of("minecraft:dust").stream().mapToDouble((ChronosRowCuesTest.Particle p) -> p.at().distance(HAND)).max().orElse(9D);
        assertTrue(near < far, near + " < " + far);
    }

    @Test
    void borrowedMakingsRingIsCrackedUntilTheDebtClears() {
        Recorder owed = new Recorder();
        ChronosCraftPairCues.borrowedMakings(kit(owed, HAND, 0, ChronosCraftPairCues.BORROWED_TICKS, 3,
            FxArgs.builder().number("share", 0.5D).flag("cleared", false).build()));
        assertTrue(owed.played("minecraft:block.amethyst_block.hit"));
        assertEquals(5, owed.meshes.size());

        WorldMeshes.clear();
        Recorder cleared = new Recorder();
        ChronosCraftPairCues.borrowedMakings(kit(cleared, HAND, 0, ChronosCraftPairCues.BORROWED_TICKS, 3,
            FxArgs.builder().number("share", 1D).flag("cleared", true).build()));
        assertTrue(cleared.played("minecraft:block.amethyst_block.chime"));
        assertEquals(1, cleared.meshes.size());
    }
}
