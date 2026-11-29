package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.platform.menu.MenuSkin;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RiftRemoteContainerSkinTest {
  @Test
  void remoteChestsWearTheRiftKitAsStoresForEveryRow() {
    assertThat(RiftRemoteContainers.skin(3)).isEqualTo(MenuSkin.storage("rift:remote", "rift", 3));
    assertThat(RiftRemoteContainers.skin(6)).isEqualTo(MenuSkin.storage("rift:remote", "rift", 6));
  }
}
