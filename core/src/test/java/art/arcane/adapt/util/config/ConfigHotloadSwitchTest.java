package art.arcane.adapt.util.config;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class ConfigHotloadSwitchTest extends AdaptTestBase {
  private static final int MAX_WATCHER_THREADS = 8;

  private AdaptConfig previousConfig;
  private File adaptToml;

  @BeforeEach
  void installConfigWithHotloadOff() throws Exception {
    previousConfig = swapConfig(configWithHotload(false));
    adaptToml = new File(dataFolder, "adapt.toml");
    Files.writeString(adaptToml.toPath(), TomlCodec.toToml(AdaptConfig.get(), "core-config"), StandardCharsets.UTF_8);
    AdaptScheduler scheduler = core.getPlatform().scheduler();
    doAnswer(call -> {
      call.<Runnable>getArgument(0).run();
      return true;
    }).when(scheduler).runGlobal(any(Runnable.class), anyLong());
    doAnswer(call -> {
      call.<Runnable>getArgument(0).run();
      return true;
    }).when(scheduler).runGlobal(any(Runnable.class));
  }

  @AfterEach
  void restoreConfig() throws Exception {
    swapConfig(previousConfig);
  }

  @Test
  void hotloadOffStartsNoWatcherThreadAndNoPoll() {
    Set<Thread> before = liveThreads();
    ConfigHotload hotload = new ConfigHotload();
    hotload.start();
    try {
      Set<Thread> started = liveThreads();
      started.removeAll(before);
      assertThat(started).extracting(Thread::getName).isEmpty();
      verify(ticker, never()).register(any(TickedObject.class));
    } finally {
      hotload.stop();
    }
  }

  @Test
  void hotloadOnStillStartsTheWatcher() throws Exception {
    swapConfig(configWithHotload(true));
    ConfigHotload hotload = new ConfigHotload();
    hotload.start();
    try {
      verify(ticker).register(any(TickedObject.class));
    } finally {
      hotload.stop();
    }
  }

  @Test
  void reloadAppliesAFileEditedWhileHotloadIsOff() throws Exception {
    ConfigHotload hotload = new ConfigHotload();
    hotload.start();
    try {
      assertThat(AdaptConfig.get().isGuiBackButton()).isTrue();
      rewrite("guiBackButton = true", "guiBackButton = false");

      assertThat(hotload.reload().get(5, TimeUnit.SECONDS)).isEqualTo(1);

      assertThat(AdaptConfig.get().isGuiBackButton()).isFalse();
      assertThat(hotload.reload().get(5, TimeUnit.SECONDS)).isZero();
      verify(ticker, never()).register(any(TickedObject.class));
    } finally {
      hotload.stop();
    }
  }

  @Test
  void reloadThatTurnsHotloadOnStartsTheWatcher() throws Exception {
    ConfigHotload hotload = new ConfigHotload();
    hotload.start();
    try {
      rewrite("hotload = false", "hotload = true");

      assertThat(hotload.reload().get(5, TimeUnit.SECONDS)).isEqualTo(1);

      assertThat(AdaptConfig.get().isHotload()).isTrue();
      verify(ticker).register(any(TickedObject.class));
    } finally {
      hotload.stop();
    }
  }

  @Test
  void hotloadOnWatchesThousandsOfConfigsOnAFewThreads() throws Exception {
    writeAdaptationTree(40, 30);
    swapConfig(configWithHotload(true));
    Set<Thread> before = liveThreads();
    ConfigHotload hotload = new ConfigHotload();
    hotload.start();
    try {
      Set<Thread> started = liveThreads();
      started.removeAll(before);
      assertThat(started).hasSizeLessThanOrEqualTo(MAX_WATCHER_THREADS);
    } finally {
      hotload.stop();
    }
  }

  @Test
  void hotloadOnSeesAnEditDeepInTheAdaptationTree() throws Exception {
    writeAdaptationTree(3, 3);
    swapConfig(configWithHotload(true));
    ConfigHotload hotload = new ConfigHotload();
    hotload.start();
    try {
      Field engineField = ConfigHotload.class.getDeclaredField("hotloadEngine");
      engineField.setAccessible(true);
      ConfigHotloadEngine engine = (ConfigHotloadEngine) engineField.get(hotload);
      File nested = new File(dataFolder, "adaptations/adapt/group2/part1/second.toml");
      Files.writeString(nested.toPath(), "value = 20\nextra = true\n", StandardCharsets.UTF_8);

      Set<File> touched = new HashSet<>();
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L);
      while (!touched.contains(nested.getAbsoluteFile()) && System.nanoTime() < deadline) {
        for (ConfigHotloadEngine.StableContentSnapshot snapshot : engine.pollTouchedSnapshots()) {
          touched.add(snapshot.file());
        }
        Thread.sleep(20L);
      }

      assertThat(touched).contains(nested.getAbsoluteFile());
    } finally {
      hotload.stop();
    }
  }

  private void writeAdaptationTree(int groups, int partsPerGroup) throws Exception {
    for (int group = 0; group < groups; group++) {
      for (int part = 0; part < partsPerGroup; part++) {
        File folder = new File(dataFolder, "adaptations/adapt/group" + group + "/part" + part);
        Files.createDirectories(folder.toPath());
        Files.writeString(new File(folder, "first.toml").toPath(), "value = 1\n", StandardCharsets.UTF_8);
        Files.writeString(new File(folder, "second.toml").toPath(), "value = 2\n", StandardCharsets.UTF_8);
      }
    }
  }

  private void rewrite(String from, String to) throws Exception {
    String raw = Files.readString(adaptToml.toPath(), StandardCharsets.UTF_8);
    assertThat(raw).contains(from);
    Files.writeString(adaptToml.toPath(), raw.replace(from, to), StandardCharsets.UTF_8);
  }

  private static Set<Thread> liveThreads() {
    Set<Thread> threads = new HashSet<>();
    for (Thread thread : Thread.getAllStackTraces().keySet()) {
      if (thread.isAlive()) {
        threads.add(thread);
      }
    }
    return threads;
  }

  private static AdaptConfig configWithHotload(boolean hotload) throws Exception {
    AdaptConfig config = new AdaptConfig();
    Field field = AdaptConfig.class.getDeclaredField("hotload");
    field.setAccessible(true);
    field.setBoolean(config, hotload);
    return config;
  }

  private static AdaptConfig swapConfig(AdaptConfig next) throws Exception {
    Field configField = AdaptConfig.class.getDeclaredField("config");
    configField.setAccessible(true);
    AdaptConfig previous = (AdaptConfig) configField.get(null);
    configField.set(null, next);
    return previous;
  }
}
