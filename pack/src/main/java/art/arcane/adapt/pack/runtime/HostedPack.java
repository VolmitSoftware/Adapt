package art.arcane.adapt.pack.runtime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

/**
 * The released pack at {@code pack.releaseUrl}: the last copy fetched, kept on disk so a restart has it before the
 * network answers. Fetches block and run off the main thread.
 */
final class HostedPack {
    private static final int CONNECT_MILLIS = 10_000;
    private static final int READ_MILLIS = 30_000;
    private static final int MAX_BYTES = 256 << 20;

    private final URI url;
    private final Path file;
    private volatile byte[] zip;

    HostedPack(URI url, Path file) {
        this.url = url;
        this.file = file;
    }

    URI url() {
        return url;
    }

    /** The last copy fetched, read from disk when none was fetched since start; null when there is none. */
    byte[] zip() {
        byte[] known = zip;
        if (known == null && Files.isRegularFile(file)) {
            try {
                known = Files.readAllBytes(file);
                zip = known;
            } catch (IOException unreadable) {
                return null;
            }
        }
        return known;
    }

    /** Downloads the pack and stores it; true when it differs from the copy held before. */
    boolean fetch() throws IOException {
        URLConnection connection = url.toURL().openConnection();
        connection.setConnectTimeout(CONNECT_MILLIS);
        connection.setReadTimeout(READ_MILLIS);
        if (connection instanceof HttpURLConnection http) {
            http.setInstanceFollowRedirects(true);
            if (http.getResponseCode() != HttpURLConnection.HTTP_OK) {
                http.disconnect();
                throw new IOException(url + " answered HTTP " + http.getResponseCode());
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = connection.getInputStream()) {
            byte[] buffer = new byte[65_536];
            for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
                bytes.write(buffer, 0, read);
                if (bytes.size() > MAX_BYTES) {
                    throw new IOException(url + " is larger than " + (MAX_BYTES >> 20) + " MB");
                }
            }
        }
        byte[] fetched = bytes.toByteArray();
        if (Arrays.equals(fetched, zip())) {
            return false;
        }
        Files.createDirectories(file.getParent());
        Path staged = file.resolveSibling(file.getFileName() + ".part");
        Files.write(staged, fetched);
        Files.move(staged, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        zip = fetched;
        return true;
    }
}
