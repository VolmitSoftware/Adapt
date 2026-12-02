package art.arcane.adapt.client.enchant;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EnchantClueClientTest {
    private static final int WIDTH = 376;
    private static final int HEIGHT = 266;
    private static final int LEFT = 100 + EnchantClueClient.ROW_LEFT;
    private static final int TOP = 50 + EnchantClueClient.ROW_TOP;

    @Test
    void mouseOverEachRowFindsThatRow() {
        assertEquals(0, EnchantClueClient.row(WIDTH, HEIGHT, LEFT + 1, TOP + 1));
        assertEquals(1, EnchantClueClient.row(WIDTH, HEIGHT, LEFT + 50, TOP + EnchantClueClient.ROW_HEIGHT));
        assertEquals(2, EnchantClueClient.row(WIDTH, HEIGHT, LEFT + 107, TOP + (3 * EnchantClueClient.ROW_HEIGHT) - 1));
    }

    @Test
    void mouseOutsideTheRowsFindsNone() {
        assertEquals(-1, EnchantClueClient.row(WIDTH, HEIGHT, LEFT - 1, TOP + 1));
        assertEquals(-1, EnchantClueClient.row(WIDTH, HEIGHT, LEFT + 1, TOP + (3 * EnchantClueClient.ROW_HEIGHT)));
    }
}
