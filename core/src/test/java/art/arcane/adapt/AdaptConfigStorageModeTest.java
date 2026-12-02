package art.arcane.adapt;

import art.arcane.adapt.AdaptConfig.SqlSettings.Mode;
import art.arcane.adapt.platform.PlatformLog;
import art.arcane.adapt.util.common.io.StorageMigration;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptConfigStorageModeTest {
  private static final String DEFAULT_MODE_LINE = "mode = \"SQLITE\"";
  private static final String DEFAULT_FILE_LINE = "file = \"adapt.db\"";

  @TempDir
  Path storage;

  @Test
  void jsonConfigMovesToSqliteAndKeepsEveryOtherValue() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = false\ntype = \"MYSQL\"", "file = \"data/adapt.db\"");

    String migrated = AdaptConfig.SqlSettings.migrateLegacyKeys(legacy, storage);
    AdaptConfig loaded = TomlCodec.fromToml(migrated, AdaptConfig.class);

    assertThat(loaded.getSql().getMode()).isEqualTo(Mode.SQLITE);
    assertThat(loaded.getSql().getFile()).isEqualTo("adapt.db");
    assertThat(storage.resolve("store")).hasContent("JSON");
    assertThat(TomlCodec.toToml(loaded, "core-config")).isEqualTo(canonical);
  }

  @Test
  void mysqlConfigKeepsMysql() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = true\ntype = \"MYSQL\"", "file = \"data/adapt.db\"")
        .replace("port = 3306", "port = 3307");

    AdaptConfig loaded = TomlCodec.fromToml(AdaptConfig.SqlSettings.migrateLegacyKeys(legacy, storage),
        AdaptConfig.class);

    assertThat(loaded.getSql().getMode()).isEqualTo(Mode.MYSQL);
    assertThat(loaded.getSql().getPort()).isEqualTo(3307);
    assertThat(storage.resolve("store")).hasContent("MYSQL");
  }

  @Test
  void sqliteConfigKeepsSqliteAndItsFile() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = true\ntype = \"SQLITE\"", "file = \"/srv/adapt/profiles.db\"");

    AdaptConfig loaded = TomlCodec.fromToml(AdaptConfig.SqlSettings.migrateLegacyKeys(legacy, storage),
        AdaptConfig.class);

    assertThat(loaded.getSql().getMode()).isEqualTo(Mode.SQLITE);
    assertThat(loaded.getSql().getFile()).isEqualTo("/srv/adapt/profiles.db");
    assertThat(storage.resolve("store")).hasContent("SQLITE");
  }

  @Test
  void currentConfigIsLeftAlone() {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");

    assertThat(AdaptConfig.SqlSettings.migrateLegacyKeys(canonical, storage)).isSameAs(canonical);
    assertThat(storage.resolve("store")).doesNotExist();
  }

  @Test
  void interruptedLegacyUpgradeDoesNotConvertLeftoverJsonOnTheNextBoot() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = true\ntype = \"SQLITE\"", "file = \"data/adapt.db\"");
    Path players = Files.createDirectories(storage.resolve("players"));
    Files.writeString(players.resolve("00000000-0000-0000-0000-000000000001.json"), "{\"stale\":true}");
    Path database = storage.resolve("adapt.db");
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("CREATE TABLE ADAPT_DATA (UUID CHAR(36) NOT NULL UNIQUE, DATA TEXT NOT NULL)");
      statement.executeUpdate("INSERT INTO ADAPT_DATA VALUES ('00000000-0000-0000-0000-000000000001', '{\"live\":true}')");
    }

    String rewritten = AdaptConfig.SqlSettings.migrateLegacyKeys(legacy, storage);
    String nextBoot = AdaptConfig.SqlSettings.migrateLegacyKeys(rewritten, storage);
    StorageMigration.run(TomlCodec.fromToml(nextBoot, AdaptConfig.class), storage);

    assertThat(players.resolve("00000000-0000-0000-0000-000000000001.json")).exists();
    assertThat(storage.resolve("archive")).doesNotExist();
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
         Statement statement = connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT DATA FROM ADAPT_DATA")) {
      assertThat(rows.next()).isTrue();
      assertThat(rows.getString("DATA")).isEqualTo("{\"live\":true}");
    }
  }

  @Test
  void unreadableConfigLoadsFlaggedDefaultsAndKeepsTheFile() throws Exception {
    PlatformLog previousLog = AdaptEnvironment.log();
    Path data = storage.resolve("config");
    Files.createDirectories(data);
    String broken = "language = \"en_US\n[sql]\nmode = \"JSON\"\n";
    Files.writeString(data.resolve("adapt.toml"), broken);
    AdaptEnvironment.install(previousLog, () -> data);
    try {
      AdaptConfig loaded = AdaptConfig.loadConfig(new AdaptConfig(), true);

      assertThat(loaded.isFallback()).isTrue();
      assertThat(data.resolve("adapt.toml")).hasContent(broken);

      Files.writeString(data.resolve("adapt.toml"), TomlCodec.toToml(new AdaptConfig(), "core-config"));
      assertThat(AdaptConfig.loadConfig(new AdaptConfig(), true).isFallback()).isFalse();
    } finally {
      AdaptEnvironment.install(previousLog, () -> null);
    }
  }

  private static String legacy(String canonical, String modeLines, String fileLine) {
    assertThat(canonical).contains(DEFAULT_MODE_LINE).contains(DEFAULT_FILE_LINE);
    return canonical.replace(DEFAULT_MODE_LINE, modeLines).replace(DEFAULT_FILE_LINE, fileLine);
  }
}
