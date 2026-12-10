package art.arcane.adapt.util.config;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

/**
 * The watcher reads a file on its IO thread and applies that snapshot later on the server thread. An edit that lands in
 * between must win: the older snapshot is never applied over it.
 */
class ConfigHotloadStaleSnapshotTest extends AdaptTestBase {
  private static final long AWAIT_MILLIS = 5_000L;
  private static final long SETTLE_MILLIS = 1_000L;

  private AdaptConfig previousConfig;
  private ConfigHotload hotload;
  private ConfigHotloadEngine engine;
  private Method applyBatch;
  private File adaptToml;
  private String original;

  @BeforeEach
  void startHotloadWithoutWatcherThreads() throws Exception {
    Field configField = field(AdaptConfig.class, "config");
    previousConfig = (AdaptConfig) configField.get(null);
    AdaptConfig config = new AdaptConfig();
    field(AdaptConfig.class, "hotload").setBoolean(config, false);
    configField.set(null, config);
    adaptToml = new File(dataFolder, "adapt.toml");
    original = TomlCodec.toToml(config, "core-config");
    Files.writeString(adaptToml.toPath(), original, StandardCharsets.UTF_8);
    AdaptScheduler scheduler = core.getPlatform().scheduler();
    doAnswer(call -> {
      call.<Runnable>getArgument(0).run();
      return true;
    }).when(scheduler).runGlobal(any(Runnable.class));

    hotload = new ConfigHotload();
    hotload.start();
    engine = (ConfigHotloadEngine) field(ConfigHotload.class, "hotloadEngine").get(hotload);
    engine.configure(100L, 100L, List.of(adaptToml), List.of());
    applyBatch = ConfigHotload.class.getDeclaredMethod("applyConfigChanges", long.class, List.class);
    applyBatch.setAccessible(true);
  }

  @AfterEach
  void stopHotload() throws Exception {
    hotload.stop();
    field(AdaptConfig.class, "config").set(null, previousConfig);
  }

  @Test
  void aSnapshotOvertakenByANewerEditIsNotApplied() throws Exception {
    writeMaxLevel(1100);
    List<ConfigHotloadEngine.StableContentSnapshot> stale = awaitBatch();
    writeMaxLevel(1200);

    applyBatch.invoke(hotload, generation(), stale);

    assertThat(AdaptConfig.get().experienceMaxLevel).isNotEqualTo(1100);
    settle();
    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1200);
    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8)).contains("experienceMaxLevel = 1200");
  }

  @Test
  void aStaleWatcherBatchDoesNotUndoAConsoleReloadOfTheNewerEdit() throws Exception {
    writeMaxLevel(1100);
    List<ConfigHotloadEngine.StableContentSnapshot> stale = awaitBatch();
    writeMaxLevel(1200);
    assertThat(hotload.reload().get(5, TimeUnit.SECONDS)).isEqualTo(1);
    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1200);

    applyBatch.invoke(hotload, generation(), stale);

    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1200);
    settle();
    assertThat(AdaptConfig.get().experienceMaxLevel).isEqualTo(1200);
    assertThat(Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8)).contains("experienceMaxLevel = 1200");
  }

  private void writeMaxLevel(int level) throws Exception {
    assertThat(original).contains("experienceMaxLevel = 1000");
    Files.writeString(adaptToml.toPath(), original.replace("experienceMaxLevel = 1000", "experienceMaxLevel = " + level),
        StandardCharsets.UTF_8);
  }

  private List<ConfigHotloadEngine.StableContentSnapshot> awaitBatch() throws Exception {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(AWAIT_MILLIS);
    while (System.nanoTime() < deadline) {
      List<ConfigHotloadEngine.StableContentSnapshot> batch = List.copyOf(engine.pollTouchedSnapshots());
      if (!batch.isEmpty()) {
        return batch;
      }
      Thread.sleep(25L);
    }
    throw new AssertionError("the watcher never reported the adapt.toml edit");
  }

  private void settle() throws Exception {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SETTLE_MILLIS);
    while (System.nanoTime() < deadline) {
      List<ConfigHotloadEngine.StableContentSnapshot> batch = List.copyOf(engine.pollTouchedSnapshots());
      if (!batch.isEmpty()) {
        applyBatch.invoke(hotload, generation(), batch);
      }
      Thread.sleep(25L);
    }
  }

  private long generation() throws Exception {
    return ((AtomicLong) field(ConfigHotload.class, "hotloadGeneration").get(hotload)).get();
  }

  private static Field field(Class<?> owner, String name) throws Exception {
    Field field = owner.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }
}
