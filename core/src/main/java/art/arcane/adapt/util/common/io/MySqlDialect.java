package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

/** MySQL-compatible servers with InnoDB tables, so fence rows lock with {@code FOR UPDATE}. */
final class MySqlDialect implements SqlDialect {
  static final MySqlDialect INSTANCE = new MySqlDialect();
  private static final String CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME
      + " (UUID CHAR(36) NOT NULL UNIQUE, DATA MEDIUMTEXT NOT NULL) ENGINE=InnoDB";
  private static final String CREATE_FENCE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + FENCE_TABLE_NAME
      + " (UUID CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,"
      + " OWNER_TOKEN CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,"
      + " FENCE_EPOCH BIGINT NOT NULL, COMMITTED_SEQUENCE BIGINT NOT NULL,"
      + " OWNER_ADOPTED BOOLEAN NOT NULL,"
      + " ADOPT_FROM_TOKEN CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,"
      + " ADOPT_FROM_EPOCH BIGINT NULL) ENGINE=InnoDB";
  private static final String VALIDATE_TABLE_ENGINES_QUERY =
      "SELECT TABLE_NAME, ENGINE FROM information_schema.TABLES"
          + " WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('"
          + TABLE_NAME + "', '" + FENCE_TABLE_NAME + "')";
  private static final String UPSERT_QUERY = "INSERT INTO " + TABLE_NAME
      + " (UUID, DATA) VALUES(?, ?) ON DUPLICATE KEY UPDATE DATA=?";
  private static final String ENSURE_FENCE_QUERY = "INSERT INTO " + FENCE_TABLE_NAME
      + " (UUID, OWNER_TOKEN, FENCE_EPOCH, COMMITTED_SEQUENCE, OWNER_ADOPTED,"
      + " ADOPT_FROM_TOKEN, ADOPT_FROM_EPOCH)"
      + " VALUES(?, '" + ZERO_OWNER_TOKEN + "', 0, 0, TRUE, NULL, NULL)"
      + " ON DUPLICATE KEY UPDATE UUID=VALUES(UUID)";

  private MySqlDialect() {
  }

  @Override
  public Connection open(AdaptConfig config) throws SQLException {
    Properties account = new Properties();
    account.setProperty("user", config.getSql().getUsername());
    account.setProperty("password", config.getSql().getPassword());
    return JdbcDriver.MYSQL.connect(url(config), account);
  }

  static String url(AdaptConfig config) {
    long connectTimeout = SQLManager.clampJdbcTimeout(config.getSql().getConnectionTimeout());
    long socketTimeout = SQLManager.clampJdbcTimeout(SQLManager.saturatingDouble(connectTimeout));
    return String.format(
        "jdbc:mysql://%s:%d/%s?connectTimeout=%d&socketTimeout=%d&rewriteBatchedStatements=true",
        config.getSql().getHost(),
        config.getSql().getPort(),
        config.getSql().getDatabase(),
        connectTimeout,
        socketTimeout
    );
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
  public void verifyTables(Statement statement) throws SQLException {
    Set<String> transactionalTables = new HashSet<>();
    try (ResultSet tables = statement.executeQuery(VALIDATE_TABLE_ENGINES_QUERY)) {
      while (tables.next()) {
        String tableName = tables.getString("TABLE_NAME");
        String engine = tables.getString("ENGINE");
        if ("InnoDB".equalsIgnoreCase(engine)) {
          transactionalTables.add(tableName);
        }
      }
    }
    if (!transactionalTables.contains(TABLE_NAME)
        || !transactionalTables.contains(FENCE_TABLE_NAME)) {
      throw new SQLException("Adapt SQL fencing requires InnoDB for ADAPT_DATA and"
          + " ADAPT_DATA_FENCE. Stop the server, back up the database, run"
          + " `ALTER TABLE ADAPT_DATA ENGINE=InnoDB;` and"
          + " `ALTER TABLE ADAPT_DATA_FENCE ENGINE=InnoDB;`, then restart Adapt.");
    }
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
    return " FOR UPDATE";
  }
}
