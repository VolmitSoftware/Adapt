package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JdbcDriverTest {
  @TempDir
  Path folder;

  @Test
  void sqliteOpensADatabase() throws Exception {
    try (Connection connection = JdbcDriver.SQLITE.connect("jdbc:sqlite:" + folder.resolve("adapt.db"), new Properties());
         Statement statement = connection.createStatement();
         ResultSet rows = statement.executeQuery("SELECT sqlite_version()")) {
      assertThat(rows.next()).isTrue();
      assertThat(rows.getString(1)).isNotBlank();
    }
  }

  /** Mod loaders keep nested libraries out of the class loader DriverManager searches. */
  @Test
  void mysqlIsReachedWithoutDriverManager() throws Exception {
    List<Driver> registered = Collections.list(DriverManager.getDrivers());
    for (Driver driver : registered) {
      DriverManager.deregisterDriver(driver);
    }
    try {
      AdaptConfig.SqlSettings settings = mock(AdaptConfig.SqlSettings.class);
      when(settings.getHost()).thenReturn("127.0.0.1");
      when(settings.getPort()).thenReturn(closedPort());
      when(settings.getDatabase()).thenReturn("adapt");
      when(settings.getUsername()).thenReturn("user");
      when(settings.getPassword()).thenReturn("password");
      AdaptConfig config = mock(AdaptConfig.class);
      when(config.getSql()).thenReturn(settings);

      Throwable failure = catchThrowable(() -> MySqlDialect.INSTANCE.open(config));

      assertThat(failure).isInstanceOf(SQLException.class).hasMessageContaining("Communications link failure");
    } finally {
      for (Driver driver : registered) {
        DriverManager.registerDriver(driver);
      }
    }
  }

  @Test
  void anAddressTheDriverDoesNotKnowIsRefused() {
    assertThatThrownBy(() -> JdbcDriver.SQLITE.connect("jdbc:mysql://localhost/adapt", new Properties()))
        .isInstanceOf(SQLException.class).hasMessageContaining("jdbc:mysql://localhost/adapt");
  }

  private static int closedPort() throws Exception {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      return socket.getLocalPort();
    }
  }
}
