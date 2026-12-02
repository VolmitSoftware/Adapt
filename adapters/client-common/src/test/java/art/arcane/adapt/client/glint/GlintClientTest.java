package art.arcane.adapt.client.glint;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlintClientTest {
    @Test
    void aFadeMovesFromItsStartToItsEndOverItsTicks() {
        assertEquals(0.0F, GlintClient.strength(0.0F, 1.0F, 10, 0L));
        assertEquals(0.5F, GlintClient.strength(0.0F, 1.0F, 10, 5L));
        assertEquals(1.0F, GlintClient.strength(0.0F, 1.0F, 10, 30L));
        assertEquals(0.2F, GlintClient.strength(1.0F, 0.2F, 0, 0L));
    }
}
