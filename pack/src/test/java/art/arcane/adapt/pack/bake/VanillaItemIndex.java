package art.arcane.adapt.pack.bake;

import art.arcane.adapt.engine.item.look.VanillaItems;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Writes {@link VanillaItems#RESOURCE} from Minecraft client jars: every vanilla item definition (26.x) and item model
 * (1.20.1 and 1.21.1), the art the generated item looks fall back to. A file that only names its own texture or block
 * model is stored as one word. The oldest client's file is stored; an item whose file differs between the clients of one
 * family is also listed under {@value VanillaItems#VARIES}, since a newer client may not read the stored file.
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
        TreeSet<String> varies = new TreeSet<>();
        TreeMap<String, String> legacy = new TreeMap<>();
        for (int index = 1; index < split; index++) {
            read(Path.of(args[index]), MODELS, legacy, varies, false);
        }
        TreeMap<String, String> modern = new TreeMap<>();
        for (int index = split + 1; index < args.length; index++) {
            read(Path.of(args[index]), DEFINITIONS, modern, varies, true);
        }
        StringBuilder out = new StringBuilder("{\n");
        out.append("  \"note\": \"Written by VanillaItemIndex from the clients' jars; do not edit by hand.\",\n");
        out.append("  \"").append(VanillaItems.VARIES).append("\": [");
        int left = varies.size();
        for (String item : varies) {
            out.append('"').append(item).append('"').append(--left > 0 ? ", " : "");
        }
        out.append("],\n");
        section(out, VanillaItems.LEGACY, legacy, false);
        section(out, VanillaItems.MODERN, modern, true);
        out.append("}\n");
        Files.writeString(Path.of(args[0]), out.toString(), StandardCharsets.UTF_8);
    }

    private static void read(Path jar, String folder, Map<String, String> found, Set<String> varies, boolean definitions)
            throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith(folder) || !name.endsWith(".json") || name.indexOf('/', folder.length()) >= 0) {
                    continue;
                }
                String item = name.substring(folder.length(), name.length() - ".json".length());
                try (InputStream stream = zip.getInputStream(entry)) {
                    JsonElement json = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                    String packed = definitions ? VanillaItems.packDefinition(item, json.getAsJsonObject())
                            : VanillaItems.packModel(item, json.getAsJsonObject());
                    String stored = found.putIfAbsent(item, packed);
                    if (stored != null && !stored.equals(packed)) {
                        varies.add(item);
                    }
                }
            }
        }
    }

    private static void section(StringBuilder out, String name, TreeMap<String, String> entries, boolean last) {
        out.append("  \"").append(name).append("\": {\n");
        int left = entries.size();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            out.append("    \"").append(entry.getKey()).append("\": ").append(entry.getValue());
            out.append(--left > 0 ? ",\n" : "\n");
        }
        out.append(last ? "  }\n" : "  },\n");
    }
}
