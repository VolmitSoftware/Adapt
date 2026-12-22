package art.arcane.adapt.bukkit.animation;

import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SwingCompatibilityTest {
  @BeforeAll
  static void bootstrap() {
    SharedConstants.tryDetectVersion();
    Bootstrap.bootStrap();
  }

  @Test
  void bindsTheSwingReaderForTheSelectedPaperBundle() {
    assertThat(ServerJabs.current(null)).isNull();
  }

  @Test
  void decoySwingUsesTheRequestedEntityAndHand() throws ReflectiveOperationException {
    for (boolean offHand : new boolean[]{false, true}) {
      var packet = ServerDecoyActions.swingPacket(321, offHand);
      if (packet instanceof ClientboundAnimatePacket legacy) {
        assertThat(legacy.getId()).isEqualTo(321);
        String action = offHand ? "SWING_OFF_HAND" : "SWING_MAIN_HAND";
        assertThat(legacy.getAction()).isEqualTo(ClientboundAnimatePacket.class.getField(action).getInt(null));
      } else {
        assertThat(packet.getClass().getMethod("entityId").invoke(packet)).isEqualTo(321);
        assertThat(packet.getClass().getMethod("hand").invoke(packet))
            .isEqualTo(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
      }
    }
  }
}
