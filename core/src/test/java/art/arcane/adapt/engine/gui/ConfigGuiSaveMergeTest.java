package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.config.ConfigHotload;
import art.arcane.adapt.util.config.TomlCodec;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A menu edit saved while adapt.toml holds an edit the watcher has not applied yet keeps that edit: only the edited key
 * changes on disk, and the live config ends up with both.
 */
class ConfigGuiSaveMergeTest extends AdaptTestBase {
  private static final long OBSERVE_MILLIS = 1_000L;

  private AdaptConfig previousConfig;
  private File adaptToml;
  private String original;

  @BeforeEach
  void installLiveConfig() throws Exception {
    Field configField = field(AdaptConfig.class, "config");
    previousConfig = (AdaptConfig) configField.get(null);
    AdaptConfig live = new AdaptConfig();
    configField.set(null, live);
    adaptToml = new File(dataFolder, "adapt.toml");
    original = TomlCodec.toToml(live, "core-config");
    assertThat(original).contains("experienceMaxLevel = 1000").contains("guiBackButton = true");
  }

  @AfterEach
  void restoreLiveConfig() throws Exception {
    field(AdaptConfig.class, "config").set(null, previousConfig);
  }

  @Test
  void aMenuEditKeepsANewerDiskEditTheLiveConfigHasNotLoaded() throws Exception {
    writeDisk(original.replace("experienceMaxLevel = 1000", "experienceMaxLevel = 1300"));

    assertThat(ConfigGui.applyAndSave((PlayerRef) null, "core.guiBackButton", false)).isTrue();

    String disk = Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8);
    assertThat(disk).contains("experienceMaxLevel = 1300").contains("guiBackButton = false");
    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1300);
    assertThat(AdaptConfig.get().isGuiBackButton()).isFalse();
  }

  @Test
  void aMenuEditOfTheSameKeyWinsOverTheUnloadedDiskEdit() throws Exception {
    writeDisk(original.replace("experienceMaxLevel = 1000", "experienceMaxLevel = 1300"));

    assertThat(ConfigGui.applyAndSave((PlayerRef) null, "core.experienceMaxLevel", 1200)).isTrue();

    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8)).contains("experienceMaxLevel = 1200");
    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1200);
  }

  @Test
  void aMenuEditLeavesAFileThatDoesNotParseAlone() throws Exception {
    String broken = original + "\n[unterminated\n";
    writeDisk(broken);

    assertThat(ConfigGui.applyAndSave((PlayerRef) null, "core.guiBackButton", false)).isFalse();

    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8)).isEqualTo(broken);
    assertThat(AdaptConfig.get().isGuiBackButton()).isTrue();
  }

  @Test
  void theWatcherDoesNotReloadAMenuSaveBack() throws Exception {
    writeDisk(original);
    ConfigHotload hotload = core.getHotload();
    field(ConfigHotload.class, "adaptConfigFile").set(hotload, adaptToml);
    ConfigHotloadEngine engine = (ConfigHotloadEngine) field(ConfigHotload.class, "hotloadEngine").get(hotload);
    engine.configure(100L, 100L, List.of(adaptToml), List.of());
    try {
      assertThat(ConfigGui.applyAndSave((PlayerRef) null, "core.guiBackButton", false)).isTrue();

      Set<File> touched = new HashSet<>();
      long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(OBSERVE_MILLIS);
      while (System.nanoTime() < deadline) {
        for (ConfigHotloadEngine.StableContentSnapshot snapshot : engine.pollTouchedSnapshots()) {
          touched.add(snapshot.file());
        }
        Thread.sleep(25L);
      }
      assertThat(touched).isEmpty();
    } finally {
      engine.clear();
    }
  }

  private void writeDisk(String content) throws Exception {
    Files.writeString(adaptToml.toPath(), content, StandardCharsets.UTF_8);
  }

  private static Field field(Class<?> owner, String name) throws Exception {
    Field field = owner.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }
}
