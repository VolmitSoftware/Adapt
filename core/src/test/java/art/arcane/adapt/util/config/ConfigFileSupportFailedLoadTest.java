package art.arcane.adapt.util.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigFileSupportFailedLoadTest {
  @TempDir
  Path temporaryDirectory;

  @Test
  void anUnparseableConfigGivesDefaultsAndKeepsItsBytes() throws IOException {
    Path configPath = temporaryDirectory.resolve("adapt.toml");
    String raw = "count = 7\nenabled = tru\n[broken\n";
    Files.writeString(configPath, raw);

    TestConfig loaded = ConfigFileSupport.load(configPath.toFile(), null, TestConfig.class, new TestConfig(), true,
        "core-config", "unused", null, true);

    assertThat(loaded.count).isEqualTo(3);
    assertThat(Files.readString(configPath)).isEqualTo(raw);
  }

  @Test
  void aConfigThatFailsValidationGivesDefaultsAndKeepsItsBytes() throws IOException {
    Path configPath = temporaryDirectory.resolve("skill.toml");
    String raw = "# a hand edit\ncount = -1\nenabled = true\n";
    Files.writeString(configPath, raw);

    TestConfig loaded = ConfigFileSupport.load(configPath.toFile(), null, TestConfig.class, new TestConfig(), true,
        "skill:test", "unused", (TestConfig config) -> {
          if (config.count < 0) {
            throw new IllegalArgumentException("count must not be negative");
          }
        }, true);

    assertThat(loaded.count).isEqualTo(3);
    assertThat(Files.readString(configPath)).isEqualTo(raw);
  }

  public static final class TestConfig {
    public boolean enabled;
    public int count = 3;

    public TestConfig() {
    }
  }
}
