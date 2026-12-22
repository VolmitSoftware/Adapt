package art.arcane.adapt.mod.fidelity.viewer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayerBookTest {
    private static final UUID GOLEM = new UUID(0L, 10L);
    private static final int GOLEM_ID = 42;
    private static final Id FILIGREE = Id.adapt("golemancy/filigree");
    private static final UUID OWNER = new UUID(0L, 1L);
    private static final UUID NEAR = new UUID(0L, 2L);
    private static final UUID LATE = new UUID(0L, 3L);
    private static final LayerLook LOOK = LayerLook.inset(LayerLook.Anchor.CHEST, Id.adapt("fx/golem_filigree"),
            0xFFFFFFFF);

    @Test
    void aPublicLayerReachesEveryNearViewerTheSourceIsNotHiddenFrom() {
        LayerBook book = new LayerBook();

        List<LayerBook.Send> sends = book.show(GOLEM, frame(0), Set.of(), 0L,
                List.of(seen(OWNER), new LayerBook.Viewer(NEAR, true)));

        assertEquals(List.of(new LayerBook.Send(OWNER, frame(0))), sends);
    }

    @Test
    void aPrivateLayerReachesOnlyItsViewers() {
        LayerBook book = new LayerBook();

        List<LayerBook.Send> sends = book.show(GOLEM, frame(0), Set.of(OWNER), 0L, List.of(seen(OWNER), seen(NEAR)));

        assertEquals(List.of(new LayerBook.Send(OWNER, frame(0))), sends);
    }

    @Test
    void aPrivateLayerNobodyCanDrawIsNotKept() {
        LayerBook book = new LayerBook();

        assertEquals(List.of(), book.show(GOLEM, frame(0), Set.of(OWNER), 0L, List.of(seen(NEAR))));
        assertFalse(book.showing(GOLEM, FILIGREE, 0L));
    }

    @Test
    void aViewerWhoArrivesLaterGetsTheLayerWithTheTicksThatRemain() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(100), Set.of(), 0L, List.of(seen(OWNER)));

        List<LayerBook.Send> sends = book.refresh(GOLEM, true, 40L, List.of(seen(OWNER), seen(LATE)));

        assertEquals(List.of(new LayerBook.Send(LATE, frame(60))), sends);
    }

    @Test
    void aLayerUntilHiddenStaysUntilHiddenForLateViewers() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(), 0L, List.of());

        assertEquals(List.of(new LayerBook.Send(LATE, frame(0))), book.refresh(GOLEM, true, 200L, List.of(seen(LATE))));
    }

    @Test
    void aViewerWhoLeavesIsClearedAndGetsTheLayerAgainOnReturn() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(), 0L, List.of(seen(NEAR)));

        assertEquals(List.of(new LayerBook.Send(NEAR, clear())), book.refresh(GOLEM, true, 40L, List.of()));
        assertEquals(List.of(new LayerBook.Send(NEAR, frame(0))), book.refresh(GOLEM, true, 80L, List.of(seen(NEAR))));
    }

    @Test
    void aViewerTheSourceTurnsHiddenFromIsCleared() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(), 0L, List.of(seen(NEAR)));

        assertEquals(List.of(new LayerBook.Send(NEAR, clear())),
                book.refresh(GOLEM, true, 40L, List.of(new LayerBook.Viewer(NEAR, true))));
    }

    @Test
    void hidingReachesOnlyTheViewersThatHadTheLayer() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(OWNER), 0L, List.of(seen(OWNER), seen(NEAR)));

        assertEquals(List.of(new LayerBook.Send(OWNER, clear())), book.hide(GOLEM, FILIGREE));
        assertFalse(book.showing(GOLEM, FILIGREE, 0L));
        assertEquals(List.of(), book.hide(GOLEM, FILIGREE));
    }

    @Test
    void showingAgainPrivatelyTakesTheLayerFromEarlierPublicViewers() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(), 0L, List.of(seen(OWNER), seen(NEAR)));

        List<LayerBook.Send> sends = book.show(GOLEM, frame(0), Set.of(OWNER), 10L, List.of(seen(OWNER), seen(NEAR)));

        assertEquals(List.of(new LayerBook.Send(OWNER, frame(0)), new LayerBook.Send(NEAR, clear())), sends);
    }

    @Test
    void aDeadSourceEndsItsLayersForEveryoneWhoHadThem() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(), 0L, List.of(seen(OWNER), seen(NEAR)));

        assertEquals(List.of(new LayerBook.Send(OWNER, clear()), new LayerBook.Send(NEAR, clear())),
                book.refresh(GOLEM, false, 40L, List.of()));
        assertFalse(book.showing(GOLEM, FILIGREE, 40L));
        assertFalse(book.holds(GOLEM));
    }

    @Test
    void anExpiredLayerIsDroppedWithoutSendingAnything() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(20), Set.of(), 0L, List.of(seen(OWNER)));

        assertTrue(book.showing(GOLEM, FILIGREE, 19L));
        assertEquals(List.of(), book.refresh(GOLEM, true, 20L, List.of(seen(OWNER), seen(LATE))));
        assertFalse(book.showing(GOLEM, FILIGREE, 20L));
    }

    @Test
    void hidingEveryLayerSendsOneClearPerViewer() {
        LayerBook book = new LayerBook();
        book.show(GOLEM, frame(0), Set.of(), 0L, List.of(seen(OWNER)));
        book.show(GOLEM, new FxFrame.Layer(GOLEM_ID, Id.adapt("golemancy/cores"), 0, FxFrame.NO_COLOR, null, 0, LOOK),
                Set.of(), 0L, List.of(seen(OWNER)));

        assertEquals(List.of(new LayerBook.Send(OWNER, new FxFrame.LayerClear(GOLEM_ID, null))), book.hideAll(GOLEM));
        assertFalse(book.holds(GOLEM));
    }

    private static LayerBook.Viewer seen(UUID id) {
        return new LayerBook.Viewer(id, false);
    }

    private static FxFrame.Layer frame(int ticks) {
        return new FxFrame.Layer(GOLEM_ID, FILIGREE, 0, FxFrame.NO_COLOR, null, ticks, LOOK);
    }

    private static FxFrame.LayerClear clear() {
        return new FxFrame.LayerClear(GOLEM_ID, FILIGREE);
    }
}
