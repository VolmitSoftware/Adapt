package art.arcane.adapt.client.ui.kit;

import art.arcane.adapt.client.ui.FakeResources;
import art.arcane.adapt.client.ui.UiSpriteCache;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HallmarkTest {
    private static final String SPRITE = "adapt:textures/gui/mark/masterwork.png";
    private static final String NAME = "§r§l§c⚔ Blade Master§r §6⚜§r";
    private static final String LEVELLED = NAME + " §n§f12§r";

    private static KitDraw draw() {
        return new KitDraw().withSprites(new UiSpriteCache(new FakeResources().put(SPRITE,
                FakeResources.png(Hallmark.SIZE, Hallmark.SIZE))));
    }

    @Test
    void serverTextWithTheEmblemDrawsTheSpriteInsteadOfTheGlyph() {
        KitDraw draw = draw();
        Hallmark.text(draw, LEVELLED, 10, 20, 0xFFFFFFFF, false, 0xFFFFAA00);
        List<String> calls = draw.calls();
        int nameWidth = draw.textWidth("§r§l§c⚔ Blade Master");
        int spriteX = 10 + nameWidth + Hallmark.GAP;
        assertEquals(List.of("text 10,20 §r§l§c⚔ Blade Master",
                "blit " + SPRITE + " " + spriteX + ",20 " + Hallmark.SIZE + "x" + Hallmark.SIZE,
                "text " + (spriteX + Hallmark.SIZE + Hallmark.GAP) + ",20 §r§n§f12§r"), calls);
        assertTrue(calls.stream().noneMatch((String call) -> call.contains("⚜")), calls.toString());
    }

    @Test
    void theWidthCountsTheSpriteAndItsGapsNotTheGlyph() {
        KitDraw draw = draw();
        int name = draw.textWidth("§r§l§c⚔ Blade Master");
        assertEquals(name + Hallmark.GAP + Hallmark.SIZE, Hallmark.width(draw, NAME));
        assertEquals(name + Hallmark.GAP * 2 + Hallmark.SIZE + draw.textWidth("§r§n§f12§r"), Hallmark.width(draw, LEVELLED));
        assertEquals(draw.textWidth("Plain"), Hallmark.width(draw, "Plain"));
    }

    @Test
    void onlyTextWithTheEmblemIsHallmarked() {
        assertTrue(Hallmark.in(NAME));
        assertFalse(Hallmark.in("§6Masterworked"));
        assertFalse(Hallmark.in(null));
    }

    @Test
    void aLongNameIsCutBeforeTheEmblemSoTheEmblemStays() {
        KitDraw draw = draw();
        int room = Hallmark.width(draw, LEVELLED) - 20;
        String fitted = Hallmark.fit(draw, LEVELLED, room);
        assertTrue(Hallmark.in(fitted), fitted);
        assertTrue(Hallmark.width(draw, fitted) <= room, fitted);
        assertTrue(fitted.endsWith("12§r"), fitted);
        assertEquals(LEVELLED, Hallmark.fit(draw, LEVELLED, Hallmark.width(draw, LEVELLED)));
    }

    @Test
    void theSpriteShipsWithTheClientAtItsDrawnSize() throws IOException {
        try (InputStream in = HallmarkTest.class.getResourceAsStream("/assets/adapt/textures/gui/mark/masterwork.png")) {
            assertNotNull(in, "mark/masterwork.png");
            byte[] header = in.readNBytes(24);
            assertEquals(Hallmark.SIZE, readInt(header, 16));
            assertEquals(Hallmark.SIZE, readInt(header, 20));
        }
    }

    private static int readInt(byte[] bytes, int at) {
        return (bytes[at] & 0xFF) << 24 | (bytes[at + 1] & 0xFF) << 16 | (bytes[at + 2] & 0xFF) << 8 | bytes[at + 3] & 0xFF;
    }
}
