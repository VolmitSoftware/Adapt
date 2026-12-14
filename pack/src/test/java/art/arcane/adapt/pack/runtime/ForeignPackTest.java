package art.arcane.adapt.pack.runtime;

import art.arcane.adapt.engine.asset.AdaptAssetCatalog;
import art.arcane.adapt.pack.TestCatalogs;
import art.arcane.adapt.pack.bake.BakeRequest;
import art.arcane.adapt.pack.bake.PackBake;
import art.arcane.adapt.pack.bake.PackManifest;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.PackLayoutReader;
import art.arcane.adapt.pack.link.PackArtifact;
import art.arcane.adapt.pack.link.PackState;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Packs this server did not bake: dropped zips and the fetched release, served only when they cover the server's own. */
class ForeignPackTest {
    private static AdaptAssetCatalog catalog;
    private static PackBake.Result stock;

    @TempDir
    Path folder;

    @TempDir
    Path remote;

    @BeforeAll
    static void bake() {
        catalog = TestCatalogs.builtin(List.of(), Set.of("swords"));
        stock = PackBake.build(BakeRequest.of(CatalogSnapshot.of(catalog)).withThreads(4));
    }

    @Test
    void theStockPackCoversItselfAndTheBakeIsTheSameEveryTime() throws IOException {
        Map<String, byte[]> files = PackCache.unzip(stock.zip());
        assertNull(PackCoverage.of(files).missing(PackCoverage.of(files)));
        assertEquals(stock.sha1(), PackBake.build(BakeRequest.of(CatalogSnapshot.of(catalog))).sha1());
        assertTrue(new String(files.get(PackManifest.PATH), StandardCharsets.UTF_8).contains("\"layout\""));
        assertFalse(new String(files.get(PackManifest.PATH), StandardCharsets.UTF_8).contains("\"build\""));
    }

    @Test
    void aSupersetZipIsServedAndDrawnFromItsOwnManifest() throws IOException {
        int[] codepoint = new int[1];
        byte[] later = edit((JsonObject manifest) -> {
            JsonObject first = manifest.getAsJsonArray("paint").get(0).getAsJsonObject();
            codepoint[0] = first.get("codepoint").getAsInt() + 7;
            first.addProperty("codepoint", codepoint[0]);
            JsonObject extra = first.deepCopy();
            extra.addProperty("key", "later/look");
            manifest.getAsJsonArray("paint").add(extra);
            manifest.addProperty("laterField", "skipped");
        });
        Files.write(folder.resolve("later.zip"), later);
        String key = paint(stock.zip()).get(0).getAsJsonObject().get("key").getAsString();

        PackBuilds builds = builds(null);
        builds.start();

        assertEquals(PackArtifact.of(later).sha1Hex(), builds.source().current().orElseThrow().sha1Hex());
        assertEquals(Character.toString(codepoint[0]), builds.manifests().current().orElseThrow().paint(key).text());
        assertNotNull(builds.manifests().current().orElseThrow().paint("later/look"));
        builds.stop();
    }

    @Test
    void aZipMissingAKeyOrMovingItIsRefusedForTheBake() throws IOException {
        Files.write(folder.resolve("a-missing.zip"), edit((JsonObject manifest) -> manifest.getAsJsonArray("art").remove(0)));
        Files.write(folder.resolve("b-moved.zip"), edit((JsonObject manifest) -> {
            JsonObject art = manifest.getAsJsonArray("art").get(0).getAsJsonObject();
            art.addProperty("x", art.get("x").getAsInt() + 1);
        }));
        Files.write(folder.resolve("c-look.zip"), without("assets/minecraft/items/"));
        Files.writeString(folder.resolve("d-garbage.zip"), "not a zip");

        PackBuilds builds = builds(null);
        builds.start();

        assertEquals(stock.sha1(), builds.source().current().orElseThrow().sha1Hex());
        builds.stop();
        Map<String, byte[]> own = PackCache.unzip(stock.zip());
        PackCoverage coverage = PackCoverage.of(own);
        String art = coverage.missing(PackCoverage.of(PackCache.unzip(Files.readAllBytes(folder.resolve("a-missing.zip")))));
        assertTrue(art.startsWith("art:"), art);
        String moved = coverage.missing(PackCoverage.of(PackCache.unzip(Files.readAllBytes(folder.resolve("b-moved.zip")))));
        assertTrue(moved.startsWith("art:") && moved.contains(" at "), moved);
        String look = coverage.missing(PackCoverage.of(PackCache.unzip(Files.readAllBytes(folder.resolve("c-look.zip")))));
        assertTrue(look.startsWith("look:"), look);
    }

    @Test
    void aReArrangedLayoutIsServedWhenThePackHoldsThePaintItDerives() throws IOException {
        JsonObject layout = PackLayoutReader.builtInJson();
        layout.getAsJsonObject("screens").getAsJsonObject("mutate").getAsJsonObject("bars").getAsJsonObject("result.rule").addProperty("y", 110);
        Set<String> before = new HashSet<>();
        for (PackArt.Paint paint : PackArt.paint(PackLayoutReader.builtIn())) {
            before.add(paint.key());
        }
        List<String> added = PackArt.paint(PackLayoutReader.read(layout)).stream().map(PackArt.Paint::key)
                .filter((String key) -> !before.contains(key)).toList();
        assertFalse(added.isEmpty());
        byte[] withoutPaint = edit((JsonObject manifest) -> manifest.add("layout", layout));
        byte[] withPaint = edit((JsonObject manifest) -> {
            manifest.add("layout", layout);
            JsonObject template = manifest.getAsJsonArray("paint").get(0).getAsJsonObject();
            for (String key : added) {
                JsonObject paint = template.deepCopy();
                paint.addProperty("key", key);
                manifest.getAsJsonArray("paint").add(paint);
            }
        });
        PackCoverage own = PackCoverage.of(PackCache.unzip(stock.zip()));
        assertTrue(own.missing(PackCoverage.of(PackCache.unzip(withoutPaint))).startsWith("paint:"));

        Files.write(folder.resolve("rearranged.zip"), withPaint);
        PackBuilds builds = builds(null);
        builds.start();

        assertEquals(PackArtifact.of(withPaint).sha1Hex(), builds.source().current().orElseThrow().sha1Hex());
        assertEquals(PackLayoutReader.read(layout), builds.manifests().current().orElseThrow().layout());
        builds.stop();
    }

    @Test
    void theFetchedReleaseIsServedCachedAndSentToPlayers() throws IOException {
        byte[] later = edit((JsonObject manifest) -> manifest.addProperty("laterField", 1));
        Path hosted = Files.write(remote.resolve("Adapt.Pack.zip"), later);

        PackBuilds builds = builds(hosted.toUri());
        builds.start();

        PackArtifact served = builds.source().current().orElseThrow();
        assertEquals(PackArtifact.of(later).sha1Hex(), served.sha1Hex());
        assertTrue(builds.release().serves(served));
        assertEquals(PackArtifact.of(later), PackArtifact.read(folder.resolve(PackBuilds.RELEASE_FILE)));
        builds.stop();
    }

    @Test
    void aFailedFetchServesTheBakeFromHere() {
        PackBuilds builds = builds(remote.resolve("gone.zip").toUri());
        builds.start();

        PackArtifact served = builds.source().current().orElseThrow();
        assertEquals(stock.sha1(), served.sha1Hex());
        assertFalse(builds.release().serves(served));
        builds.stop();
    }

    @Test
    void theCopyFetchedBeforeIsServedFromHereWhileTheReleaseIsUnreachable() throws IOException {
        byte[] later = edit((JsonObject manifest) -> manifest.addProperty("laterField", 2));
        Files.createDirectories(folder.resolve(PackBuilds.RELEASE_FILE).getParent());
        Files.write(folder.resolve(PackBuilds.RELEASE_FILE), later);

        PackBuilds builds = builds(remote.resolve("gone.zip").toUri());
        builds.start();

        PackArtifact served = builds.source().current().orElseThrow();
        assertEquals(PackArtifact.of(later).sha1Hex(), served.sha1Hex());
        assertFalse(builds.release().serves(served));
        builds.stop();
    }

    @Test
    void aFailedPlayerDownloadFetchesAgain() throws IOException {
        Path hosted = Files.write(remote.resolve("Adapt.Pack.zip"), edit((JsonObject manifest) -> manifest.addProperty("laterField", 3)));
        PackBuilds builds = builds(hosted.toUri());
        AtomicInteger notified = new AtomicInteger();
        builds.source().subscribe(notified::incrementAndGet);
        builds.start();
        PackArtifact first = builds.source().current().orElseThrow();

        byte[] newer = edit((JsonObject manifest) -> manifest.addProperty("laterField", 4));
        Files.write(hosted, newer);
        assertTrue(builds.release().report(first, PackState.DOWNLOAD_FAILED));

        PackArtifact second = builds.source().current().orElseThrow();
        assertEquals(PackArtifact.of(newer).sha1Hex(), second.sha1Hex());
        assertNotEquals(first, second);
        assertTrue(builds.release().serves(second));
        builds.stop();
    }

    @Test
    void aServerWhosePackIsNotStockAlwaysServesItsOwn() throws IOException {
        Files.write(folder.resolve("later.zip"), edit((JsonObject manifest) -> manifest.addProperty("laterField", 5)));
        Path hosted = Files.write(remote.resolve("Adapt.Pack.zip"), edit((JsonObject manifest) -> manifest.addProperty("laterField", 6)));

        PackBuilds builds = new PackBuilds(catalog, "3.0.0", folder, hosted.toUri(), "0".repeat(40), Runnable::run, 1,
                (BakeRequest request) -> stock);
        builds.start();

        PackArtifact served = builds.source().current().orElseThrow();
        assertEquals(stock.sha1(), served.sha1Hex());
        assertFalse(builds.release().serves(served));
        builds.stop();
    }

    private PackBuilds builds(URI release) {
        return new PackBuilds(catalog, "3.0.0", folder, release, stock.sha1(), Runnable::run, 1, (BakeRequest request) -> stock);
    }

    private static JsonArray paint(byte[] zip) throws IOException {
        Map<String, byte[]> files = PackCache.unzip(zip);
        return JsonParser.parseString(new String(files.get(PackManifest.PATH), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("paint");
    }

    /** The stock pack with its manifest changed by {@code change}. */
    private static byte[] edit(Consumer<JsonObject> change) throws IOException {
        Map<String, byte[]> files = PackCache.unzip(stock.zip());
        JsonObject manifest = JsonParser.parseString(new String(files.get(PackManifest.PATH), StandardCharsets.UTF_8)).getAsJsonObject();
        change.accept(manifest);
        files.put(PackManifest.PATH, manifest.toString().getBytes(StandardCharsets.UTF_8));
        return zip(files);
    }

    /** The stock pack without the files under {@code prefix}. */
    private static byte[] without(String prefix) throws IOException {
        Map<String, byte[]> files = PackCache.unzip(stock.zip());
        files.keySet().removeIf((String path) -> path.startsWith(prefix));
        return zip(files);
    }

    private static byte[] zip(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, byte[]> file : new TreeMap<>(files).entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue());
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
