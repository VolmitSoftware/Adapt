package art.arcane.adapt.engine.skill;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class SkillRegistryAdaptationToggleTest {
  private static final Id SKILL = Id.of("toggles", "skill");
  private static final Id LANCE = Id.of("toggles", "skill/lance");
  private static final Id PIN = Id.of("toggles", "skill/pin");

  @TempDir
  Path dataFolder;

  private TestAdapt adapt;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
    }
  }

  @Test
  void disablingTwoAdaptationsByReloadKeepsEveryAdaptationAttachedAndReenablingActivatesThem() throws IOException {
    SkillRegistry registry = start();
    File lance = configFile(registry, LANCE);
    File pin = configFile(registry, PIN);

    String disabled = "enabled = false\n";
    write(lance, disabled);
    write(pin, disabled);
    assertThat(registry.hotReloadAdaptationConfig(LANCE, disabled, lance)).isTrue();
    assertThat(registry.hotReloadAdaptationConfig(PIN, disabled, pin)).isTrue();

    Skill<?> skill = registry.getSkill(SKILL);
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
      assertThat(adaptation.isEnabled()).isFalse();
      assertThat(ComponentHost.find(adaptation)).isNotNull();
      assertThat(ComponentHost.of(adaptation).isRuntimeRegistered()).isFalse();
    }
    assertThatCode(() -> ComponentHost.of(skill).buildAdvancements()).doesNotThrowAnyException();

    String enabled = "enabled = true\n";
    write(lance, enabled);
    write(pin, enabled);
    assertThat(registry.hotReloadAdaptationConfig(LANCE, enabled, lance)).isTrue();
    assertThat(registry.hotReloadAdaptationConfig(PIN, enabled, pin)).isTrue();

    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(registry.getSkill(SKILL))) {
      assertThat(adaptation.isEnabled()).isTrue();
      assertThat(ComponentHost.of(adaptation).isRuntimeRegistered()).isTrue();
    }
  }

  private static File configFile(SkillRegistry registry, Id adaptation) {
    return ComponentHost.of(registry.getAdaptation(adaptation)).getConfigFile();
  }

  private static void write(File file, String content) throws IOException {
    Files.createDirectories(file.toPath().getParent());
    Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
  }

  private SkillRegistry start() {
    adapt = TestAdapt.start(TestPlatform.builder(dataFolder).build(), List.of(Toggles.class));
    return adapt.core().getAdaptServer().getSkillRegistry();
  }

  public static final class Toggles extends SimpleSkill<SkillConfig> {
    public static final Id ID = SKILL;

    public Toggles() {
      super(SKILL);
      registerConfiguration(SkillConfig.class);
      registerAdaptation(LANCE, Lance::new);
      registerAdaptation(PIN, Pin::new);
    }
  }

  public static final class Lance extends SimpleAdaptation<AdaptationConfig> {
    public Lance() {
      super(LANCE);
      registerConfiguration(AdaptationConfig.class);
      setLocalizationKey("pickaxe.chisel");
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  public static final class Pin extends SimpleAdaptation<AdaptationConfig> {
    public Pin() {
      super(PIN);
      registerConfiguration(AdaptationConfig.class);
      setLocalizationKey("pickaxe.chisel");
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }
}
