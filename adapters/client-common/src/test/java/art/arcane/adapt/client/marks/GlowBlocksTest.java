package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlowBlocksTest {
    private static FxFrame.Mark mark(FxFrame.Mark.Kind kind, Vec3 a, Vec3 b, String state) {
        return new FxFrame.Mark("c", "k", kind, a, b, FxFrame.NO_ENTITY, state, 0x5AE6EB, 1.0F, 2.0F, false, true, 0);
    }

    @Test
    void anOreBoxIsOneGlowingCellInTheMarkColour() {
        GlowBlocks.Spec spec = GlowBlocks.spec(mark(FxFrame.Mark.Kind.BOX, new Vec3(3, -63, 4), new Vec3(1, 1, 1), ""));

        assertEquals(new GlowBlocks.Spec(3, -63, 4, 1, 1, 1, 0x5AE6EB, ""), spec);
        assertTrue(GlowBlocks.unitCell(spec));
    }

    @Test
    void aGhostSnapsToItsCellAndKeepsItsBlock() {
        GlowBlocks.Spec spec = GlowBlocks.spec(mark(FxFrame.Mark.Kind.GHOST, new Vec3(3.4, 70.2, -1.5), Vec3.ZERO,
                "minecraft:oak_stairs[facing=north,half=top]"));

        assertEquals(new GlowBlocks.Spec(3, 70, -2, 1, 1, 1, 0x5AE6EB, "minecraft:oak_stairs[facing=north,half=top]"), spec);
    }

    @Test
    void aBoxNamingABlockIsThatBlockWithNoOutline() {
        GlowBlocks.Spec spec = GlowBlocks.spec(mark(FxFrame.Mark.Kind.BOX, new Vec3(0.4, 64.02, 0.6),
                new Vec3(0.1, 0.03, 0.1), "minecraft:nether_wart_block"));

        assertEquals(new GlowBlocks.Spec(0.4, 64.02, 0.6, 0.1, 0.03, 0.1, MarkClient.NO_OUTLINE, "minecraft:nether_wart_block"), spec);
    }

    @Test
    void flatAndOffsetBoxesAreNotCellsAndLinesAreNotGlowBlocks() {
        assertFalse(GlowBlocks.unitCell(GlowBlocks.spec(mark(FxFrame.Mark.Kind.BOX, new Vec3(0.3, 64, 0.3), new Vec3(0.4, 0.01, 0.4), ""))));
        assertNull(GlowBlocks.spec(mark(FxFrame.Mark.Kind.BOX, new Vec3(0, 64, 0), new Vec3(1, 0, 1), "")));
        assertNull(GlowBlocks.spec(mark(FxFrame.Mark.Kind.LINE, new Vec3(0, 64, 0), new Vec3(5, 64, 0), "")));
        assertNull(GlowBlocks.spec(mark(FxFrame.Mark.Kind.ENTITY, Vec3.ZERO, Vec3.ZERO, "")));
    }

    @Test
    void stateTextSplitsIntoIdAndProperties() {
        assertArrayEquals(new String[]{"minecraft:oak_stairs", "facing=north", "half=top"},
                GlowBlocks.parts("minecraft:oak_stairs[facing=north,half=top]"));
        assertArrayEquals(new String[]{"minecraft:diamond_ore"}, GlowBlocks.parts("minecraft:diamond_ore"));
    }

    @Test
    void aGlowEasesInHoldsAndEasesOut() {
        assertEquals(0.0F, GlowBlocks.strength(0L, -1L), 1.0E-6F);
        assertEquals(0.5F, GlowBlocks.strength(GlowBlocks.EASE_IN_TICKS * 25L, -1L), 1.0E-6F);
        assertEquals(1.0F, GlowBlocks.strength(5_000L, -1L), 1.0E-6F);
        assertEquals(1.0F, GlowBlocks.strength(5_000L, 0L), 1.0E-6F);
        assertEquals(0.5F, GlowBlocks.strength(5_000L, GlowBlocks.EASE_OUT_TICKS * 25L), 1.0E-6F);
        assertEquals(0.0F, GlowBlocks.strength(5_000L, GlowBlocks.EASE_OUT_TICKS * 50L), 1.0E-6F);
        float before = 0.0F;
        for (long millis = 0L; millis <= GlowBlocks.EASE_IN_TICKS * 50L; millis += 10L) {
            float now = GlowBlocks.strength(millis, -1L);
            assertTrue(now >= before);
            before = now;
        }
    }

    @Test
    void aDimGlowKeepsItsHueAndNeverReadsAsNoOutline() {
        assertEquals(0x5AE6EB, GlowBlocks.glow(0x5AE6EB, 1.0F));
        assertEquals(0, GlowBlocks.glow(0x000000, 0.0F));
        assertEquals((64 << 16) | (32 << 8) | 16, GlowBlocks.glow((255 << 16) | (128 << 8) | 64, 0.0F));
        assertTrue(GlowBlocks.glow(0xFFFFFF, 0.0F) != MarkClient.NO_OUTLINE);
    }
}
