package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptConfig.SqlSettings.Mode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StorageMigrationTest {
  private static final UUID FIRST = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID SECOND = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final String FIRST_JSON = "{\"skillLines\":{\"mining\":{\"xp\":12.5}}}";
  private static final String SECOND_JSON = "{\"name\":\"\\u00e9t\\u00e9\",\"skillLines\":{}}";
  private static final UUID THIRD = UUID.fromString("00000000-0000-0000-0000-000000000003");

  @TempDir
  Path storage;

  @Test
  void jsonConvertsToSqliteAndBackWithBothArchived() throws Exception {
    writeProfiles();

    StorageMigration.run(config(Mode.SQLITE), storage);

    assertThat(storage.resolve("players")).doesNotExist();
    assertThat(storage.resolve("store")).hasContent("SQLITE");
    assertThat(rows(storage.resolve("adapt.db"))).isEqualTo(Map.of(FIRST, FIRST_JSON, SECOND, SECOND_JSON));
    Path jsonArchive = only(storage.resolve("archive"), "json-");
    assertThat(jsonArchive.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);

    StorageMigration.run(config(Mode.JSON), storage);

    assertThat(storage.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(storage.resolve("players").resolve(SECOND + ".json")).hasContent(SECOND_JSON);
    assertThat(storage.resolve("adapt.db")).doesNotExist();
    assertThat(storage.resolve("store")).hasContent("JSON");
    assertThat(rows(only(storage.resolve("archive"), "sqlite-").resolve("adapt.db")))
        .containsEntry(FIRST, FIRST_JSON)
        .hasSize(2);
  }

  @Test
  void failedConversionLeavesTheSourceAndMarker() throws Exception {
    writeProfiles();
    Files.writeString(storage.resolve("blocker"), "not a folder");
    AdaptConfig config = config(Mode.SQLITE);
    set(config.getSql(), "file", "blocker/adapt.db");

    assertThatThrownBy(() -> StorageMigration.run(config, storage)).isInstanceOf(IllegalStateException.class);

    assertThat(storage.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(storage.resolve("archive")).doesNotExist();
    assertThat(storage.resolve("store")).doesNotExist();
  }

  @Test
  void pendingRecoveryFilesBlockConversion() throws Exception {
    writeProfiles();
    Files.writeString(storage.resolve("players").resolve(FIRST + ".json.pending-delete"), "journal");

    assertThatThrownBy(() -> StorageMigration.run(config(Mode.SQLITE), storage))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(".pending-delete");

    assertThat(storage.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(storage.resolve("adapt.db")).doesNotExist();
    assertThat(storage.resolve("store")).doesNotExist();
  }

  @Test
  void markerPreventsPickingUpOtherStores() throws Exception {
    writeProfiles();
    Files.writeString(storage.resolve("store"), "SQLITE\n");

    StorageMigration.run(config(Mode.SQLITE), storage);

    assertThat(storage.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(storage.resolve("adapt.db")).doesNotExist();
    assertThat(storage.resolve("archive")).doesNotExist();
  }

  @Test
  void freshStorageOnlyRecordsTheSelection() {
    StorageMigration.run(config(Mode.SQLITE), storage);

    assertThat(storage.resolve("store")).hasContent("SQLITE");
    assertThat(storage.resolve("adapt.db")).doesNotExist();
  }

  @Test
  void presentSqliteTargetIsArchivedAsReplaced() throws Exception {
    writeProfiles();
    Path database = storage.resolve("adapt.db");
    seed(database, Map.of(THIRD, "{\"old\":true}"));

    StorageMigration.run(config(Mode.SQLITE), storage);

    assertThat(rows(database)).isEqualTo(Map.of(FIRST, FIRST_JSON, SECOND, SECOND_JSON));
    assertThat(rows(only(storage.resolve("archive"), "sqlite-").resolve("adapt.db")))
        .isEqualTo(Map.of(THIRD, "{\"old\":true}"));
    assertThat(only(storage.resolve("archive"), "sqlite-").getFileName().toString()).endsWith("-replaced");
  }

  @Test
  void mysqlTargetOnlyInsertsMissingPlayers() throws Exception {
    String localFirst = profile(1_000L, "local");
    String localSecond = profile(5_000L, "local");
    String localThird = profile(2_000L, "local");
    String networkFirst = profile(9_000L, "network");
    String networkSecond = profile(3_000L, "network");
    Path players = Files.createDirectories(storage.resolve("players"));
    Files.writeString(players.resolve(FIRST + ".json"), localFirst);
    Files.writeString(players.resolve(SECOND + ".json"), localSecond);
    Files.writeString(players.resolve(THIRD + ".json"), localThird);
    Path network = storage.resolveSibling(storage.getFileName() + "-network.db");
    seed(network, Map.of(FIRST, networkFirst, SECOND, networkSecond));

    StorageMigration.run(config(Mode.MYSQL), storage, network(network));

    assertThat(rows(network)).isEqualTo(Map.of(FIRST, networkFirst, SECOND, networkSecond, THIRD, localThird));
    try (Stream<Path> archived = Files.list(storage.resolve("archive"))) {
      assertThat(archived.map((Path entry) -> entry.getFileName().toString()))
          .noneMatch((String name) -> name.startsWith("mysql-"));
    }
    assertThat(only(storage.resolve("archive"), "json-").resolve("players").resolve(SECOND + ".json"))
        .hasContent(localSecond);
    assertThat(storage.resolve("store")).hasContent("MYSQL");
  }

  @Test
  void mysqlReadBackMismatchCommitsNothing() throws Exception {
    writeProfiles();
    Path network = storage.resolveSibling(storage.getFileName() + "-network.db");
    seed(network, Map.of());
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + network);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("CREATE TRIGGER tamper AFTER INSERT ON ADAPT_DATA BEGIN "
          + "UPDATE ADAPT_DATA SET DATA = 'tampered' WHERE UUID = NEW.UUID; END");
    }

    assertThatThrownBy(() -> StorageMigration.run(config(Mode.MYSQL), storage, network(network)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("did not read back");

    assertThat(rows(network)).isEmpty();
    assertThat(storage.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(storage.resolve("archive")).doesNotExist();
    assertThat(storage.resolve("store")).doesNotExist();
  }

  @Test
  void fallbackConfigNeverConverts() throws Exception {
    writeProfiles();
    Files.writeString(storage.resolve("store"), "JSON\n");
    AdaptConfig config = config(Mode.SQLITE);
    Field fallback = AdaptConfig.class.getDeclaredField("fallback");
    fallback.setAccessible(true);
    fallback.setBoolean(config, true);

    assertThatThrownBy(() -> StorageMigration.run(config, storage))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("adapt.toml");

    assertThat(storage.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(storage.resolve("adapt.db")).doesNotExist();
    assertThat(storage.resolve("archive")).doesNotExist();
    assertThat(storage.resolve("store")).hasContent("JSON");
  }

  @Test
  void relocateMovesEntriesAndKeepsExistingOnes() throws Exception {
    Path legacy = storage.resolve("config").resolve("data");
    Path world = storage.resolve("world").resolve("adapt");
    Files.createDirectories(legacy.resolve("players"));
    Files.writeString(legacy.resolve("players").resolve(FIRST + ".json"), FIRST_JSON);
    Files.writeString(legacy.resolve("server-data.json"), "old");
    Files.createDirectories(world);
    Files.writeString(world.resolve("server-data.json"), "new");

    StorageMigration.relocate(legacy, world);

    assertThat(world.resolve("players").resolve(FIRST + ".json")).hasContent(FIRST_JSON);
    assertThat(world.resolve("server-data.json")).hasContent("new");
    assertThat(legacy.resolve("server-data.json")).hasContent("old");
    assertThat(legacy.resolve("players")).doesNotExist();

    Files.delete(legacy.resolve("server-data.json"));
    StorageMigration.relocate(legacy, world);
    assertThat(legacy).doesNotExist();
  }

  private void writeProfiles() throws IOException {
    Path players = Files.createDirectories(storage.resolve("players"));
    Files.writeString(players.resolve(FIRST + ".json"), FIRST_JSON, StandardCharsets.UTF_8);
    Files.writeString(players.resolve(SECOND + ".json"), SECOND_JSON, StandardCharsets.UTF_8);
    Files.writeString(players.resolve("notes.txt"), "kept with the archive");
  }

  private static AdaptConfig config(Mode mode) {
    AdaptConfig config = new AdaptConfig();
    try {
      set(config.getSql(), "mode", mode);
    } catch (ReflectiveOperationException failure) {
      throw new IllegalStateException(failure);
    }
    return config;
  }

  private static void set(Object target, String name, Object value) throws ReflectiveOperationException {
    Field field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  private static Path only(Path folder, String prefix) throws IOException {
    try (Stream<Path> entries = Files.list(folder)) {
      List<Path> matches = entries.filter((Path entry) -> entry.getFileName().toString().startsWith(prefix)).toList();
      assertThat(matches).hasSize(1);
      return matches.get(0);
    }
  }

  private static String profile(long lastLogout, String origin) {
    return "{\"origin\":\"" + origin + "\",\"lastLogin\":0,\"lastLogout\":" + lastLogout + "}";
  }

  private static StorageMigration.Network network(Path database) {
    return new StorageMigration.Network(SqliteDialect.INSTANCE,
        () -> SqliteDialect.open(database, AdaptConfig.SqlSettings.JournalMode.DELETE));
  }

  private static void seed(Path database, Map<UUID, String> rows) throws Exception {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate(SqliteDialect.INSTANCE.createDataTable());
      statement.executeUpdate(SqliteDialect.INSTANCE.createFenceTable());
      for (Map.Entry<UUID, String> row : rows.entrySet()) {
        try (PreparedStatement insert = connection.prepareStatement(
            "INSERT INTO ADAPT_DATA (UUID, DATA) VALUES(?, ?)")) {
          insert.setString(1, row.getKey().toString());
          insert.setString(2, row.getValue());
          insert.executeUpdate();
        }
      }
    }
  }

  private static Map<UUID, String> rows(Path database) throws Exception {
    Map<UUID, String> rows = new HashMap<>();
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
         Statement statement = connection.createStatement();
         ResultSet result = statement.executeQuery("SELECT UUID, DATA FROM ADAPT_DATA")) {
      while (result.next()) {
        rows.put(UUID.fromString(result.getString("UUID")), result.getString("DATA"));
      }
    }
    return rows;
  }
}
