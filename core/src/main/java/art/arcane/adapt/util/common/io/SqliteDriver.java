package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptEnvironment;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.HexFormat;

/**
 * The Xerial SQLite JDBC driver. Bukkit servers ship it, so it is taken from the class path when present. Mod servers
 * do not: there the pinned release is fetched once from Maven Central into {@code libraries/}, checked against its
 * SHA-256, and loaded in its own class loader, which stays loaded for the life of the JVM because the driver's native
 * library can belong to only one loader.
 */
final class SqliteDriver {
  static final String VERSION = "3.49.1.0";
  static final String SHA256 = "5c8609d2ca341deb8c6f71778974b5ba4995c7d32d7c7c89d9392a3e72c39291";
  private static final String DRIVER_CLASS = "org.sqlite.JDBC";
  private static final String JAR_NAME = "sqlite-jdbc-" + VERSION + ".jar";
  private static final URI SOURCE = URI.create(
      "https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/" + VERSION + "/" + JAR_NAME);
  private static final int CONNECT_TIMEOUT_MILLIS = 10_000;
  private static final int READ_TIMEOUT_MILLIS = 60_000;
  private static Driver loaded;

  private SqliteDriver() {
  }

  /** The driver on the class path, else the pinned release from {@code libraries}, fetched when missing or damaged. */
  static synchronized Driver driver(Path libraries) throws SQLException {
    if (loaded != null) {
      return loaded;
    }
    try {
      loaded = instantiate(Class.forName(DRIVER_CLASS, true, SqliteDriver.class.getClassLoader()));
      return loaded;
    } catch (ClassNotFoundException missing) {
      if (libraries == null) {
        throw new SQLException("The SQLite driver is not on the class path and Adapt has no data folder to fetch it into");
      }
    }
    Path jar = libraries.resolve(JAR_NAME);
    try {
      if (!matches(jar, SHA256)) {
        AdaptEnvironment.info("Fetching the SQLite driver " + VERSION + " into " + jar);
      }
      ensureLibrary(jar, SOURCE, SHA256);
    } catch (IOException failure) {
      throw new SQLException("Could not fetch the SQLite driver from " + SOURCE + ". Place " + JAR_NAME
          + " (SHA-256 " + SHA256 + ") at " + jar + " and restart.", failure);
    }
    loaded = fromJar(jar);
    return loaded;
  }

  /** Leaves {@code target} alone when it already has {@code sha256}; otherwise copies {@code source} there and checks it. */
  static void ensureLibrary(Path target, URI source, String sha256) throws IOException {
    if (matches(target, sha256)) {
      return;
    }
    Path folder = target.toAbsolutePath().getParent();
    Files.createDirectories(folder);
    Path temporary = Files.createTempFile(folder, target.getFileName().toString(), ".part");
    try {
      String actual;
      try (InputStream input = open(source)) {
        actual = copyHashed(input, temporary);
      }
      if (!actual.equalsIgnoreCase(sha256)) {
        throw new IOException(source + " has SHA-256 " + actual + ", expected " + sha256);
      }
      try {
        Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException unsupported) {
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  /** The driver in {@code jar}, loaded apart from every other class loader so another mod's copy cannot mix in. */
  static Driver fromJar(Path jar) throws SQLException {
    URLClassLoader loader;
    try {
      loader = new URLClassLoader(new URL[] {jar.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
    } catch (MalformedURLException failure) {
      throw new SQLException("Invalid SQLite driver path " + jar, failure);
    }
    try {
      return instantiate(Class.forName(DRIVER_CLASS, true, loader));
    } catch (ClassNotFoundException | SQLException failure) {
      try {
        loader.close();
      } catch (IOException closeFailure) {
        failure.addSuppressed(closeFailure);
      }
      throw new SQLException(jar + " does not hold the SQLite driver", failure);
    }
  }

  private static Driver instantiate(Class<?> type) throws SQLException {
    try {
      return (Driver) type.getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException | ClassCastException | LinkageError failure) {
      throw new SQLException("Could not start the SQLite driver", failure);
    }
  }

  private static InputStream open(URI source) throws IOException {
    URLConnection connection = source.toURL().openConnection();
    connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
    connection.setReadTimeout(READ_TIMEOUT_MILLIS);
    if (connection instanceof HttpURLConnection http) {
      http.setInstanceFollowRedirects(true);
      int status = http.getResponseCode();
      if (status != HttpURLConnection.HTTP_OK) {
        http.disconnect();
        throw new IOException(source + " answered HTTP " + status);
      }
    }
    return connection.getInputStream();
  }

  private static boolean matches(Path file, String sha256) throws IOException {
    if (!Files.isRegularFile(file)) {
      return false;
    }
    try (InputStream input = Files.newInputStream(file)) {
      return copyHashed(input, null).equalsIgnoreCase(sha256);
    }
  }

  private static String copyHashed(InputStream input, Path target) throws IOException {
    MessageDigest digest;
    try {
      digest = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException missing) {
      throw new IOException("SHA-256 is unavailable", missing);
    }
    try (DigestInputStream hashed = new DigestInputStream(input, digest)) {
      if (target == null) {
        hashed.transferTo(OutputStream.nullOutputStream());
      } else {
        Files.copy(hashed, target, StandardCopyOption.REPLACE_EXISTING);
      }
    }
    return HexFormat.of().formatHex(digest.digest());
  }
}
