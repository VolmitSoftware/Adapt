package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.TestVersion;
import art.arcane.adapt.bukkit.platform.world.BukkitBlockRef;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.InventoryRef;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.view.AnvilView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BukkitPlayerRefStationTest {
  @BeforeAll
  static void menuTypes() {
    TestVersion.mockMenuRegistry();
  }

  @Test
  void thePortableAnvilOnlyReportsSuccessWhenTheOpenedViewIsLive() {
    Player player = mock(Player.class);
    AnvilView anvil = mock(AnvilView.class);
    when(MenuType.ANVIL.create(player, "Portable Anvil")).thenReturn(anvil);
    when(player.getOpenInventory()).thenReturn(mock(InventoryView.class), anvil);
    BukkitPlayerRef viewer = new BukkitPlayerRef(player);

    assertThat(viewer.openStation(CraftingStation.ANVIL, "Portable Anvil")).isFalse();
    assertThat(viewer.openStation(CraftingStation.ANVIL, "Portable Anvil")).isTrue();
  }

  @Test
  void anEnchantingTableOpensItsOwnWindowFromAnyDistance() {
    Player player = mock(Player.class);
    lenient().when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    lenient().when(player.getType()).thenReturn(EntityType.PLAYER);
    Block table = mock(Block.class);
    Location at = new Location(null, 4D, 60D, 9D);
    when(table.getType()).thenReturn(Material.ENCHANTING_TABLE);
    when(table.getLocation()).thenReturn(at);
    lenient().when(table.getX()).thenReturn(4);
    lenient().when(table.getY()).thenReturn(60);
    lenient().when(table.getZ()).thenReturn(9);
    lenient().when(table.getState()).thenReturn(mock(BlockState.class));
    InventoryView view = mock(InventoryView.class);
    when(view.getTopInventory()).thenReturn(mock(Inventory.class));
    when(player.openEnchanting(at, true)).thenReturn(view);

    InventoryRef opened = new BukkitPlayerRef(player).openBlockInventory(new BukkitBlockRef(table), "Long Arm Study");

    assertThat(opened).isNotNull();
    verify(player).openEnchanting(at, true);
    verify(view).setTitle("Long Arm Study");
  }

  @Test
  void theEnderChestOpensUnderItsAdaptTitle() {
    Player player = mock(Player.class);
    lenient().when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    lenient().when(player.getType()).thenReturn(EntityType.PLAYER);
    Inventory ender = mock(Inventory.class);
    InventoryView view = mock(InventoryView.class);
    when(view.getTopInventory()).thenReturn(ender);
    when(player.getEnderChest()).thenReturn(ender);
    when(player.openInventory(ender)).thenReturn(view);

    assertThat(new BukkitPlayerRef(player).openEnderChest("Rift Ender Chest")).isNotNull();
    verify(view).setTitle("Rift Ender Chest");
  }
}
