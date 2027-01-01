package art.arcane.adapt.pack.bake;

import art.arcane.adapt.pack.raster.Raster;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Draws a font's glyphs from shared sheets. The client keeps a lookup table of some 35 kilobytes for every bitmap provider
 * however few glyphs it has, so glyphs of one cell size, height and ascent take one provider with a grid of cells. A sheet
 * is at most {@link StillTiles#MAX_GLYPH} pixels each way, the most {@link PackValidator} takes, released servers' too.
 */
final class GlyphSheets {
    private GlyphSheets() {
    }

    /** What glyphs must share to sit on one sheet: the cell in texture pixels, and the height and ascent it is drawn at. */
    private record Cell(int width, int height, int drawnHeight, int ascent) implements Comparable<Cell> {
        @Override
        public int compareTo(Cell other) {
            int order = Integer.compare(width, other.width);
            order = order != 0 ? order : Integer.compare(height, other.height);
            order = order != 0 ? order : Integer.compare(drawnHeight, other.drawnHeight);
            return order != 0 ? order : Integer.compare(ascent, other.ascent);
        }
    }

    private record Glyph(String codepoint, Raster art) {
    }

    /**
     * Moves the single-glyph providers of each of {@code fonts}, paths below {@code assets/adapt/font/}, onto sheets beside
     * them and drops the textures they drew. Cells are padded with clear columns and rows to multiples of {@code step},
     * which puts more glyphs on a sheet and moves none; 1 keeps every cell at its glyph's size.
     */
    static void share(Map<String, byte[]> files, List<String> fonts, int step) {
        Set<String> replaced = new TreeSet<>();
        for (String font : fonts) {
            String path = "assets/" + PackWriter.NAMESPACE + "/font/" + font + ".json";
            byte[] json = files.get(path);
            if (json != null) {
                files.put(path, PackJson.json(share(files, font, JsonParser.parseString(new String(json, StandardCharsets.UTF_8)).getAsJsonObject(), step,
                        replaced)));
            }
        }
        files.keySet().removeAll(replaced);
    }

    private static JsonObject share(Map<String, byte[]> files, String font, JsonObject json, int step, Set<String> replaced) {
        JsonArray providers = new JsonArray();
        Map<Cell, List<Glyph>> sheets = new TreeMap<>();
        for (JsonElement element : json.getAsJsonArray("providers")) {
            JsonObject provider = element.getAsJsonObject();
            if (!provider.get("type").getAsString().equals("bitmap")) {
                providers.add(provider);
                continue;
            }
            String texture = texture(provider.get("file").getAsString().substring(PackWriter.NAMESPACE.length() + 1));
            Raster art = Raster.decode(files.get(texture));
            int width = padded(art.width(), step);
            int height = padded(art.height(), step);
            int drawnHeight = provider.get("height").getAsInt() * height / art.height();
            sheets.computeIfAbsent(new Cell(width, height, drawnHeight, provider.get("ascent").getAsInt()), (Cell cell) -> new ArrayList<>())
                    .add(new Glyph(provider.getAsJsonArray("chars").get(0).getAsString(), art));
            replaced.add(texture);
        }
        int index = 0;
        for (Map.Entry<Cell, List<Glyph>> sheet : sheets.entrySet()) {
            List<Glyph> glyphs = sheet.getValue();
            int fits = columns(sheet.getKey()) * (StillTiles.MAX_GLYPH / sheet.getKey().height());
            for (int from = 0; from < glyphs.size(); from += fits) {
                String name = "font/" + font + "/sheet_" + index++ + ".png";
                providers.add(sheet(files, name, sheet.getKey(), glyphs.subList(from, Math.min(from + fits, glyphs.size()))));
            }
        }
        JsonObject shared = new JsonObject();
        shared.add("providers", providers);
        return shared;
    }

    private static JsonObject sheet(Map<String, byte[]> files, String name, Cell cell, List<Glyph> glyphs) {
        int columns = Math.min(columns(cell), glyphs.size());
        int rows = (glyphs.size() + columns - 1) / columns;
        Raster sheet = new Raster(columns * cell.width(), rows * cell.height());
        JsonArray chars = new JsonArray();
        for (int row = 0; row < rows; row++) {
            StringBuilder line = new StringBuilder();
            for (int column = 0; column < columns; column++) {
                int at = row * columns + column;
                if (at < glyphs.size()) {
                    line.append(glyphs.get(at).codepoint());
                    copy(glyphs.get(at).art(), sheet, column * cell.width(), row * cell.height());
                } else {
                    line.append('\0');
                }
            }
            chars.add(line.toString());
        }
        files.put(texture(name), sheet.png());
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", PackWriter.NAMESPACE + ":" + name);
        provider.addProperty("height", cell.drawnHeight());
        provider.addProperty("ascent", cell.ascent());
        provider.add("chars", chars);
        return provider;
    }

    private static int columns(Cell cell) {
        return StillTiles.MAX_GLYPH / cell.width();
    }

    /** Copies pixels as they are; {@link Raster#paste} would blend the translucent ones. */
    private static void copy(Raster art, Raster sheet, int x, int y) {
        for (int row = 0; row < art.height(); row++) {
            System.arraycopy(art.pixels(), row * art.width(), sheet.pixels(), (y + row) * sheet.width() + x, art.width());
        }
    }

    private static int padded(int size, int step) {
        return Math.min((size + step - 1) / step * step, StillTiles.MAX_GLYPH);
    }

    private static String texture(String name) {
        return "assets/" + PackWriter.NAMESPACE + "/textures/" + name;
    }
}
