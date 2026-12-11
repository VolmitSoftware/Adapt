import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZInputStream;
import org.tukaani.xz.XZOutputStream;

class CompactRuntimeOrder {
    private static final String RUNTIME = "META-INF/volmit/runtime.xz";
    private static final String METADATA = "META-INF/volmit/runtime.properties";
    private static final int CONTAINER_MAGIC = 0x56504B32;
    private static final int MAX_CONTAINER_BYTES = 256 * 1024 * 1024;

    record Entry(String name, byte[] contents, int headSize) {}

    public static void main(String[] arguments) throws Exception {
        Path original = Path.of(arguments[0]);
        Path destination = Path.of(arguments[1]);

        try (ZipFile archive = new ZipFile(original.toFile())) {
            byte[] compressed = read(archive, RUNTIME);
            byte[] contents = decompress(compressed);
            Properties metadata = new Properties();
            metadata.load(new ByteArrayInputStream(read(archive, METADATA)));
            if (!digest(contents).equals(metadata.getProperty("sha256"))) {
                throw new IllegalStateException("Input runtime checksum mismatch");
            }

            List<Entry> originalEntries = entries(contents);
            List<Entry> reordered = new ArrayList<>(originalEntries);
            // Entries that sit next to similar ones compress smaller. Each order groups by type and package, then by
            // size bucket; which bucket width wins shifts as classes change, so several are tried and the smallest kept.
            List<Comparator<Entry>> orders = new ArrayList<>();
            for (int depth : List.of(4, 5)) {
                orders.add(grouped(depth)
                    .thenComparingInt(entry -> Integer.highestOneBit(entry.contents().length))
                    .thenComparingInt(entry -> Integer.highestOneBit(entry.headSize()))
                    .thenComparing(Entry::name));
            }
            for (int steps : List.of(6, 8, 12)) {
                orders.add(grouped(4)
                    .thenComparingInt(entry -> bucket(entry.contents().length, steps))
                    .thenComparingInt(entry -> bucket(entry.headSize(), steps))
                    .thenComparing(Entry::name));
                orders.add(grouped(4)
                    .thenComparingInt(entry -> bucket(entry.contents().length, steps))
                    .thenComparing(Entry::name));
            }
            for (Comparator<Entry> order : orders) {
                reordered.sort(order);
                byte[] payload = encode(reordered);
                byte[] candidate = compress(payload, destination.toAbsolutePath().getParent());
                if (candidate.length < compressed.length) {
                    if (!Arrays.equals(payload, decompress(candidate))) {
                        throw new IllegalStateException("Recompressed runtime payload differs");
                    }
                    assertSameEntries(originalEntries, entries(payload));
                    compressed = candidate;
                    contents = payload;
                }
            }
            byte[] properties = ("pluginName=" + metadata.getProperty("pluginName") + "\nsha256="
                + digest(contents) + "\n").getBytes(StandardCharsets.UTF_8);
            write(archive, destination, compressed, properties);
        }
        try (ZipFile before = new ZipFile(original.toFile()); ZipFile after = new ZipFile(destination.toFile())) {
            if (before.size() != after.size()) {
                throw new IllegalStateException("Outer entry count changed");
            }
            for (ZipEntry item : before.stream().toList()) {
                String name = item.getName();
                if (!name.equals(RUNTIME) && !name.equals(METADATA)
                    && !Arrays.equals(read(before, name), read(after, name))) {
                    throw new IllegalStateException("Outer entry changed: " + name);
                }
            }
        }
        System.out.printf("Bukkit packed runtime: %,d → %,d bytes%n", Files.size(original), Files.size(destination));
    }

    private static byte[] read(ZipFile archive, String name) throws Exception {
        ZipEntry item = archive.getEntry(name);
        if (item == null) {
            throw new IllegalStateException("Missing archive entry: " + name);
        }
        try (InputStream source = archive.getInputStream(item)) {
            return source.readAllBytes();
        }
    }

    private static byte[] decompress(byte[] compressed) throws Exception {
        try (XZInputStream input = new XZInputStream(new ByteArrayInputStream(compressed))) {
            byte[] payload = input.readNBytes(MAX_CONTAINER_BYTES + 1);
            if (payload.length > MAX_CONTAINER_BYTES) {
                throw new IllegalStateException("Packed payload exceeds its limit");
            }
            return payload;
        }
    }

    private static String digest(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static List<Entry> entries(byte[] payload) throws Exception {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(payload))) {
            if (input.readInt() != CONTAINER_MAGIC) {
                throw new IllegalStateException("Unknown packed runtime format");
            }
            int count = input.readInt();
            if (count < 0 || count > 65535) {
                throw new IllegalStateException("Invalid packed runtime entry count");
            }
            List<Entry> entries = new ArrayList<>(count);
            long bytes = 0;
            for (int index = 0; index < count; index++) {
                String name = input.readUTF();
                int size = input.readInt();
                int head = input.readInt();
                bytes += size;
                if (size < 0 || bytes > payload.length || head < 0 || head > size) {
                    throw new IllegalStateException("Invalid packed runtime entry: " + name);
                }
                entries.add(new Entry(name, new byte[size], head));
            }
            for (Entry entry : entries) {
                input.readFully(entry.contents(), 0, entry.headSize());
            }
            for (Entry entry : entries) {
                int head = entry.headSize();
                input.readFully(entry.contents(), head, entry.contents().length - head);
            }
            if (input.read() != -1) {
                throw new IllegalStateException("Trailing packed runtime bytes");
            }
            return entries;
        }
    }

    private static byte[] encode(List<Entry> entries) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(CONTAINER_MAGIC);
            output.writeInt(entries.size());
            for (Entry entry : entries) {
                output.writeUTF(entry.name());
                output.writeInt(entry.contents().length);
                output.writeInt(entry.headSize());
            }
            for (Entry entry : entries) {
                output.write(entry.contents(), 0, entry.headSize());
            }
            for (Entry entry : entries) {
                int head = entry.headSize();
                output.write(entry.contents(), head, entry.contents().length - head);
            }
        }
        return bytes.toByteArray();
    }

    private static Comparator<Entry> grouped(int depth) {
        return Comparator.comparing((Entry entry) -> suffix(entry.name())).thenComparing(entry -> prefix(entry.name(), depth));
    }

    /** A logarithmic size bucket, {@code steps} of them per factor of e. */
    private static int bucket(int size, int steps) {
        return (int) (Math.log(size + 1) * steps);
    }

    private static String suffix(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    private static String prefix(String name, int depth) {
        int end = -1;
        for (int index = 0; index < depth; index++) {
            end = name.indexOf('/', end + 1);
            if (end == -1) {
                return name;
            }
        }
        return name.substring(0, end);
    }

    private static byte[] compress(byte[] payload, Path scratch) throws Exception {
        Path output = Files.createTempFile(scratch, "runtime-order-", ".xz");
        try {
            Process encoder;
            try {
                encoder = new ProcessBuilder("xz", "--threads=1", "--memlimit-compress=1GiB", "--stdout",
                    "--lzma2=dict=64MiB,lc=4,lp=0,pb=0,mode=normal,nice=273,mf=bt4,depth=2048")
                    .redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            } catch (java.io.IOException unavailable) {
                return compressWithJava(payload);
            }
            try (var input = encoder.getOutputStream()) {
                input.write(payload);
            }
            if (encoder.waitFor() != 0) {
                throw new IllegalStateException("XZ encoder failed");
            }
            return Files.readAllBytes(output);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private static byte[] compressWithJava(byte[] payload) throws Exception {
        LZMA2Options options = new LZMA2Options(9);
        options.setDictSize(Math.min(options.getDictSize(), payload.length));
        options.setNiceLen(273);
        options.setDepthLimit(2048);
        options.setLcLp(4, 0);
        options.setPb(0);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (XZOutputStream output = new XZOutputStream(bytes, options)) {
            output.write(payload);
        }
        return bytes.toByteArray();
    }

    private static void assertSameEntries(List<Entry> before, List<Entry> after) {
        List<Entry> sortedBefore = before.stream().sorted(Comparator.comparing(Entry::name)).toList();
        List<Entry> sortedAfter = after.stream().sorted(Comparator.comparing(Entry::name)).toList();
        if (sortedBefore.size() != sortedAfter.size()) {
            throw new IllegalStateException("Packed runtime entry count changed");
        }
        for (int index = 0; index < sortedBefore.size(); index++) {
            Entry previous = sortedBefore.get(index);
            Entry current = sortedAfter.get(index);
            if (!previous.name().equals(current.name())
                || previous.headSize() != current.headSize()
                || !Arrays.equals(previous.contents(), current.contents())) {
                throw new IllegalStateException("Packed runtime entry changed: " + previous.name());
            }
        }
    }

    private static void write(ZipFile before, Path output, byte[] runtime, byte[] metadata) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(output))) {
            zip.setLevel(Deflater.BEST_COMPRESSION);
            for (ZipEntry entry : before.stream().toList()) {
                String name = entry.getName();
                byte[] content = switch (name) {
                    case RUNTIME -> runtime;
                    case METADATA -> metadata;
                    default -> read(before, name);
                };
                ZipEntry updated = new ZipEntry(name);
                updated.setTime(entry.getTime());
                updated.setMethod(entry.getMethod());
                if (updated.getMethod() == ZipEntry.STORED) {
                    CRC32 crc = new CRC32();
                    crc.update(content);
                    updated.setSize(content.length);
                    updated.setCrc(crc.getValue());
                }
                zip.putNextEntry(updated);
                zip.write(content);
                zip.closeEntry();
            }
        }
    }
}
