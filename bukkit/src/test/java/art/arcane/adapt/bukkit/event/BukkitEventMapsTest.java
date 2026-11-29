package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.entity.TeleportCause;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BukkitEventMapsTest {
  @Test
  void aConsumableEffectTeleportReadsAsChorusFruit() {
    assertThat(BukkitEventMaps.teleportCause(PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT))
        .isEqualTo(TeleportCause.CHORUS_FRUIT);
    assertThat(BukkitEventMaps.teleportCause(PlayerTeleportEvent.TeleportCause.ENDER_PEARL))
        .isEqualTo(TeleportCause.ENDER_PEARL);
  }
}
