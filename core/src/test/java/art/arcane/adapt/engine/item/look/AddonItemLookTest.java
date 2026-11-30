package art.arcane.adapt.engine.item.look;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.asset.AssetBundle;
import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.ItemArt;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.misc.CustomModelPort;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** An addon's look file and texture make its look known to the server, which stamps its number on the addon's items. */
class AddonItemLookTest {
  private static final Id WRENCH = Id.of("tinker", "wrench");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private final List<Integer> stamped = new ArrayList<>();

  @BeforeEach
  void start() throws IOException {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of());
    AdaptPorts.install(CustomModelPort.class, new CustomModelPort() {
      @Override
      public void setCustomModelData(ItemRef item, int model) {
        stamped.add(model);
      }

      @Override
      public int customModelData(ItemRef item) {
        return 0;
      }

      @Override
      public void setHeadTexture(ItemRef item, String texture, URL skin) {
      }

      @Override
      public void hideAdditionalTooltip(ItemRef item) {
      }
    });
    Map<String, byte[]> files = new LinkedHashMap<>();
    files.put("looks/wrench.json", "{\"material\": \"minecraft:iron_ingot\", \"model\": \"handheld\"}".getBytes(StandardCharsets.UTF_8));
    files.put("textures/item/wrench.png", png());
    adapt.core().assetInstaller().install(bundle(files), "tinker");
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(CustomModelPort.class);
    adapt.close();
  }

  @Test
  void theCatalogKnowsTheLook() {
    assertThat(ItemLooks.all()).contains(new ItemLook(WRENCH, Id.minecraft("iron_ingot"), LookModel.HANDHELD,
        ItemLooks.addonNumber(WRENCH)));
    assertThat(ItemLooks.number(WRENCH)).isEqualTo(ItemLooks.addonNumber(WRENCH));
  }

  @Test
  void aCustomItemWithTheLooksIdIsStampedWithoutCode() {
    CustomItem.builder(WRENCH, Id.minecraft("iron_ingot")).build().create(1);
    assertThat(stamped).containsExactly(ItemLooks.addonNumber(WRENCH));
  }

  @Test
  void applyLookStampsAnAddonLookAndIgnoresAnUnknownOne() {
    ItemArt.applyLook(adapt.core().getPlatform().host().items().create(Id.minecraft("iron_ingot")), WRENCH);
    ItemArt.applyLook(adapt.core().getPlatform().host().items().create(Id.minecraft("iron_ingot")), Id.of("tinker", "missing"));
    assertThat(stamped).containsExactly(ItemLooks.addonNumber(WRENCH));
  }

  private static byte[] png() throws IOException {
    BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    image.setRGB(4, 4, 0xFF8A5A2B);
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(image, "png", out);
    return out.toByteArray();
  }

  private static AssetBundle bundle(Map<String, byte[]> files) {
    List<AssetEntry> entries = new ArrayList<>();
    for (String path : files.keySet()) {
      entries.add(AssetBundle.classify("tinker", path));
    }
    return new AssetBundle() {
      @Override
      public String namespace() {
        return "tinker";
      }

      @Override
      public List<AssetEntry> entries() {
        return entries;
      }

      @Override
      public byte[] read(AssetEntry entry) {
        return files.get(entry.path());
      }
    };
  }
}
