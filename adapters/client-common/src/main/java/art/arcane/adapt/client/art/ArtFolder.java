package art.arcane.adapt.client.art;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The loose art folder, {@code config/adapt-art} unless {@code -Dadapt.art.dir} names another. A file there at
 * {@code <path>} replaces {@code assets/adapt/<path>} from the jar. The folder is read again on every resource reload.
 */
public final class ArtFolder {
    public static final String PROPERTY = "adapt.art.dir";
    public static final String NAMESPACE = "adapt";

    private static volatile Map<String, Path> files = Map.of();

    private ArtFolder() {
    }

    public static Path folder() {
        String configured = System.getProperty(PROPERTY);
        return configured == null || configured.isBlank() ? Path.of("config", "adapt-art") : Path.of(configured);
    }

    /** Lists the folder again; the client pack source calls it on each resource reload. */
    public static synchronized void rescan() {
        files = scan(folder());
    }

    static Map<String, Path> scan(Path folder) {
        if (!Files.isDirectory(folder)) {
            return Map.of();
        }
        Map<String, Path> found = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(folder)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String path = folder.relativize(file).toString().replace('\\', '/');
                if (valid(path)) {
                    found.put(path, file);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return Collections.unmodifiableMap(found);
    }

    /** Resource paths are lower-case and use the characters Minecraft allows. */
    static boolean valid(String path) {
        return !path.isEmpty() && path.matches("[a-z0-9_./-]+") && !path.contains("..") && !path.startsWith(".");
    }

    public static boolean isEmpty() {
        return files.isEmpty();
    }

    /** The file that replaces {@code assets/adapt/<path>}, or null. */
    public static Path file(String path) {
        return files.get(path);
    }

    /** Every override below {@code <folder>/}, by its path below {@code assets/adapt/}. */
    public static Map<String, Path> list(String folder) {
        String prefix = folder.endsWith("/") ? folder : folder + '/';
        Map<String, Path> found = new TreeMap<>();
        for (Map.Entry<String, Path> file : files.entrySet()) {
            if (file.getKey().startsWith(prefix)) {
                found.put(file.getKey(), file.getValue());
            }
        }
        return found;
    }
}
