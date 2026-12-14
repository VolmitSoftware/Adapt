package art.arcane.adapt.pack.screen;

import art.arcane.adapt.pack.TestCatalogs;
import art.arcane.adapt.pack.bake.PackBake;
import art.arcane.adapt.pack.bake.PackManifest;
import art.arcane.adapt.pack.runtime.PackCoverage;
import art.arcane.adapt.pack.runtime.PackZips;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Holds the stock pack to what every jar released from the first ledger on draws from it. {@value #LEDGER} lists the
 * keys a pack must offer with their geometry ({@link PackCoverage#contract}, the same check a server runs on a pack it
 * did not bake): an entry never changes or goes, and every new key is appended, so a pack baked later still covers each
 * earlier jar. {@value #SHAPE} lists the manifest's field paths and types on the first day; each must stay. Run with
 * {@code -PpackLedger=append} to append new keys to the ledger (and write the shape file where it is missing).
 */
class PackLedgerTest {
    static final String LEDGER = "art/arcane/adapt/pack/screen/pack-keys.tsv";
    static final String SHAPE = "art/arcane/adapt/pack/screen/manifest-shape.tsv";
    private static final Path SOURCES = Path.of("src/test/resources");
    /** Objects keyed by content (codepoints, modes, sprites, screens, roles) rather than by field name. */
    private static final Set<String> MAPS = Set.of("spaces", "hostSlots", "hud.icons", "condensed.advances", "layout.screens", "layout.screens.*.slots",
            "layout.screens.*.text", "layout.screens.*.bars", "layout.screens.*.cards[].text", "layout.screens.*.cards[].bars");

    private static PackBake.Result stock;
    private static Map<String, byte[]> files;

    @BeforeAll
    static void bake() throws IOException {
        stock = PackZips.stock(TestCatalogs.builtinRoot(), 4);
        files = unzip(stock.zip());
    }

    @Test
    void theKeysAPackOffersOnlyEverGrow() throws IOException {
        Map<String, String> contract = PackCoverage.of(files).contract();
        Map<String, String> ledger = new TreeMap<>();
        for (String line : lines(LEDGER)) {
            int tab = line.indexOf('\t');
            ledger.put(line.substring(0, tab), line.substring(tab + 1));
        }
        List<String> changed = new ArrayList<>();
        ledger.forEach((String key, String value) -> {
            String now = contract.get(key);
            if (!value.equals(now)) {
                changed.add(key + " was '" + value + "', now " + (now == null ? "gone" : "'" + now + "'"));
            }
        });
        List<String> added = new ArrayList<>();
        contract.forEach((String key, String value) -> {
            if (!ledger.containsKey(key)) {
                added.add(key + "\t" + value);
            }
        });
        if (System.getProperty("adapt.pack.ledger") != null && !added.isEmpty()) {
            Files.writeString(SOURCES.resolve(LEDGER), String.join("\n", added) + "\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
            added.clear();
        }
        assertEquals(List.of(), changed, "ledger entries that changed or went: a pack baked now would leave earlier jars without them");
        assertEquals(List.of(), added, "keys missing from " + LEDGER + ": append them (-PpackLedger=append)");
    }

    @Test
    void theManifestKeepsItsFirstDayShape() throws IOException {
        Set<String> now = new TreeSet<>();
        JsonObject manifest = JsonParser.parseString(new String(files.get(PackManifest.PATH), StandardCharsets.UTF_8)).getAsJsonObject();
        for (Map.Entry<String, JsonElement> field : manifest.entrySet()) {
            shape(field.getKey(), field.getValue(), now);
        }
        Path source = SOURCES.resolve(SHAPE);
        if (System.getProperty("adapt.pack.ledger") != null && !Files.exists(source)) {
            Files.writeString(source, "# path\ttype\n" + String.join("\n", now) + "\n", StandardCharsets.UTF_8);
        }
        List<String> lost = new ArrayList<>();
        for (String line : lines(SHAPE)) {
            if (!now.contains(line)) {
                lost.add(line);
            }
        }
        assertEquals(List.of(), lost, "manifest fields earlier jars read that the manifest no longer has with that type");
    }

    @Test
    void theStockPackStaysWithinItsBudget() {
        assertTrue(stock.zip().length <= PackZips.BUDGET, stock.zip().length + " bytes, over the budget of " + PackZips.BUDGET);
    }

    private static void shape(String path, JsonElement element, Set<String> out) {
        String type = element.isJsonObject() ? "object" : element.isJsonArray() ? "array" : element.isJsonNull() ? "null"
                : element.getAsJsonPrimitive().isBoolean() ? "boolean" : element.getAsJsonPrimitive().isNumber() ? "number" : "string";
        out.add(path + "\t" + type);
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> field : element.getAsJsonObject().entrySet()) {
                shape(path + (MAPS.contains(path) ? ".*" : "." + field.getKey()), field.getValue(), out);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement item : element.getAsJsonArray()) {
                shape(path + "[]", item, out);
            }
        }
    }

    private static List<String> lines(String resource) throws IOException {
        try (InputStream in = PackLedgerTest.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                return Files.exists(SOURCES.resolve(resource)) ? clean(Files.readAllLines(SOURCES.resolve(resource))) : List.of();
            }
            return clean(List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")));
        }
    }

    private static List<String> clean(List<String> lines) {
        return lines.stream().filter((String line) -> !line.isBlank() && !line.startsWith("#")).toList();
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> out = new TreeMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = in.getNextEntry()) != null) {
                out.put(entry.getName(), in.readAllBytes());
            }
        }
        return out;
    }
}
