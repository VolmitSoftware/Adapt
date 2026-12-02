package art.arcane.adapt.client.layer;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayerStoreTest {
    private static final Id MARK = Id.adapt("stealth/death_mark");
    private static final Id PLATES = Id.adapt("stealth/ghost_plates");

    @Test
    void layersShowUntilTheyExpireOrAreHidden() {
        LayerStore store = new LayerStore();
        store.apply(new FxFrame.Layer(5, MARK, 3, 0xFF0000, null, 10, LayerLook.NONE), 0L);
        store.apply(new FxFrame.Layer(5, PLATES, 0, FxFrame.NO_COLOR, Id.minecraft("bone"), 0, LayerLook.NONE), 0L);

        assertEquals(List.of(MARK, PLATES), store.of(5, 0L).stream().map(ClientLayer::layer).toList());
        assertEquals(List.of(PLATES), store.of(5, 500L).stream().map(ClientLayer::layer).toList());

        store.clear(5, null);
        assertTrue(store.of(5, 500L).isEmpty());
        assertFalse(store.any());
    }

    @Test
    void aShownLayerReplacesItsEarlierValue() {
        LayerStore store = new LayerStore();
        store.apply(new FxFrame.Layer(9, MARK, 1, FxFrame.NO_COLOR, null, 0, LayerLook.NONE), 0L);
        store.apply(new FxFrame.Layer(9, MARK, 4, FxFrame.NO_COLOR, null, 0, LayerLook.NONE), 0L);

        List<ClientLayer> layers = store.of(9, 0L);
        assertEquals(1, layers.size());
        assertEquals(4, layers.get(0).value());
    }
}
