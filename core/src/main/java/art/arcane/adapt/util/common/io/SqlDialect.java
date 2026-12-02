package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** What differs between the databases {@link SQLManager} stores player data in; the tables and fencing are shared. */
interface SqlDialect {
  String TABLE_NAME = "ADAPT_DATA";
  String FENCE_TABLE_NAME = "ADAPT_DATA_FENCE";
  String ZERO_OWNER_TOKEN = "00000000-0000-0000-0000-000000000000";

  static SqlDialect of(AdaptConfig.SqlSettings.Mode mode) {
    return mode == AdaptConfig.SqlSettings.Mode.SQLITE ? SqliteDialect.INSTANCE : MySqlDialect.INSTANCE;
  }

  /** Opens and prepares a connection; the caller validates it and creates the tables. */
  Connection open(AdaptConfig config) throws SQLException;

  String createDataTable();

  String createFenceTable();

  /** Checks the tables after creation; runs on the statement that created them. */
  void verifyTables(Statement statement) throws SQLException;

  /** Inserts or replaces a profile; binds UUID, DATA, DATA. */
  String upsertData();

  /** Adds a zero-owner fence row unless one exists; binds UUID. */
  String ensureFence();

  /** Appended to the fence row read inside a transaction so concurrent claims on other servers wait. */
  String lockClause();
}
