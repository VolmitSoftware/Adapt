package art.arcane.adapt.engine.component;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigDependentPreferencesTest {
  private static final PlayerPreference<CommonPreferences.Toggle> EXTRA = CommonPreferences.toggle("extra");

  @TempDir
  Path temporaryDirectory;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(temporaryDirectory).build(), List.of());
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void preferencesReadingTheConfigOnItsFirstLoadSeeTheConfigBeingLoadedWithoutReentering() throws IOException {
    write(true);
    TriggerAdaptation adaptation = build();

    TriggerConfig config = adaptation.getConfig();

    assertThat(adaptation.deepest).isEqualTo(1);
    assertThat(config.extraTrigger).isTrue();
    assertThat(config.playerPreferences).containsKey(EXTRA.id());
  }

  @Test
  void aHotloadListsThePreferencesOfTheNewConfig() throws IOException {
    write(false);
    TriggerAdaptation adaptation = build();
    assertThat(adaptation.getConfig().playerPreferences).doesNotContainKey(EXTRA.id());

    write(true);
    assertThat(ComponentHost.of(adaptation).reloadConfigFromDisk(false)).isTrue();

    assertThat(adaptation.getConfig().extraTrigger).isTrue();
    assertThat(adaptation.getConfig().playerPreferences).containsKey(EXTRA.id());
    assertThat(adaptation.deepest).isEqualTo(1);
  }

  private static TriggerAdaptation build() {
    return TestContent.adaptation(Id.adapt("triggered"), TriggerAdaptation::new);
  }

  private static void write(boolean extraTrigger) throws IOException {
    Path file = ComponentHost.of(build()).getConfigFile().toPath();
    Files.createDirectories(file.getParent());
    Files.writeString(file, "enabled = true\nextraTrigger = " + extraTrigger + "\n");
  }

  public static final class TriggerAdaptation extends SimpleAdaptation<TriggerConfig> {
    private static final int REENTRY_LIMIT = 4;
    private int depth;
    private int deepest;

    private TriggerAdaptation() {
      super(Id.adapt("triggered/adaptation"));
      registerConfiguration(TriggerConfig.class);
    }

    @Override
    public List<PlayerPreference<?>> getPlayerPreferences() {
      depth++;
      deepest = Math.max(deepest, depth);
      try {
        if (depth >= REENTRY_LIMIT) {
          throw new IllegalStateException("Preferences re-entered the config load");
        }
        List<PlayerPreference<?>> preferences = new ArrayList<>(2);
        preferences.add(CommonPreferences.ENABLED);
        if (getConfig().extraTrigger) {
          preferences.add(EXTRA);
        }
        return preferences;
      } finally {
        depth--;
      }
    }

    @Override
    public void addStats(int level, StatLines element) {
    }
  }

  public static final class TriggerConfig extends AdaptationConfig {
    boolean extraTrigger;
  }
}
