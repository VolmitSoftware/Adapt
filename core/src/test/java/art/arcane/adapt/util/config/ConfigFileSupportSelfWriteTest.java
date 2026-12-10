package art.arcane.adapt.util.config;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** A config written by its first load, as a default or in canonical form, is not applied again by the watcher. */
class ConfigFileSupportSelfWriteTest extends AdaptTestBase {
  private final AtomicInteger applies = new AtomicInteger();
  private ConfigHotloadEngine engine;
  private File skills;

  @BeforeEach
  void watchTheSkillsFolder() throws Exception {
    skills = new File(dataFolder, "skills");
    Files.createDirectories(skills.toPath());
    ConfigHotload hotload = core.getHotload();
    field("skillsFolder").set(hotload, skills);
    engine = (ConfigHotloadEngine) field("hotloadEngine").get(hotload);
    engine.configure(100L, 100L, List.of(), List.of(skills));
  }

  @AfterEach
  void forget() {
    engine.clear();
  }

  @Test
  void aDefaultTheFirstLoadCreatesIsNotAppliedAgain() throws IOException {
    File created = new File(skills, "late.toml");

    load(created);

    assertThat(created).exists();
    assertThat(watcherApplies(created)).isFalse();
    assertThat(applies).hasValue(0);
  }

  @Test
  void aCanonicalRewriteOfTheFirstLoadIsNotAppliedAgain() throws IOException {
    File existing = new File(skills, "edited.toml");
    String raw = "count   =   7\nenabled = true\n";
    Files.writeString(existing.toPath(), raw);
    engine.configure(100L, 100L, List.of(), List.of(skills));

    load(existing);

    assertThat(Files.readString(existing.toPath())).isNotEqualTo(raw);
    assertThat(watcherApplies(existing)).isFalse();
    assertThat(applies).hasValue(0);
  }

  @Test
  void anEditAfterTheFirstLoadIsStillApplied() throws IOException {
    File created = new File(skills, "late.toml");
    load(created);

    Files.writeString(created.toPath(), "count = 9\nenabled = true\n");

    assertThat(watcherApplies(created)).isTrue();
    assertThat(applies).hasValue(1);
  }

  private static void load(File file) throws IOException {
    ConfigFileSupport.load(file, TestConfig.class, new TestConfig(), true, "test-first-load", "created", null, true);
  }

  private boolean watcherApplies(File file) {
    return engine.processFileChange(file, (File changed) -> {
      applies.incrementAndGet();
      return true;
    }, null);
  }

  private static Field field(String name) throws NoSuchFieldException {
    Field field = ConfigHotload.class.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }

  public static final class TestConfig {
    public boolean enabled;
    public int count;

    public TestConfig() {
    }
  }
}
