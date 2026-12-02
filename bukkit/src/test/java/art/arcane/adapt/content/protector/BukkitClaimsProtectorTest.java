package art.arcane.adapt.content.protector;

import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.util.common.plugin.ProtectionEventProbe;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class BukkitClaimsProtectorTest {
  private final BukkitClaimsProtector protector = new BukkitClaimsProtector();
  private final Player player = mock(Player.class);
  private final World world = mock(World.class);
  private final Block block = mock(Block.class);
  private final Location location = mock(Location.class);

  BukkitClaimsProtectorTest() {
    when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
    when(location.getWorld()).thenReturn(world);
    when(location.getBlock()).thenReturn(block);
  }

  @Test
  void aBreakOrPlaceAnyProtectionPluginVetoesIsDenied() {
    try (MockedStatic<ProtectionEventProbe> probe = mockStatic(ProtectionEventProbe.class)) {
      probe.when(() -> ProtectionEventProbe.attemptBlockBreakProbe(any(), any())).thenReturn(false);
      probe.when(() -> ProtectionEventProbe.attemptBlockPlaceProbe(any(), any())).thenReturn(false);

      assertThat(protector.allows(ProtectionCheck.BLOCK_BREAK, player, location, null)).isFalse();
      assertThat(protector.allows(ProtectionCheck.BLOCK_PLACE, player, location, null)).isFalse();
    }
  }

  @Test
  void anUnvetoedBreakOrPlaceIsAllowed() {
    try (MockedStatic<ProtectionEventProbe> probe = mockStatic(ProtectionEventProbe.class)) {
      probe.when(() -> ProtectionEventProbe.attemptBlockBreakProbe(player, block)).thenReturn(true);
      probe.when(() -> ProtectionEventProbe.attemptBlockPlaceProbe(player, block)).thenReturn(true);

      assertThat(protector.allows(ProtectionCheck.BLOCK_BREAK, player, location, null)).isTrue();
      assertThat(protector.allows(ProtectionCheck.BLOCK_PLACE, player, location, null)).isTrue();
    }
  }

  @Test
  void adventureModeNeverBreaksOrPlaces() {
    when(player.getGameMode()).thenReturn(GameMode.ADVENTURE);
    try (MockedStatic<ProtectionEventProbe> probe = mockStatic(ProtectionEventProbe.class)) {
      probe.when(() -> ProtectionEventProbe.attemptBlockBreakProbe(any(), any())).thenReturn(true);
      probe.when(() -> ProtectionEventProbe.attemptBlockPlaceProbe(any(), any())).thenReturn(true);

      assertThat(protector.allows(ProtectionCheck.BLOCK_BREAK, player, location, null)).isFalse();
      assertThat(protector.allows(ProtectionCheck.BLOCK_PLACE, player, location, null)).isFalse();
    }
  }

  @Test
  void aWorldWithPvpOffDeniesHurtingPlayers() {
    when(world.getPVP()).thenReturn(false);
    assertThat(protector.allows(ProtectionCheck.PVP, player, location, null)).isFalse();

    when(world.getPVP()).thenReturn(true);
    assertThat(protector.allows(ProtectionCheck.PVP, player, location, null)).isTrue();
  }

  @Test
  void itAppliesToEveryAdaptationUnderTheModdedName() {
    assertThat(protector.name()).isEqualTo("claims");
    assertThat(protector.enabledByDefault()).isTrue();
  }
}
