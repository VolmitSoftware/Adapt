package art.arcane.adapt.client.marks;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class MarkStoreTest {
    @Test
    void aMarkExpiresAfterItsDurationAndAZeroDurationStays() {
        MarkStore store = new MarkStore();
        store.apply(mark("ore", "a", 20), 1_000L);
        store.apply(mark("ore", "b", 0), 1_000L);

        assertEquals(2, store.visible(1_999L).size());
        List<ClientMark> later = store.visible(2_000L);
        assertEquals(1, later.size());
        assertEquals("b", later.get(0).frame().key());
    }

    @Test
    void aKeyInUseIsReplacedAndAnEmptyKeyClearsTheChannel() {
        MarkStore store = new MarkStore();
        store.apply(mark("ore", "a", 0), 0L);
        store.apply(mark("ore", "a", 0), 0L);
        store.apply(mark("ore", "b", 0), 0L);
        store.apply(mark("trap", "a", 0), 0L);

        assertEquals(3, store.size());
        store.clear("ore", "");
        List<ClientMark> left = store.visible(0L);
        assertEquals(1, left.size());
        assertEquals("trap", left.get(0).frame().channel());
    }

    @Test
    void theOldestMarkGoesPastTheLimit() {
        MarkStore store = new MarkStore();
        for (int index = 0; index <= MarkStore.LIMIT; index++) {
            store.apply(mark("ore", Integer.toString(index), 0), 0L);
        }

        assertEquals(MarkStore.LIMIT, store.size());
        assertEquals("1", store.visible(0L).get(0).frame().key());
    }

    @Test
    void boundsAndColourComeFromTheFrame() {
        ClientMark box = new ClientMark(new FxFrame.Mark("c", "k", FxFrame.Mark.Kind.BOX, new Vec3(1, 2, 3),
                new Vec3(2, 2, 2), FxFrame.NO_ENTITY, "", 0x336699, 0.5F, 2.0F, true, false, 0), Long.MAX_VALUE);

        assertArrayEquals(new double[]{1.0D, 2.0D, 3.0D, 3.0D, 4.0D, 5.0D}, box.bounds());
        assertEquals(0x80336699, box.argb());
    }

    private static FxFrame.Mark mark(String channel, String key, int ticks) {
        return new FxFrame.Mark(channel, key, FxFrame.Mark.Kind.GHOST, Vec3.ZERO, Vec3.ZERO, FxFrame.NO_ENTITY,
                "minecraft:stone", 0xFFFFFF, 1.0F, 2.0F, false, true, ticks);
    }

    @Test
    void everyEntityMarkOutlinesItsEntityInTheMarkColour() {
        MarkStore store = new MarkStore();
        store.apply(new FxFrame.Mark("adapt:glow", "a", FxFrame.Mark.Kind.ENTITY, Vec3.ZERO, Vec3.ZERO, 7, "", 0xFF1E3C,
                1.0F, 2.0F, false, true, 0), 0L);
        store.apply(new FxFrame.Mark("adapt:glow", "b", FxFrame.Mark.Kind.ENTITY, Vec3.ZERO, Vec3.ZERO, 8, "", 0x00FF00,
                1.0F, 2.0F, false, false, 0), 0L);

        assertEquals(0xFF1E3C, store.outline(7, 0L, -1));
        assertEquals(0x00FF00, store.outline(8, 0L, -1));
        assertEquals(-1, store.outline(9, 0L, -1));
    }
}
