package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptEnvironment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Properties;

/**
 * A local SQLite file. Every transaction begins IMMEDIATE, which takes the file's write lock up front, so claims from
 * two processes on one file serialize the way InnoDB row locks do and no row lock clause is needed. Commits sync to
 * disk in every journal mode.
 */
final class SqliteDialect implements SqlDialect {
  static final SqliteDialect INSTANCE = new SqliteDialect();
  static final int BUSY_TIMEOUT_MILLIS = 5_000;
  private static final String CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME
      + " (UUID CHAR(36) NOT NULL UNIQUE, DATA TEXT NOT NULL)";
  private static final String CREATE_FENCE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + FENCE_TABLE_NAME
      + " (UUID CHAR(36) NOT NULL PRIMARY KEY,"
      + " OWNER_TOKEN CHAR(36) NOT NULL,"
      + " FENCE_EPOCH BIGINT NOT NULL, COMMITTED_SEQUENCE BIGINT NOT NULL,"
      + " OWNER_ADOPTED BOOLEAN NOT NULL,"
      + " ADOPT_FROM_TOKEN CHAR(36) NULL,"
      + " ADOPT_FROM_EPOCH BIGINT NULL)";
  private static final String UPSERT_QUERY = "INSERT INTO " + TABLE_NAME
      + " (UUID, DATA) VALUES(?, ?) ON CONFLICT(UUID) DO UPDATE SET DATA=?";
  private static final String ENSURE_FENCE_QUERY = "INSERT INTO " + FENCE_TABLE_NAME
      + " (UUID, OWNER_TOKEN, FENCE_EPOCH, COMMITTED_SEQUENCE, OWNER_ADOPTED,"
      + " ADOPT_FROM_TOKEN, ADOPT_FROM_EPOCH)"
      + " VALUES(?, '" + ZERO_OWNER_TOKEN + "', 0, 0, TRUE, NULL, NULL)"
      + " ON CONFLICT(UUID) DO NOTHING";

  private SqliteDialect() {
  }

  /** {@code file} below {@code storage}, or as given when absolute. */
  static Path databaseFile(Path storage, String file) {
    Path configured = Path.of(file);
    if (configured.isAbsolute() || storage == null) {
      return configured.toAbsolutePath().normalize();
    }
    return storage.resolve(configured).toAbsolutePath().normalize();
  }

  /** The database file the config names. */
  static Path databaseFile(AdaptConfig config) {
    return databaseFile(AdaptEnvironment.storageDirectory(), config.getSql().getFile());
  }

  @Override
  public Connection open(AdaptConfig config) throws SQLException {
    return open(databaseFile(config), config.getSql().getJournalMode());
  }

  /** Opens {@code database} with the pragmas every Adapt connection uses. */
  static Connection open(Path database, AdaptConfig.SqlSettings.JournalMode journalMode) throws SQLException {
    Path dataFolder = AdaptEnvironment.dataDirectory();
    try {
      Files.createDirectories(database.getParent());
    } catch (IOException failure) {
      throw new SQLException("Could not create the folder for " + database, failure);
    }
    Driver driver = SqliteDriver.driver(dataFolder == null ? null : dataFolder.resolve("libraries"));
    Properties properties = new Properties();
    properties.setProperty("transaction_mode", "IMMEDIATE");
    Connection connection = driver.connect("jdbc:sqlite:" + database, properties);
    if (connection == null) {
      throw new SQLException("The SQLite driver refused " + database);
    }
    try {
      applyPragmas(connection, journalMode, database);
      return connection;
    } catch (SQLException failure) {
      try {
        connection.close();
      } catch (SQLException closeFailure) {
        failure.addSuppressed(closeFailure);
      }
      throw failure;
    }
  }

  private static void applyPragmas(Connection connection, AdaptConfig.SqlSettings.JournalMode mode, Path database)
      throws SQLException {
    String requested = mode.name().toLowerCase(Locale.ROOT);
    try (Statement statement = connection.createStatement()) {
      statement.execute("PRAGMA busy_timeout=" + BUSY_TIMEOUT_MILLIS);
      String applied;
      try (ResultSet result = statement.executeQuery("PRAGMA journal_mode=" + requested)) {
        applied = result.next() ? result.getString(1) : null;
      }
      if (applied == null || !requested.equalsIgnoreCase(applied)) {
        throw new SQLException("SQLite kept journal mode " + applied + " for " + database + " instead of "
            + requested + ". Stop every other program using the file, or pick another sql.journalMode.");
      }
      statement.execute("PRAGMA synchronous=FULL");
    }
  }

  @Override
  public String createDataTable() {
    return CREATE_TABLE_QUERY;
  }

  @Override
  public String createFenceTable() {
    return CREATE_FENCE_TABLE_QUERY;
  }

  @Override
  public void verifyTables(Statement statement) {
  }

  @Override
  public String upsertData() {
    return UPSERT_QUERY;
  }

  @Override
  public String ensureFence() {
    return ENSURE_FENCE_QUERY;
  }

  @Override
  public String lockClause() {
    return "";
  }
}
