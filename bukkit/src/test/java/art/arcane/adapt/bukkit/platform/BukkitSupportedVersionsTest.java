package art.arcane.adapt.bukkit.platform;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BukkitSupportedVersionsTest {
  @Test
  void rangeReachesMinecraft2641() {
    assertThat(BukkitSupportedVersions.RANGE).isEqualTo("26.1.2-26.4.1");
  }

  @Test
  void rangeMatchesTheJarTheBuildNames() {
    assertThat(BukkitSupportedVersions.RANGE).isEqualTo(System.getProperty("adapt.bukkitMinecraftRange"));
  }
}
