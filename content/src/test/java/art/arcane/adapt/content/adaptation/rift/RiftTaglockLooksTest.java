package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.command.CommandTargets;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.RecordedLooks;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.misc.ItemLooks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RiftTaglockLooksTest {
  @TempDir
  Path dataFolder;

  @Test
  void eachTaglockCarriesItsOwnLookOnItsPearl() {
    TestPlatform platform = TestPlatform.builder(dataFolder).build();
    platform.host().runGame(FakeGameContent.v26_3());
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      RecordedLooks looks = RecordedLooks.install();
      Loc at = new Loc(new FakeWorld("world"), 1D, 64D, 2D);
      RiftConduit conduit = (RiftConduit) CommandTargets.findAdaptation(RiftConduit.ID);
      RiftEnderTaglock taglock = (RiftEnderTaglock) CommandTargets.findAdaptation(RiftEnderTaglock.ID);
      ItemRef conduitTaglock = conduit.makeTaglock(at, "link");
      ItemRef enderTaglock = taglock.makeTaggedPearl(new FakeLiving(Id.minecraft("zombie"), at));

      assertThat(looks.number(conduitTaglock)).isEqualTo(ItemLooks.number("rift-conduit-taglock")).isNotZero();
      assertThat(looks.number(enderTaglock)).isEqualTo(ItemLooks.number("rift-ender-taglock")).isNotZero();
      assertThat(looks.look(conduitTaglock).material()).isEqualTo(conduitTaglock.type());
      assertThat(looks.look(enderTaglock).material()).isEqualTo(enderTaglock.type());
    }
  }
}
