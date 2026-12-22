package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.Recorder;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.Vertex;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.frame;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.kit;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Chronos and Blocking pair cues, drawn headless. */
class ChronosBlockingCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void aBlockBrightensTheRimInAmethystAndChimesHigherWhenFuller() {
        Recorder low = new Recorder();
        ChronosBlockingPairCues.bankedBlows(kit(low, FEET, 0, ChronosBlockingPairCues.BANKED_BLOWS_TICKS, 3,
                FxArgs.builder().number("fill", 0.1D).build()));
        List<Vertex> glow = frame();
        assertFalse(glow.isEmpty());
        assertTrue(glow.stream().allMatch((Vertex v) -> v.rgb() == SkillMaterial.CHRONOS_AMETHYST.packed()));
        assertTrue(low.played("minecraft:block.amethyst_block.chime"));
        WorldMeshes.clear();

        Recorder full = new Recorder();
        ChronosBlockingPairCues.bankedBlows(kit(full, FEET, 0, ChronosBlockingPairCues.BANKED_BLOWS_TICKS, 3,
                FxArgs.builder().number("fill", 1.0D).build()));
        assertTrue(full.sounds.stream().filter((ChronosRowCuesTest.Sound s) -> s.id().path().equals("block.amethyst_block.chime"))
                .findFirst().orElseThrow().pitch()
                > low.sounds.stream().filter((ChronosRowCuesTest.Sound s) -> s.id().path().equals("block.amethyst_block.chime"))
                .findFirst().orElseThrow().pitch());
    }

    @Test
    void aReleaseThrowsABrassRingOffTheShieldFace() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().flag("release", true).number("fill", 1.0D).build();
        ChronosBlockingPairCues.bankedBlows(kit(sink, FEET, 2, ChronosBlockingPairCues.BANKED_BLOWS_TICKS, 3, args));

        assertFalse(sink.particles.isEmpty());
        assertTrue(frame().stream().allMatch((Vertex v) -> v.rgb() == SkillMaterial.CHRONOS_BRASS.packed()));

        Recorder start = new Recorder();
        ChronosBlockingPairCues.bankedBlows(kit(start, FEET, 0, ChronosBlockingPairCues.BANKED_BLOWS_TICKS, 3, args));
        assertTrue(start.played("minecraft:item.mace.smash_ground"));
    }

    @Test
    void theGlowIsGoneAfterItsSixTicks() {
        Recorder late = new Recorder();
        ChronosBlockingPairCues.bankedBlows(kit(late, FEET, 7, ChronosBlockingPairCues.BANKED_BLOWS_TICKS, 3,
                FxArgs.builder().number("fill", 0.5D).build()));
        assertTrue(late.meshes.isEmpty());
    }

    @Test
    void anAxeDisableOnlyDims() {
        Recorder sink = new Recorder();
        ChronosBlockingPairCues.bankedBlows(kit(sink, FEET, 0, ChronosBlockingPairCues.BANKED_BLOWS_TICKS, 3,
                FxArgs.builder().flag("spent", true).build()));
        assertTrue(sink.meshes.isEmpty());
        assertTrue(sink.played("minecraft:block.amethyst_block.hit"));
    }

    @Test
    void theShadeSwingsAnAmethystArcTowardTheFoeWithAWeakSwingSound() {
        Recorder sink = new Recorder();
        FxArgs args = FxArgs.builder().vector("dir", new Vec3(0.0D, 0.0D, 1.0D)).build();
        ChronosBlockingPairCues.standingShade(kit(sink, FEET, 0, ChronosBlockingPairCues.STANDING_SHADE_TICKS, 3, args));

        assertFalse(frame().isEmpty());
        assertTrue(sink.played("minecraft:entity.player.attack.weak"));
        assertTrue(sink.played("minecraft:block.amethyst_block.hit"));
        assertTrue(frame().stream().allMatch((Vertex v) -> v.rgb() == SkillMaterial.CHRONOS_AMETHYST.packed()));
    }

    @Test
    void theBubbleReleaseRingsASoftShieldKnockAndTheCaughtShotDrawsACrest() {
        Recorder release = new Recorder();
        ChronosStateCues.shieldBubble(kit(release, FEET, 0, 1, 3, FxArgs.builder().flag("release", true).build()));
        assertTrue(release.played("minecraft:item.shield.block"));

        Recorder caught = new Recorder();
        ChronosStateCues.shieldBubble(kit(caught, FEET, 0, 1, 3, FxArgs.builder().number("radius", 0.3D).build()));
        assertTrue(caught.particles.size() >= 5);
    }
}
