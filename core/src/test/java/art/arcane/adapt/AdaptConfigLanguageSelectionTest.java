package art.arcane.adapt;

import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Switching the server language while adapt.toml holds an edit the watcher has not applied yet keeps that edit: the
 * language is written into the file's content, and the live config ends up with both.
 */
class AdaptConfigLanguageSelectionTest extends AdaptTestBase {
  private AdaptConfig previousConfig;
  private File adaptToml;
  private String original;

  @BeforeEach
  void installLiveConfig() throws Exception {
    previousConfig = (AdaptConfig) configField().get(null);
    AdaptConfig live = new AdaptConfig();
    configField().set(null, live);
    adaptToml = new File(dataFolder, "adapt.toml");
    original = TomlCodec.toToml(live, "core-config");
    assertThat(original).contains("experienceMaxLevel = 1000").contains("language = \"en_US\"");
  }

  @AfterEach
  void restoreLiveConfig() throws Exception {
    configField().set(null, previousConfig);
  }

  @Test
  void aLanguageSwitchKeepsANewerDiskEditTheLiveConfigHasNotLoaded() throws Exception {
    writeDisk(original.replace("experienceMaxLevel = 1000", "experienceMaxLevel = 1300"));

    AdaptConfig.selectLanguage("fi_FI");

    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8))
        .contains("experienceMaxLevel = 1300")
        .contains("language = \"fi_FI\"");
    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1300);
    assertThat(AdaptConfig.get().getLanguage()).isEqualTo("fi_FI");
  }

  @Test
  void aLanguageSwitchLeavesAFileThatDoesNotParseAlone() throws Exception {
    String broken = original + "\n[unterminated\n";
    writeDisk(broken);

    assertThatThrownBy(() -> AdaptConfig.selectLanguage("fi_FI")).isInstanceOf(IOException.class);

    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8)).isEqualTo(broken);
    assertThat(AdaptConfig.get().getLanguage()).isEqualTo("en_US");
  }

  private void writeDisk(String content) throws IOException {
    Files.writeString(adaptToml.toPath(), content, StandardCharsets.UTF_8);
  }

  private static Field configField() throws NoSuchFieldException {
    Field field = AdaptConfig.class.getDeclaredField("config");
    field.setAccessible(true);
    return field;
  }
}
