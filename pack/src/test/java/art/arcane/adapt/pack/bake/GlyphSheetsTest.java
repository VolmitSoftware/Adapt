package art.arcane.adapt.pack.bake;

import art.arcane.adapt.pack.raster.Raster;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class GlyphSheetsTest {
    private static final String FONT = "assets/adapt/font/ui/x.json";
    private static final String SHEET = "assets/adapt/textures/font/ui/x/sheet_";

    @Test
    void glyphsOfOneCellAndAscentShareAProviderAndKeepTheirPixels() {
        Raster first = dot(3, 2, 0x01112233);
        Raster second = dot(3, 2, 0x80445566);
        Raster third = dot(3, 2, 0xFF778899);
        TreeMap<String, byte[]> files = font(glyph(0, 2, 2), glyph(1, 2, 2), glyph(2, 2, 1), glyph(3, 2, 2));
        files.put(texture(0), first.png());
        files.put(texture(1), second.png());
        files.put(texture(2), second.png());
        files.put(texture(3), third.png());

        GlyphSheets.share(files, List.of("ui/x", "ui/missing"), 1);

        assertEquals(Set.of(FONT, SHEET + "0.png", SHEET + "1.png"), files.keySet());
        JsonArray providers = providers(files);
        assertEquals(List.of("\ue002"), rows(providers.get(0).getAsJsonObject()));
        assertEquals(List.of("\ue000\ue001\ue003"), rows(providers.get(1).getAsJsonObject()));
        Raster sheet = Raster.decode(files.get(SHEET + "1.png"));
        assertArrayEquals(first.pixels(), sheet.crop(0, 0, 3, 2).pixels());
        assertArrayEquals(second.pixels(), sheet.crop(3, 0, 3, 2).pixels());
        assertArrayEquals(third.pixels(), sheet.crop(6, 0, 3, 2).pixels());
    }

    @Test
    void paddedCellsGrowRightAndDownAndKeepTheirScale() {
        TreeMap<String, byte[]> files = font(glyph(0, 6, 5), glyph(1, 8, 5), glyph(2, 4, 4));
        files.put(texture(0), dot(5, 6, 0xFF112233).png());
        files.put(texture(1), dot(8, 8, 0xFF445566).png());
        files.put(texture(2), dot(8, 8, 0xFF445566).png());

        GlyphSheets.share(files, List.of("ui/x"), 8);

        JsonArray providers = providers(files);
        assertEquals(2, providers.size());
        assertEquals(4, providers.get(0).getAsJsonObject().get("height").getAsInt());
        assertEquals(8, providers.get(1).getAsJsonObject().get("height").getAsInt());
        assertEquals(5, providers.get(1).getAsJsonObject().get("ascent").getAsInt());
        Raster cell = Raster.decode(files.get(SHEET + "1.png")).crop(0, 0, 8, 8);
        assertEquals(0xFF112233, cell.get(4, 5));
        assertEquals(6, StillTiles.advance(cell));
    }

    @Test
    void sheetsStayWithinTheLargestGlyphTexture() {
        TreeMap<String, byte[]> files = font(glyph(0, 100, 9), glyph(1, 100, 9), glyph(2, 100, 9), glyph(3, 100, 9), glyph(4, 100, 9), glyph(5, 100, 9),
                glyph(6, 100, 9));
        for (int index = 0; index < 7; index++) {
            files.put(texture(index), dot(90, 100, 0xFF112233).png());
        }

        GlyphSheets.share(files, List.of("ui/x"), 1);

        JsonArray providers = providers(files);
        assertEquals(List.of("\ue000\ue001", "\ue002\ue003"), rows(providers.get(0).getAsJsonObject()));
        assertEquals(List.of("\ue004\ue005", "\ue006\0"), rows(providers.get(1).getAsJsonObject()));
        assertEquals(180, IconFiles.width(files.get(SHEET + "0.png")));
        assertEquals(200, IconFiles.height(files.get(SHEET + "1.png")));
    }

    /** A raster with only its bottom right pixel drawn. */
    private static Raster dot(int width, int height, int argb) {
        Raster raster = new Raster(width, height);
        raster.set(width - 1, height - 1, argb);
        return raster;
    }

    private static String texture(int index) {
        return "assets/adapt/textures/font/ui/x/p" + index + ".png";
    }

    private static String glyph(int index, int height, int ascent) {
        return "{\"type\":\"bitmap\",\"file\":\"adapt:font/ui/x/p" + index + ".png\",\"height\":" + height + ",\"ascent\":" + ascent
                + ",\"chars\":[\"" + (char) (0xE000 + index) + "\"]}";
    }

    private static TreeMap<String, byte[]> font(String... glyphs) {
        TreeMap<String, byte[]> files = new TreeMap<>();
        files.put(FONT, ("{\"providers\":[" + String.join(",", glyphs) + "]}").getBytes(StandardCharsets.UTF_8));
        return files;
    }

    private static JsonArray providers(TreeMap<String, byte[]> files) {
        JsonObject font = JsonParser.parseString(new String(files.get(FONT), StandardCharsets.UTF_8)).getAsJsonObject();
        return font.getAsJsonArray("providers");
    }

    private static List<String> rows(JsonObject provider) {
        return provider.getAsJsonArray("chars").asList().stream().map(JsonElement::getAsString).toList();
    }
}
