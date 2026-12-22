package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.Recorder;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.frame;
import static art.arcane.adapt.client.fx.cues.ChronosRowCuesTest.kit;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Chronos and Enchanting pair cues, drawn headless. */
class ChronosEnchantCuesTest {
    private static final Vec3 FEET = new Vec3(10.5D, 64.0D, 10.5D);

    @AfterEach
    void clear() {
        WorldMeshes.clear();
    }

    @Test
    void borrowedRunesPulsesAnAmberSpriteOverTheItem() {
        Recorder sink = new Recorder();
        ChronosEnchantPairCues.borrowedRunes(kit(sink, FEET, 4, ChronosEnchantPairCues.BORROWED_RUNES_TICKS, 3, FxArgs.EMPTY));

        assertFalse(frame().isEmpty());
    }

    @Test
    void borrowedRunesChimesOnlyOnTheFirstUseAfterTheBottleWasEmpty() {
        Recorder first = new Recorder();
        ChronosEnchantPairCues.borrowedRunes(kit(first, FEET, 0, ChronosEnchantPairCues.BORROWED_RUNES_TICKS, 3,
                FxArgs.builder().flag("first", true).build()));
        Recorder later = new Recorder();
        ChronosEnchantPairCues.borrowedRunes(kit(later, FEET, 0, ChronosEnchantPairCues.BORROWED_RUNES_TICKS, 3, FxArgs.EMPTY));

        assertTrue(first.played("minecraft:block.enchantment_table.use"));
        assertFalse(later.played("minecraft:block.enchantment_table.use"));
    }

    @Test
    void unworkedIronRingsTheAnvilWhenItOpensAndDropsSandWhenAJobIsPaid() {
        Recorder open = new Recorder();
        ChronosEnchantPairCues.unworkedIron(kit(open, FEET, 0, ChronosEnchantPairCues.UNWORKED_IRON_TICKS, 3, FxArgs.EMPTY));
        assertTrue(open.played("minecraft:block.anvil.hit"));
        assertFalse(open.particles.isEmpty());

        Recorder paid = new Recorder();
        ChronosEnchantPairCues.unworkedIron(kit(paid, FEET, 0, ChronosEnchantPairCues.UNWORKED_IRON_TICKS, 3,
                FxArgs.builder().number("levels", 25.0D).build()));
        assertTrue(paid.played("minecraft:block.amethyst_block.chime"));
    }

    @Test
    void unwrittenRunsGlyphsBackwardIntoTheBooksWithTheTableNoteAndABookThump() {
        Recorder start = new Recorder();
        ChronosEnchantPairCues.unwritten(kit(start, FEET, 0, ChronosEnchantPairCues.UNWRITTEN_TICKS, 3, FxArgs.EMPTY));
        assertTrue(start.played("minecraft:block.enchantment_table.use"));
        assertFalse(frame().isEmpty());

        Recorder late = new Recorder();
        ChronosEnchantPairCues.unwritten(kit(late, FEET, 8, ChronosEnchantPairCues.UNWRITTEN_TICKS, 3, FxArgs.EMPTY));
        assertTrue(late.played("minecraft:item.book.put"));
    }
}
