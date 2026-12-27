package art.arcane.adapt.util.common.io;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

/** The database drivers. Bukkit servers ship both; the mod jars carry them as nested libraries. */
enum JdbcDriver {
  SQLITE("org.sqlite.JDBC"),
  MYSQL("com.mysql.cj.jdbc.Driver");

  private final String type;

  JdbcDriver(String type) {
    this.type = type;
  }

  /** Asks the driver itself: DriverManager does not find drivers that a mod loader nests. */
  Connection connect(String url, Properties properties) throws SQLException {
    Driver driver;
    try {
      driver = (Driver) Class.forName(type, true, JdbcDriver.class.getClassLoader()).getDeclaredConstructor().newInstance();
    } catch (ReflectiveOperationException | LinkageError failure) {
      throw new SQLException("Could not start the database driver " + type, failure);
    }
    Connection connection = driver.connect(url, properties);
    if (connection == null) {
      throw new SQLException("The database driver " + type + " refused " + url);
    }
    return connection;
  }
}
