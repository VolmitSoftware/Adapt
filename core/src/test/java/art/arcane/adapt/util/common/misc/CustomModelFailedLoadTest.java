package art.arcane.adapt.util.common.misc;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.PlatformLog;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomModelFailedLoadTest extends AdaptTestBase {
  private static final String PACK_MODELS = """
      [items.experience-orb]
      material = "EXPERIENCE_BOTTLE"
      model = 71
      modelKey = "minecraft:empty"
      headTexture = ""

      [items.fairy]
      material = "terramity:pink_fairy_bottle"
      model = 72
      modelKey = "minecraft:empty"
      headTexture = ""

      [items.knowledge-orb]
      material = "BOOK"
      model = 73
      modelKey = "minecraft:empty"
      headTexture = ""

      [skills.blocking.icon]
      material = "SHIELD"
      model = 74
      modelKey = "minecraft:empty"
      headTexture = ""
      """;

  private final List<String> warnings = new CopyOnWriteArrayList<>();
  private AdaptConfig previousConfig;
  private PlatformLog previousLog;

  @BeforeEach
  void prepareModelsRuntime() throws Exception {
    previousConfig = (AdaptConfig) field("config").get(null);
    AdaptConfig config = new AdaptConfig();
    field("customModels").set(config, true);
    field("config").set(null, config);
    CustomModel.clear();
    PlatformHost host = core.getPlatform().host();
    AdaptScheduler scheduler = core.getPlatform().scheduler();
    ItemOps items = mock(ItemOps.class);
    when(items.isItem(any(Id.class))).thenAnswer((InvocationOnMock call) ->
        !"terramity".equals(call.<Id>getArgument(0).namespace()));
    when(host.items()).thenReturn(items);
    doAnswer((InvocationOnMock call) -> {
      call.<Runnable>getArgument(0).run();
      return null;
    }).when(scheduler).runAsync(any(Runnable.class), anyLong());
    previousLog = AdaptEnvironment.log();
    AdaptEnvironment.install(new RecordingLog(), dataFolder::toPath);
  }

  @AfterEach
  void restoreModelsRuntime() throws Exception {
    AdaptEnvironment.install(previousLog, dataFolder::toPath);
    field("config").set(null, previousConfig);
    CustomModel.clear();
  }

  @Test
  void anEntryForAMissingModIsSkippedAndTheRestLoad() throws Exception {
    File models = modelsFile();
    Files.writeString(models.toPath(), PACK_MODELS);

    assertThat(CustomModel.reloadFromDisk()).isTrue();

    assertThat(CustomModel.get(Id.minecraft("snowball"), "items", "experience-orb").model()).isEqualTo(71);
    assertThat(CustomModel.get(Id.minecraft("snowball"), "items", "knowledge-orb").material())
        .isEqualTo(Id.minecraft("book"));
    assertThat(CustomModel.get(Id.minecraft("stone"), "skills", "blocking", "icon").model()).isEqualTo(74);
    CustomModel skipped = CustomModel.get(Id.minecraft("honey_bottle"), "items", "fairy");
    assertThat(skipped.material()).isEqualTo(Id.minecraft("honey_bottle"));
    assertThat(skipped.model()).isZero();
    assertThat(warnings).singleElement().asString()
        .contains("items.fairy")
        .contains("terramity:pink_fairy_bottle");
    assertThat(Files.readString(models.toPath())).isEqualTo(PACK_MODELS);
  }

  @Test
  void aNewDefaultEntryIsAddedWithoutDroppingTheSkippedOne() throws Exception {
    File models = modelsFile();
    Files.writeString(models.toPath(), PACK_MODELS);
    assertThat(CustomModel.reloadFromDisk()).isTrue();

    CustomModel.get(Id.minecraft("stone"), "skills", "herbalism", "icon");

    String written = Files.readString(models.toPath());
    assertThat(written)
        .contains("[skills.herbalism.icon]")
        .contains("terramity:pink_fairy_bottle")
        .contains("model = 71")
        .contains("model = 73")
        .contains("model = 74");
  }

  @Test
  void anUnparseableFileIsNeverRewritten() throws Exception {
    File models = modelsFile();
    String broken = PACK_MODELS + "\n[items.broken\nmaterial = \"STONE\"\n";
    Files.writeString(models.toPath(), broken);

    assertThat(CustomModel.reloadFromDisk()).isFalse();
    CustomModel fallback = CustomModel.get(Id.minecraft("snowball"), "items", "experience-orb");
    CustomModel.get(Id.minecraft("stone"), "skills", "herbalism", "icon");

    assertThat(fallback.material()).isEqualTo(Id.minecraft("snowball"));
    assertThat(warnings).singleElement().asString().contains("models.toml").contains("unchanged");
    assertThat(Files.readString(models.toPath())).isEqualTo(broken);
  }

  @Test
  void aBrokenHotloadKeepsTheLoadedIconsAndTheEditOnDisk() throws Exception {
    File models = modelsFile();
    Files.writeString(models.toPath(), PACK_MODELS);
    assertThat(CustomModel.reloadFromDisk()).isTrue();
    String broken = "[items.experience-orb\n";
    Files.writeString(models.toPath(), broken);

    assertThat(CustomModel.reloadSnapshot(broken)).isFalse();
    CustomModel.get(Id.minecraft("stone"), "skills", "herbalism", "icon");

    assertThat(CustomModel.get(Id.minecraft("snowball"), "items", "experience-orb").model()).isEqualTo(71);
    assertThat(Files.readString(models.toPath())).isEqualTo(broken);
  }

  @Test
  void aFileBrokenAfterLoadingIsNotOverwrittenByAPendingWrite() throws Exception {
    File models = modelsFile();
    Files.writeString(models.toPath(), PACK_MODELS);
    assertThat(CustomModel.reloadFromDisk()).isTrue();
    String broken = "[items.experience-orb\n";
    Files.writeString(models.toPath(), broken);

    CustomModel.get(Id.minecraft("stone"), "skills", "herbalism", "icon");

    assertThat(Files.readString(models.toPath())).isEqualTo(broken);
  }

  private File modelsFile() {
    return new File(dataFolder, "models.toml");
  }

  private static Field field(String name) throws Exception {
    Field field = AdaptConfig.class.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }

  private final class RecordingLog implements PlatformLog {
    @Override
    public void info(String message) {
    }

    @Override
    public void warn(String message) {
      warnings.add(message);
    }

    @Override
    public void error(String message, Throwable error) {
      warnings.add(message);
    }

    @Override
    public void verbose(String message) {
    }
  }
}
