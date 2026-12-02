package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptConfig.SqlSettings.Mode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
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

  @TempDir
  Path storage;

  @BeforeEach
  void forgetLegacyMode() throws Exception {
    Field legacy = AdaptConfig.SqlSettings.class.getDeclaredField("legacyMode");
    legacy.setAccessible(true);
    legacy.set(null, null);
  }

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
