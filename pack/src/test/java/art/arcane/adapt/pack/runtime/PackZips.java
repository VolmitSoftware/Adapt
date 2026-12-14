package art.arcane.adapt.pack.runtime;

import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.engine.asset.AssetPixels;
import art.arcane.adapt.pack.TestCatalogs;
import art.arcane.adapt.pack.bake.BakeRequest;
import art.arcane.adapt.pack.bake.PackBake;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Bakes the released pack zip, from the built-in content registered the way a server registers it and the built-in art
 * read the way the server's asset index lists it, so the zip is byte for byte the pack a stock server bakes.
 * <p>Usage: {@code PackZips <resources folder> <out folder> [threads]}.
 */
public final class PackZips {
    private PackZips() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2 || args.length > 3) {
            throw new IllegalArgumentException("usage: PackZips <resources folder> <out folder> [threads]");
        }
        Path resources = Path.of(args[0]);
        Path out = Path.of(args[1]);
        int threads = args.length == 3 ? Integer.parseInt(args[2]) : Runtime.getRuntime().availableProcessors();
        PackBake.Result result = stock(resources, threads);
        if (result.zip().length > BUDGET) {
            throw new IllegalStateException(NAME + " is " + result.zip().length + " bytes, over its budget of " + BUDGET);
        }
        Files.createDirectories(out);
        Path file = out.resolve(NAME);
        Files.write(file, result.zip());
        System.out.println(NAME + " sha1 " + result.sha1() + ", " + result.zip().length + " bytes");
    }

    /** The released zip's name, the same for every release. */
    public static final String NAME = "Adapt.Pack.zip";
    /**
     * The most bytes the stock zip may take. Retired art and keys stay in the pack for good, so growth is watched here
     * rather than found later; raise it on purpose when new content needs the room.
     */
    public static final int BUDGET = 13_500_000;

    /** The stock pack: the built-in content and art below {@code resources} baked as a stock server bakes them. */
    public static PackBake.Result stock(Path resources, int threads) throws IOException {
        Path data = Files.createTempDirectory("adapt-pack-zips");
        try (TestAdapt server = TestAdapt.start(TestPlatform.builder(data).build(), new BuiltinAddon())) {
            server.core().assetInstaller().install(builtinBundle(resources), Id.ADAPT);
            return PackBake.build(BakeRequest.of(CatalogSnapshot.of(server.core().assets())).withThreads(threads));
        } finally {
            delete(data);
        }
    }

    /**
     * The built-in {@code adapt} bundle below {@code resources}, holding the files the server's asset index lists, in its
     * order, with the textures as the plugin jar's packed pixels read back, so the zip matches the one a server bakes.
     */
    static AssetBundle builtinBundle(Path resources) throws IOException {
        Path root = resources.resolve("assets").resolve(Id.ADAPT);
        Map<String, byte[]> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String path = root.relativize(file).toString().replace('\\', '/');
                boolean texture = path.startsWith("textures/gui/") || path.startsWith("textures/item/");
                if (texture && path.endsWith(".png")) {
                    files.put(path, AssetPixels.canonical(Files.readAllBytes(file)));
                } else if (texture || path.startsWith("themes/")) {
                    files.put(path, Files.readAllBytes(file));
                }
            }
        }
        return TestCatalogs.memory(Id.ADAPT, files);
    }

    private static void delete(Path folder) {
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
