package art.arcane.adapt;

import art.arcane.adapt.AdaptConfig.SqlSettings.Mode;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptConfigStorageModeTest {
  private static final String DEFAULT_MODE_LINE = "mode = \"SQLITE\"";
  private static final String DEFAULT_FILE_LINE = "file = \"adapt.db\"";

  @AfterEach
  void forgetLegacyMode() throws Exception {
    Field legacy = AdaptConfig.SqlSettings.class.getDeclaredField("legacyMode");
    legacy.setAccessible(true);
    legacy.set(null, null);
  }

  @Test
  void jsonConfigMovesToSqliteAndKeepsEveryOtherValue() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = false\ntype = \"MYSQL\"", "file = \"data/adapt.db\"");

    String migrated = AdaptConfig.SqlSettings.migrateLegacyKeys(legacy);
    AdaptConfig loaded = TomlCodec.fromToml(migrated, AdaptConfig.class);

    assertThat(loaded.getSql().getMode()).isEqualTo(Mode.SQLITE);
    assertThat(loaded.getSql().getFile()).isEqualTo("adapt.db");
    assertThat(AdaptConfig.SqlSettings.legacyMode()).isEqualTo(Mode.JSON);
    assertThat(TomlCodec.toToml(loaded, "core-config")).isEqualTo(canonical);
  }

  @Test
  void mysqlConfigKeepsMysql() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = true\ntype = \"MYSQL\"", "file = \"data/adapt.db\"")
        .replace("port = 3306", "port = 3307");

    AdaptConfig loaded = TomlCodec.fromToml(AdaptConfig.SqlSettings.migrateLegacyKeys(legacy), AdaptConfig.class);

    assertThat(loaded.getSql().getMode()).isEqualTo(Mode.MYSQL);
    assertThat(loaded.getSql().getPort()).isEqualTo(3307);
    assertThat(AdaptConfig.SqlSettings.legacyMode()).isEqualTo(Mode.MYSQL);
  }

  @Test
  void sqliteConfigKeepsSqliteAndItsFile() throws Exception {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String legacy = legacy(canonical, "enabled = true\ntype = \"SQLITE\"", "file = \"/srv/adapt/profiles.db\"");

    AdaptConfig loaded = TomlCodec.fromToml(AdaptConfig.SqlSettings.migrateLegacyKeys(legacy), AdaptConfig.class);

    assertThat(loaded.getSql().getMode()).isEqualTo(Mode.SQLITE);
    assertThat(loaded.getSql().getFile()).isEqualTo("/srv/adapt/profiles.db");
    assertThat(AdaptConfig.SqlSettings.legacyMode()).isEqualTo(Mode.SQLITE);
  }

  @Test
  void currentConfigIsLeftAlone() {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");

    assertThat(AdaptConfig.SqlSettings.migrateLegacyKeys(canonical)).isSameAs(canonical);
    assertThat(AdaptConfig.SqlSettings.legacyMode()).isNull();
  }

  private static String legacy(String canonical, String modeLines, String fileLine) {
    assertThat(canonical).contains(DEFAULT_MODE_LINE).contains(DEFAULT_FILE_LINE);
    return canonical.replace(DEFAULT_MODE_LINE, modeLines).replace(DEFAULT_FILE_LINE, fileLine);
  }
}
