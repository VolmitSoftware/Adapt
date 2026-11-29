package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.RecordedLooks;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TragoulGlobeLooksTest {
  @TempDir
  Path dataFolder;

  @Test
  void eachGlobeCarriesItsOwnLookOnItsMaterial() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      RecordedLooks looks = RecordedLooks.install();
      ItemRef blood = TragoulBoneHarvest.globe(true);
      ItemRef bone = TragoulBoneHarvest.globe(false);

      assertThat(looks.number(blood)).isEqualTo(ItemLooks.number("tragoul-blood-globe")).isNotZero();
      assertThat(looks.number(bone)).isEqualTo(ItemLooks.number("tragoul-bone-globe")).isNotZero();
      assertThat(looks.look(blood).material()).isEqualTo(blood.type());
      assertThat(looks.look(bone).material()).isEqualTo(bone.type());
    }
  }
}
