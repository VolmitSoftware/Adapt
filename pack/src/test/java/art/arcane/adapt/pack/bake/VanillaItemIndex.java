package art.arcane.adapt.pack.bake;

import art.arcane.adapt.engine.item.look.VanillaItems;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Writes {@link VanillaItems#RESOURCE} from Minecraft client jars: every vanilla item model (1.20.1, 1.21.1) and item
 * definition (26.x), the art the generated item looks fall back to. The oldest client of each family is stored whole;
 * every later one only with the files it adds, changes or drops (as null). A file that only names its own texture or
 * block model is stored as one word.
 * <p>Usage: {@code VanillaItemIndex <out file> <legacy client jar> ... -- <26.x client jar> ...}, oldest first.
 */
public final class VanillaItemIndex {
    private static final String DEFINITIONS = "assets/minecraft/items/";
    private static final String MODELS = "assets/minecraft/models/item/";

    private VanillaItemIndex() {
    }

    public static void main(String[] args) throws IOException {
        int split = Arrays.asList(args).indexOf("--");
        if (args.length < 4 || split < 2 || split == args.length - 1) {
            throw new IllegalArgumentException("usage: VanillaItemIndex <out file> <legacy jar> ... -- <26.x jar> ...");
        }
        StringBuilder out = new StringBuilder("{\n");
        out.append("  \"note\": \"Written by VanillaItemIndex from the clients' jars; do not edit by hand.\",\n");
        family(out, VanillaItems.LEGACY, Arrays.asList(args).subList(1, split), MODELS, false);
        out.append(",\n");
        family(out, VanillaItems.MODERN, Arrays.asList(args).subList(split + 1, args.length), DEFINITIONS, true);
        out.append("\n}\n");
        Files.writeString(Path.of(args[0]), out.toString(), StandardCharsets.UTF_8);
    }

    private static void family(StringBuilder out, String name, List<String> jars, String folder, boolean definitions)
            throws IOException {
        out.append("  \"").append(name).append("\": [");
        TreeMap<String, String> previous = new TreeMap<>();
        for (int index = 0; index < jars.size(); index++) {
            Path jar = Path.of(jars.get(index));
            TreeMap<String, String> current = new TreeMap<>();
            JsonObject version = read(jar, folder, current, definitions);
            TreeMap<String, String> changes = new TreeMap<>();
            for (Map.Entry<String, String> item : current.entrySet()) {
                if (!item.getValue().equals(previous.get(item.getKey()))) {
                    changes.put(item.getKey(), item.getValue());
                }
            }
            for (String item : previous.keySet()) {
                if (!current.containsKey(item)) {
                    changes.put(item, "null");
                }
            }
            out.append(index == 0 ? "\n" : ",\n");
            out.append("    {\"").append(VanillaItems.VERSION).append("\": \"").append(version.get("id").getAsString())
                    .append("\", \"").append(VanillaItems.FORMAT).append("\": ").append(format(version))
                    .append(", \"").append(VanillaItems.ITEMS).append("\": {");
            int left = changes.size();
            for (Map.Entry<String, String> change : changes.entrySet()) {
                out.append("\n      \"").append(change.getKey()).append("\": ").append(change.getValue());
                out.append(--left > 0 ? "," : "\n    ");
            }
            out.append("}}");
            previous = current;
        }
        out.append("\n  ]");
    }

    /** Reads every file of {@code folder} into {@code found}, packed, and returns the jar's {@code version.json}. */
    private static JsonObject read(Path jar, String folder, Map<String, String> found, boolean definitions) throws IOException {
        JsonObject version = null;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.equals("version.json")) {
                    version = json(zip, entry).getAsJsonObject();
                    continue;
                }
                if (!name.startsWith(folder) || !name.endsWith(".json") || name.indexOf('/', folder.length()) >= 0) {
                    continue;
                }
                String item = name.substring(folder.length(), name.length() - ".json".length());
                JsonObject file = json(zip, entry).getAsJsonObject();
                found.put(item, definitions ? VanillaItems.packDefinition(item, file) : VanillaItems.packModel(item, file));
            }
        }
        if (version == null) {
            throw new IOException(jar + " has no version.json");
        }
        return version;
    }

    /** The client's resource pack format: {@code resource} before 26.1, {@code resource_major} since. */
    private static int format(JsonObject version) {
        JsonObject pack = version.getAsJsonObject("pack_version");
        return (pack.has("resource_major") ? pack.get("resource_major") : pack.get("resource")).getAsInt();
    }

    private static JsonElement json(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream stream = zip.getInputStream(entry)) {
            return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
