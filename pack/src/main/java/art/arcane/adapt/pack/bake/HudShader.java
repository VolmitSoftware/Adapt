package art.arcane.adapt.pack.bake;

import art.arcane.adapt.pack.hud.HudCorner;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * The vanilla text vertex shader with the HUD corner move added ({@link #CORNER}), once per shader layout the pack's
 * clients use: 26.1.2 draws text with {@code rendertype_text} and its intensity variant, 26.2 through 26.4.1 with
 * {@code text}, written in three dialects. The base pack holds the 26.1.2 files; an overlay per later pack format range
 * holds that range's {@code text.vsh}. Each source holds the line {@link #PLACE} where the move goes.
 */
final class HudShader {
    static final String PLACE = "ADAPT_HUD_CORNER";
    /**
     * {@code adaptHudCorner}, built from the numbers {@link HudCorner} composes the action bar line with. The shader alone
     * holds three more: an x of 12288 or more marks a corner glyph, an x up to 256 pixels before a row's start still
     * counts in that row, and vanilla sets the action bar 72 pixels above the screen's bottom.
     */
    static final String CORNER = """
            // Adapt: text set %1$d GUI pixels or more right of the action bar's origin is the HUD corner. Each %2$d pixels of x
            // past that is one pixel of y; the rest is x. It is moved to the top left corner, %4$d pixels in from both edges.
            vec3 adaptHudCorner(vec3 position) {
                if (ProjMat[3][3] != 1.0 || position.x < 12288.0) {
                    return position;
                }
                float guiWidth = ceil(2.0 / ProjMat[0][0] - 0.01);
                float guiHeight = ceil(2.0 / abs(ProjMat[1][1]) - 0.01);
                float offset = position.x - floor(guiWidth * 0.5) - %1$d.0;
                float row = floor((offset + 256.0) / %2$d.0);
                return vec3(%4$d.0 + offset - row * %2$d.0, position.y - (guiHeight - 72.0) + %4$d.0 + row - %3$d.0, position.z);
            }""".formatted(HudCorner.BAND, HudCorner.ROW, HudCorner.ROW_BIAS, HudCorner.MARGIN);
    private static final String SOURCE = "/art/arcane/adapt/pack/shader/";
    private static final String CORE = "assets/minecraft/shaders/core/";
    private static final List<Overlay> OVERLAYS = List.of(new Overlay("adapt_text_88", 88, 96, "text_88.vsh"),
            new Overlay("adapt_text_97", 97, 103, "text_97.vsh"),
            new Overlay("adapt_text_104", 104, PackWriter.MAX_FORMAT, "text_104.vsh"));

    private HudShader() {
    }

    /** An overlay directory applied to pack formats {@code min} through {@code max}, holding {@code source} as text.vsh. */
    private record Overlay(String directory, int min, int max, String source) {
    }

    static void write(Map<String, byte[]> files) {
        files.put(CORE + "rendertype_text.vsh", read("rendertype_text.vsh"));
        files.put(CORE + "rendertype_text_intensity.vsh", read("rendertype_text_intensity.vsh"));
        for (Overlay overlay : OVERLAYS) {
            files.put(overlay.directory() + "/" + CORE + "text.vsh", read(overlay.source()));
        }
    }

    /** The {@code overlays} section of {@code pack.mcmeta}. */
    static JsonObject overlays() {
        JsonArray entries = new JsonArray();
        for (Overlay overlay : OVERLAYS) {
            JsonObject entry = new JsonObject();
            entry.addProperty("min_format", overlay.min());
            entry.addProperty("max_format", overlay.max());
            entry.addProperty("directory", overlay.directory());
            entries.add(entry);
        }
        JsonObject overlays = new JsonObject();
        overlays.add("entries", entries);
        return overlays;
    }

    private static byte[] read(String name) {
        try (InputStream in = HudShader.class.getResourceAsStream(SOURCE + name)) {
            if (in == null) {
                throw new IllegalStateException("missing shader " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace(PLACE, CORNER).getBytes(StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
