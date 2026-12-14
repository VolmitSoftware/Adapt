package art.arcane.adapt.pack.bake;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The last pass over a built pack, changing bytes but nothing drawn: a font texture whose bytes another texture already
 * holds is dropped and the font providers drawing it point at the one kept, so art placed again elsewhere costs a
 * provider and no pixels; and every JSON file loses the whitespace outside its strings. Only font textures are dropped,
 * since fonts are their only readers; any other texture may be read by path (the client mod reads the icons), so it
 * stays, and a font drawing the same bytes draws from it.
 */
final class PackCompact {
    private static final String TEXTURES = "/textures/";
    private static final String FONT_TEXTURES = TEXTURES + "font/";

    private PackCompact() {
    }

    /** Compacts {@code files} in place; returns the dropped font textures' paths with the texture each font now draws from. */
    static Map<String, String> compact(TreeMap<String, byte[]> files) {
        Map<String, String> kept = new HashMap<>();
        Map<String, String> moved = new TreeMap<>();
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            String path = file.getKey();
            if (path.startsWith("assets/") && path.contains(TEXTURES) && !path.contains(FONT_TEXTURES) && path.endsWith(".png")) {
                kept.putIfAbsent(PackJson.sha1(file.getValue()), path);
            }
        }
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            String path = file.getKey();
            if (path.startsWith("assets/") && path.contains(FONT_TEXTURES) && path.endsWith(".png")) {
                String first = kept.putIfAbsent(PackJson.sha1(file.getValue()), path);
                if (first != null) {
                    moved.put(path, first);
                }
            }
        }
        files.keySet().removeAll(moved.keySet());
        List<String> fonts = new ArrayList<>();
        for (String path : files.keySet()) {
            if (path.startsWith("assets/") && path.contains("/font/") && !path.contains(TEXTURES) && path.endsWith(".json")) {
                fonts.add(path);
            }
        }
        if (!moved.isEmpty()) {
            for (String path : fonts) {
                JsonObject font = JsonParser.parseString(new String(files.get(path), StandardCharsets.UTF_8)).getAsJsonObject();
                boolean changed = false;
                for (JsonElement element : font.getAsJsonArray("providers")) {
                    JsonObject provider = element.getAsJsonObject();
                    String id = provider.has("file") ? provider.get("file").getAsString() : null;
                    int colon = id == null ? -1 : id.indexOf(':');
                    String to = colon < 0 ? null : moved.get("assets/" + id.substring(0, colon) + TEXTURES + id.substring(colon + 1));
                    if (to != null) {
                        int at = to.indexOf(TEXTURES);
                        provider.addProperty("file", to.substring("assets/".length(), at) + ":" + to.substring(at + TEXTURES.length()));
                        changed = true;
                    }
                }
                if (changed) {
                    files.put(path, PackJson.json(font));
                }
            }
        }
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            if (file.getKey().endsWith(".json") || file.getKey().endsWith(".mcmeta")) {
                file.setValue(minify(file.getValue()));
            }
        }
        return moved;
    }

    /** {@code json} without the spaces, tabs and line breaks outside its strings. */
    static byte[] minify(byte[] json) {
        byte[] out = new byte[json.length];
        int length = 0;
        boolean string = false;
        boolean escaped = false;
        for (byte character : json) {
            if (string) {
                string = escaped || character != '"';
                escaped = !escaped && character == '\\';
            } else if (character == ' ' || character == '\n' || character == '\r' || character == '\t') {
                continue;
            } else {
                string = character == '"';
            }
            out[length++] = character;
        }
        return Arrays.copyOf(out, length);
    }
}
