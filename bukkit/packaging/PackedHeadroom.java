import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import art.arcane.volmit.packaging.runtime.RuntimeContainer;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZInputStream;
import org.tukaani.xz.XZOutputStream;

/** Prints the packed jar's size against the cap and fails, naming the largest payload groups, under the floor. */
class PackedHeadroom {
    private static final String RUNTIME = "META-INF/volmit/runtime.xz";
    private static final int CLASS_PACKAGE_DEPTH = 5;
    private static final int REPORTED_GROUPS = 15;

    record Group(String name, long raw, long compressed) {}

    public static void main(String[] arguments) throws Exception {
        Path jar = Path.of(arguments[0]);
        long cap = Long.parseLong(arguments[1]);
        long floor = Long.parseLong(arguments[2]);
        long size = Files.size(jar);
        long headroom = cap - size;
        System.out.printf("Adapt Bukkit jar: %,d bytes, %,d bytes of headroom under the %,d byte cap (floor %,d)%n",
            size, headroom, cap, floor);
        if (headroom >= floor) {
            return;
        }
        StringBuilder report = new StringBuilder(String.format(
            "Adapt Bukkit jar has %,d bytes of headroom, under the %,d byte floor. Largest payload groups, each"
                + " compressed on its own (raw -> xz):%n", headroom, floor));
        for (Group group : largestGroups(jar)) {
            report.append(String.format("  %-60s %,12d -> %,10d%n", group.name(), group.raw(), group.compressed()));
        }
        System.err.print(report);
        System.exit(1);
    }

    private static List<Group> largestGroups(Path jar) throws IOException {
        Map<String, ByteArrayOutputStream> groups = new TreeMap<>();
        try (ZipFile archive = new ZipFile(jar.toFile())) {
            ZipEntry runtime = archive.getEntry(RUNTIME);
            if (runtime == null) {
                throw new IOException("No packed runtime in " + jar);
            }
            try (InputStream input = new XZInputStream(archive.getInputStream(runtime))) {
                for (Map.Entry<String, byte[]> entry : RuntimeContainer.decode(input)) {
                    groups.computeIfAbsent(group(entry.getKey()), key -> new ByteArrayOutputStream())
                        .writeBytes(entry.getValue());
                }
            }
        }
        List<Group> measured = groups.entrySet().parallelStream()
            .map(entry -> new Group(entry.getKey(), entry.getValue().size(), compressedSize(entry.getValue().toByteArray())))
            .sorted((left, right) -> Long.compare(right.compressed(), left.compressed()))
            .toList();
        return new ArrayList<>(measured.subList(0, Math.min(REPORTED_GROUPS, measured.size())));
    }

    /** Classes group by package and the mutation pair bundles group together; other entries stand alone. */
    private static String group(String name) {
        if (!name.endsWith(".class")) {
            return name.startsWith("adapt/lang/pairs/") ? "adapt/lang/pairs/*" : name;
        }
        int end = -1;
        for (int depth = 0; depth < CLASS_PACKAGE_DEPTH; depth++) {
            int next = name.indexOf('/', end + 1);
            if (next < 0) {
                break;
            }
            end = next;
        }
        return (end < 0 ? "(default package)" : name.substring(0, end)) + " classes";
    }

    private static long compressedSize(byte[] data) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (XZOutputStream output = new XZOutputStream(bytes, new LZMA2Options(6))) {
            output.write(data);
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
        return bytes.size();
    }
}
