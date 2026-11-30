package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SqliteStorageTest {
  @TempDir
  Path folder;

  private AdaptConfig previousConfig;
  private final List<SQLManager> managers = new ArrayList<>();

  @BeforeEach
  void saveConfig() throws Exception {
    Field configField = AdaptConfig.class.getDeclaredField("config");
    configField.setAccessible(true);
    previousConfig = (AdaptConfig) configField.get(null);
  }

  @AfterEach
  void closeAndRestore() throws Exception {
    for (SQLManager manager : managers) {
      manager.closeConnection();
    }
    Field configField = AdaptConfig.class.getDeclaredField("config");
    configField.setAccessible(true);
    configField.set(null, previousConfig);
  }

  @ParameterizedTest
  @EnumSource(AdaptConfig.SqlSettings.JournalMode.class)
  void requestedJournalModeIsAppliedWithFullSynchronous(AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    Path database = folder.resolve("adapt.db");
    SQLManager manager = open(database, mode);

    Connection connection = connection(manager);
    assertThat(pragma(connection, "journal_mode")).isEqualTo(mode.name().toLowerCase(Locale.ROOT));
    assertThat(pragma(connection, "synchronous")).isEqualTo("2");
    assertThat(Integer.parseInt(pragma(connection, "busy_timeout"))).isPositive();
  }

  @ParameterizedTest
  @EnumSource(AdaptConfig.SqlSettings.JournalMode.class)
  void everyStoredKindRoundTrips(AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    Path database = folder.resolve("adapt.db");
    SQLManager manager = open(database, mode);
    UUID player = UUID.randomUUID();

    assertThat(manager.fetchData(player).successful()).isTrue();
    assertThat(manager.fetchData(player).found()).isFalse();

    SQLManager.ClaimResult claim = manager.claimData(player).get(5, TimeUnit.SECONDS);
    assertThat(claim.successful()).isTrue();
    assertThat(claim.found()).isFalse();
    SQLManager.SqlToken token = claim.newToken();

    SQLManager.FencedWriteResult adopted = manager.adoptFencedData(update(player, token, 1L, "{\"v\":1}"));
    assertThat(adopted.status()).isEqualTo(SQLManager.FencedWriteStatus.COMMITTED);
    assertThat(manager.adoptFencedData(update(player, token, 1L, "{\"v\":1}")).status())
        .isEqualTo(SQLManager.FencedWriteStatus.ALREADY_COMMITTED);

    List<SQLManager.FencedWriteResult> written = manager.updateFencedDataBatch(List.of(
        update(player, token, 2L, "{\"v\":2}"),
        update(player, token, 3L, "{\"v\":3}")));
    assertThat(written).extracting(SQLManager.FencedWriteResult::status)
        .containsExactly(SQLManager.FencedWriteStatus.SUPERSEDED, SQLManager.FencedWriteStatus.COMMITTED);
    assertThat(manager.fetchData(player).data()).isEqualTo("{\"v\":3}");
    assertThat(manager.updateFencedDataBatch(List.of(update(player, token, 2L, "{\"v\":2}"))))
        .extracting(SQLManager.FencedWriteResult::status)
        .containsExactly(SQLManager.FencedWriteStatus.SUPERSEDED);

    SQLManager.ClaimResult reclaim = manager.claimData(player).get(5, TimeUnit.SECONDS);
    assertThat(reclaim.committedData()).isEqualTo("{\"v\":3}");
    assertThat(reclaim.previousCommittedSequence()).isEqualTo(3L);
    assertThat(reclaim.effectivePredecessor()).isEqualTo(token);
    assertThat(manager.updateFencedDataBatch(List.of(update(player, token, 4L, "{\"v\":4}"))))
        .extracting(SQLManager.FencedWriteResult::status)
        .containsExactly(SQLManager.FencedWriteStatus.FENCED);

    SQLManager.TokenMutationResult reset = manager.resetFencedData(player, "{}");
    assertThat(reset.successful()).isTrue();
    assertThat(manager.fetchData(player).data()).isEqualTo("{}");
    assertThat(manager.updateFencedDataBatch(List.of(update(player, reset.newToken(), 1L, "{\"v\":5}"))))
        .extracting(SQLManager.FencedWriteResult::status)
        .containsExactly(SQLManager.FencedWriteStatus.COMMITTED);
    assertThat(manager.fetchData(player).data()).isEqualTo("{\"v\":5}");

    SQLManager.TokenMutationResult purge = manager.purgeFencedData(player);
    assertThat(purge.successful()).isTrue();
    assertThat(manager.fetchData(player).found()).isFalse();
    assertThat(manager.fetchData(player).successful()).isTrue();
  }

  @ParameterizedTest
  @EnumSource(AdaptConfig.SqlSettings.JournalMode.class)
  void secondServerOnTheSameFileFencesTheFirst(AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    Path database = folder.resolve("adapt.db");
    SQLManager first = open(database, mode);
    SQLManager second = open(database, mode);
    UUID player = UUID.randomUUID();

    SQLManager.SqlToken firstToken = first.claimData(player).get(5, TimeUnit.SECONDS).newToken();
    assertThat(first.adoptFencedData(update(player, firstToken, 1L, "{\"owner\":1}")).successful()).isTrue();

    SQLManager.ClaimResult handoff = second.claimData(player).get(5, TimeUnit.SECONDS);
    assertThat(handoff.committedData()).isEqualTo("{\"owner\":1}");
    assertThat(first.updateFencedDataBatch(List.of(update(player, firstToken, 2L, "{\"owner\":1,\"late\":true}"))))
        .extracting(SQLManager.FencedWriteResult::status)
        .containsExactly(SQLManager.FencedWriteStatus.FENCED);
    assertThat(second.adoptFencedData(update(player, handoff.newToken(), 1L, "{\"owner\":2}")).successful()).isTrue();
    assertThat(first.fetchData(player).data()).isEqualTo("{\"owner\":2}");
  }

  @ParameterizedTest
  @EnumSource(AdaptConfig.SqlSettings.JournalMode.class)
  void concurrentSavesAndLoadsStayConsistent(AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    Path database = folder.resolve("adapt.db");
    SQLManager manager = open(database, mode);
    int players = 16;
    int saves = 40;
    List<UUID> ids = new ArrayList<>();
    List<SQLManager.SqlToken> tokens = new ArrayList<>();
    for (int index = 0; index < players; index++) {
      UUID id = UUID.randomUUID();
      SQLManager.SqlToken token = manager.claimData(id).get(5, TimeUnit.SECONDS).newToken();
      assertThat(manager.adoptFencedData(update(id, token, 1L, payload(1))).successful()).isTrue();
      ids.add(id);
      tokens.add(token);
    }

    ExecutorService pool = Executors.newFixedThreadPool(6);
    ConcurrentLinkedQueue<String> problems = new ConcurrentLinkedQueue<>();
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<?>> work = new ArrayList<>();
      for (int index = 0; index < players; index++) {
        UUID id = ids.get(index);
        SQLManager.SqlToken token = tokens.get(index);
        work.add(pool.submit(() -> {
          start.await();
          for (long sequence = 2L; sequence <= saves; sequence++) {
            SQLManager.FencedWriteResult result = manager.updateFencedDataBatch(
                List.of(update(id, token, sequence, payload(sequence)))).getFirst();
            if (result.status() != SQLManager.FencedWriteStatus.COMMITTED) {
              problems.add(id + " save " + sequence + " " + result.status());
            }
          }
          return null;
        }));
        work.add(pool.submit(() -> {
          start.await();
          for (int read = 0; read < saves; read++) {
            SQLManager.FetchResult fetched = manager.fetchData(id);
            if (!fetched.found() || !fetched.data().startsWith("{\"sequence\":")) {
              problems.add(id + " load " + fetched);
            }
          }
          return null;
        }));
      }
      start.countDown();
      for (Future<?> future : work) {
        future.get(60, TimeUnit.SECONDS);
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(problems).isEmpty();
    for (UUID id : ids) {
      assertThat(manager.fetchData(id).data()).isEqualTo(payload(saves));
    }
  }

  @ParameterizedTest
  @EnumSource(AdaptConfig.SqlSettings.JournalMode.class)
  void committedDataSurvivesAnUncleanClose(AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    Path database = folder.resolve("live").resolve("adapt.db");
    Files.createDirectories(database.getParent());
    SQLManager running = open(database, mode);
    UUID player = UUID.randomUUID();
    SQLManager.SqlToken token = running.claimData(player).get(5, TimeUnit.SECONDS).newToken();
    assertThat(running.adoptFencedData(update(player, token, 1L, "{\"saved\":true}")).successful()).isTrue();

    Path crashed = folder.resolve("crashed");
    Files.createDirectories(crashed);
    for (String suffix : List.of("", "-wal", "-shm", "-journal")) {
      Path source = database.resolveSibling(database.getFileName() + suffix);
      if (Files.exists(source)) {
        Files.copy(source, crashed.resolve(database.getFileName() + suffix));
      }
    }

    SQLManager restarted = open(crashed.resolve("adapt.db"), mode);
    assertThat(restarted.fetchData(player).data()).isEqualTo("{\"saved\":true}");
    SQLManager.ClaimResult claim = restarted.claimData(player).get(5, TimeUnit.SECONDS);
    assertThat(claim.previousCommittedSequence()).isEqualTo(1L);
    assertThat(claim.effectivePredecessor()).isEqualTo(token);
  }

  @ParameterizedTest
  @EnumSource(value = AdaptConfig.SqlSettings.JournalMode.class, names = {"DELETE", "TRUNCATE"})
  void rollbackJournalModesLeaveNoWalOrSharedMemoryFiles(AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    Path database = folder.resolve("adapt.db");
    SQLManager wal = open(database, AdaptConfig.SqlSettings.JournalMode.WAL);
    UUID player = UUID.randomUUID();
    SQLManager.SqlToken token = wal.claimData(player).get(5, TimeUnit.SECONDS).newToken();
    assertThat(wal.adoptFencedData(update(player, token, 1L, "{\"v\":1}")).successful()).isTrue();
    wal.closeConnection();
    managers.remove(wal);

    SQLManager rollback = open(database, mode);
    assertThat(rollback.fetchData(player).data()).isEqualTo("{\"v\":1}");
    assertThat(rollback.updateFencedDataBatch(List.of(update(player, token, 2L, "{\"v\":2}"))))
        .extracting(SQLManager.FencedWriteResult::status)
        .containsExactly(SQLManager.FencedWriteStatus.COMMITTED);

    assertThat(database.resolveSibling("adapt.db-wal")).doesNotExist();
    assertThat(database.resolveSibling("adapt.db-shm")).doesNotExist();
    assertThat(pragma(connection(rollback), "journal_mode")).isEqualTo(mode.name().toLowerCase(Locale.ROOT));
    try (Connection outside = DriverManager.getConnection("jdbc:sqlite:" + database)) {
      assertThat(pragma(outside, "journal_mode")).isNotEqualTo("wal");
    }
  }

  @Test
  void relativeFileResolvesInsideTheDataFolder() {
    Path resolved = SqliteDialect.databaseFile(folder, "data/adapt.db");
    assertThat(resolved).isEqualTo(folder.resolve("data").resolve("adapt.db"));
    Path absolute = folder.resolve("elsewhere.db").toAbsolutePath();
    assertThat(SqliteDialect.databaseFile(folder, absolute.toString())).isEqualTo(absolute);
  }

  private SQLManager open(Path database, AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    install(database, mode);
    SQLManager manager = new SQLManager();
    managers.add(manager);
    assertThat(manager.establishConnection()).isTrue();
    return manager;
  }

  private static void install(Path database, AdaptConfig.SqlSettings.JournalMode mode) throws Exception {
    AdaptConfig config = new AdaptConfig();
    AdaptConfig.SqlSettings sql = config.getSql();
    set(sql, "enabled", true);
    set(sql, "type", AdaptConfig.SqlSettings.Type.SQLITE);
    set(sql, "file", database.toAbsolutePath().toString());
    set(sql, "journalMode", mode);
    Field configField = AdaptConfig.class.getDeclaredField("config");
    configField.setAccessible(true);
    configField.set(null, config);
  }

  private static void set(Object target, String name, Object value) throws Exception {
    Field field = target.getClass().getDeclaredField(name);
    field.setAccessible(true);
    field.set(target, value);
  }

  private static Connection connection(SQLManager manager) throws Exception {
    Field field = SQLManager.class.getDeclaredField("connection");
    field.setAccessible(true);
    return (Connection) field.get(manager);
  }

  private static String pragma(Connection connection, String name) throws SQLException {
    try (Statement statement = connection.createStatement();
         ResultSet rows = statement.executeQuery("PRAGMA " + name)) {
      assertThat(rows.next()).isTrue();
      return rows.getString(1);
    }
  }

  private static SQLManager.FencedDataUpdate update(UUID player, SQLManager.SqlToken token, long sequence, String data) {
    return new SQLManager.FencedDataUpdate(player, token.ownerToken().toString(), token.epoch(), sequence, data);
  }

  private static String payload(long sequence) {
    return "{\"sequence\":" + sequence + "}";
  }
}
