package art.arcane.adapt.util.common.io;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class SqliteDriverTest {
  @TempDir
  Path folder;

  @Test
  void driverOnTheClasspathIsUsedWithoutALibraryFile() throws Exception {
    Path libraries = folder.resolve("libraries");

    Driver driver = SqliteDriver.driver(libraries);

    assertThat(driver.getClass().getName()).isEqualTo("org.sqlite.JDBC");
    assertThat(libraries).doesNotExist();
  }

  @Test
  void pinnedDownloadIsTheDriverAdaptIsTestedWith() throws Exception {
    Path jar = classpathJar();

    assertThat(jar.getFileName().toString()).isEqualTo("sqlite-jdbc-" + SqliteDriver.VERSION + ".jar");
    assertThat(sha256(jar)).isEqualTo(SqliteDriver.SHA256);
  }

  @Test
  void verifiedLibraryIsFetchedOnceAndLoadsInItsOwnClassLoader() throws Exception {
    Path source = classpathJar();
    Path target = folder.resolve("libraries").resolve("sqlite-jdbc.jar");

    SqliteDriver.ensureLibrary(target, source.toUri(), sha256(source));
    assertThat(target).hasSameBinaryContentAs(source);
    SqliteDriver.ensureLibrary(target, URI.create("file:///missing/sqlite-jdbc.jar"), sha256(source));

    Driver isolated = SqliteDriver.fromJar(target);
    assertThat(isolated.getClass().getClassLoader()).isNotSameAs(SqliteDriverTest.class.getClassLoader());
    try (Connection connection = isolated.connect("jdbc:sqlite:" + folder.resolve("isolated.db"), new Properties());
         Statement statement = connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT sqlite_version()")) {
      assertThat(rows.next()).isTrue();
      assertThat(rows.getString(1)).isNotBlank();
    }
  }

  @Test
  void libraryWithTheWrongHashIsRejectedAndNotKept() throws Exception {
    Path source = folder.resolve("tampered.jar");
    Files.writeString(source, "not the driver");
    Path target = folder.resolve("libraries").resolve("sqlite-jdbc.jar");

    Throwable failure = catchThrowable(() -> SqliteDriver.ensureLibrary(target, source.toUri(), sha256(classpathJar())));

    assertThat(failure).isInstanceOf(IOException.class).hasMessageContaining("SHA-256");
    assertThat(target).doesNotExist();
    assertThat(target.getParent()).isEmptyDirectory();
  }

  @Test
  void existingLibraryWithTheWrongHashIsReplaced() throws Exception {
    Path source = classpathJar();
    Path target = folder.resolve("libraries").resolve("sqlite-jdbc.jar");
    Files.createDirectories(target.getParent());
    Files.writeString(target, "truncated");

    SqliteDriver.ensureLibrary(target, source.toUri(), sha256(source));

    assertThat(target).hasSameBinaryContentAs(source);
  }

  private static Path classpathJar() throws Exception {
    return Path.of(Class.forName("org.sqlite.JDBC").getProtectionDomain().getCodeSource().getLocation().toURI());
  }

  private static String sha256(Path file) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
  }
}
