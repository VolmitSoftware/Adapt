package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.view.AnvilView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitAnvilLimitPortTest {
  private final BukkitAnvilLimitPort port = new BukkitAnvilLimitPort();
  private Subscription hook = Subscription.NONE;

  @AfterEach
  void stop() {
    hook.cancel();
    port.uninstall();
  }

  @Test
  void aLiftedAnvilWorksPastTheVanillaLimitAndRefusesOnlyAtIt() {
    hook = port.onLift((PlayerRef lifted) -> true);
    Player player = player(GameMode.SURVIVAL);
    AnvilView anvil = anvil(40);

    port.on(open(player, anvil));

    verify(anvil).setMaximumRepairCost(Integer.MAX_VALUE);
    assertThat(BukkitAnvilLimitPort.refuses(player, 39)).isFalse();
    assertThat(BukkitAnvilLimitPort.refuses(player, 40)).isTrue();
  }

  @Test
  void aCreativePlayerIsNeverRefused() {
    hook = port.onLift((PlayerRef lifted) -> true);
    Player player = player(GameMode.CREATIVE);

    port.on(open(player, anvil(40)));

    assertThat(BukkitAnvilLimitPort.refuses(player, 55)).isFalse();
  }

  @Test
  void anAnvilNoHookLiftsKeepsItsLimit() {
    hook = port.onLift((PlayerRef lifted) -> false);
    Player player = player(GameMode.SURVIVAL);
    AnvilView anvil = anvil(40);

    port.on(open(player, anvil));

    verify(anvil, never()).setMaximumRepairCost(Integer.MAX_VALUE);
    assertThat(BukkitAnvilLimitPort.refuses(player, 55)).isFalse();
  }

  @Test
  void closingTheAnvilEndsTheLift() {
    hook = port.onLift((PlayerRef lifted) -> true);
    Player player = player(GameMode.SURVIVAL);
    port.on(open(player, anvil(40)));
    assertThat(BukkitAnvilLimitPort.refuses(player, 55)).isTrue();
    InventoryCloseEvent close = mock(InventoryCloseEvent.class);
    when(close.getPlayer()).thenReturn(player);

    port.on(close);

    assertThat(BukkitAnvilLimitPort.refuses(player, 55)).isFalse();
  }

  @Test
  void aCancelledHookNoLongerLifts() {
    hook = port.onLift((PlayerRef lifted) -> true);
    hook.cancel();
    AnvilView anvil = anvil(40);

    port.on(open(player(GameMode.SURVIVAL), anvil));

    verify(anvil, never()).setMaximumRepairCost(Integer.MAX_VALUE);
  }

  private static Player player(GameMode mode) {
    Player player = mock(Player.class);
    when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    when(player.getName()).thenReturn("Smith");
    when(player.getGameMode()).thenReturn(mode);
    return player;
  }

  private static AnvilView anvil(int limit) {
    AnvilView anvil = mock(AnvilView.class);
    when(anvil.getMaximumRepairCost()).thenReturn(limit);
    return anvil;
  }

  private static InventoryOpenEvent open(Player player, AnvilView anvil) {
    InventoryOpenEvent event = mock(InventoryOpenEvent.class);
    when(event.getView()).thenReturn(anvil);
    when(event.getPlayer()).thenReturn(player);
    return event;
  }
}
