package art.arcane.adapt.bukkit.feature.pack;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.pack.surface.SlotFrame;
import art.arcane.adapt.pack.surface.SurfaceSession;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.util.common.compat.PaperApi;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ChestPackWindowTest {
  private final BukkitPackWindows windows = mock(BukkitPackWindows.class);
  private final Player player = mock(Player.class);
  private final Inventory inventory = mock(Inventory.class);
  private final ChestMenu menu = mock(ChestMenu.class);
  private final List<TitleRun> title = List.of(new TitleRun("adapt:ui/paint", "\uE001", TitleRun.PLAIN));

  @Test
  void spigotRetitlesTheSameOpenWindowAfterRestoringTheCursorAndItsContents() {
    PlayerRef viewer = mock(PlayerRef.class);
    ItemStack cursor = mock(ItemStack.class);
    ItemStack decoration = mock(ItemStack.class);
    Inventory previous = mock(Inventory.class);
    InventoryView oldView = mock(InventoryView.class);
    InventoryView newView = mock(InventoryView.class);
    AtomicReference<InventoryView> open = new AtomicReference<>(oldView);
    SlotFrame.Shown slot = new SlotFrame.Shown(null, null);
    when(previous.getHolder()).thenReturn(mock(ChestPackWindow.class));
    when(oldView.getTopInventory()).thenReturn(previous);
    when(newView.getTopInventory()).thenReturn(inventory);
    when(player.getOpenInventory()).thenAnswer(call -> open.get());
    when(player.openInventory(inventory)).thenAnswer(call -> {
      open.set(newView);
      return newView;
    });
    when(player.isOnline()).thenReturn(true);
    when(player.getItemOnCursor()).thenReturn(cursor);
    when(cursor.getType()).thenReturn(mock(Material.class));
    when(menu.size()).thenReturn(9);
    when(menu.freePlayerInventory()).thenReturn(true);
    when(inventory.getSize()).thenReturn(9);
    when(windows.retitle(viewer, title)).thenReturn(true);

    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
         MockedStatic<PaperApi> paper = mockStatic(PaperApi.class);
         MockedStatic<BukkitRefs> refs = mockStatic(BukkitRefs.class);
         MockedStatic<PackItems> items = mockStatic(PackItems.class)) {
      paper.when(PaperApi::isPaper).thenReturn(false);
      refs.when(() -> BukkitRefs.player(player)).thenReturn(viewer);
      items.when(() -> PackItems.chest(null, null)).thenReturn(decoration);
      bukkit.when(() -> Bukkit.createInventory(isA(ChestPackWindow.class), eq(9), anyString())).thenAnswer(call -> {
        when(inventory.getHolder()).thenReturn(call.getArgument(0));
        return inventory;
      });

      ChestPackWindow window = ChestPackWindow.open(windows, player, menu, title, Map.of(3, slot), mock(SurfaceSession.class));

      assertThat(window).isNotNull();
      assertThat(window.getInventory()).isSameAs(inventory);
      assertThat(window.freePlayerInventory()).isTrue();
      assertThat(player.getOpenInventory()).isSameAs(newView);
      InOrder order = inOrder(player, windows);
      order.verify(player).setItemOnCursor(null);
      order.verify(player).openInventory(inventory);
      order.verify(player).setItemOnCursor(cursor);
      order.verify(windows).retitle(viewer, title);
      verify(inventory).setItem(3, decoration);
      verify(player).openInventory(inventory);
    }
  }

  @Test
  void aRefusedOpenDoesNotRetitleThePreviousWindow() {
    InventoryView oldView = mock(InventoryView.class);
    when(oldView.getTopInventory()).thenReturn(mock(Inventory.class));
    when(player.getOpenInventory()).thenReturn(oldView);
    when(menu.size()).thenReturn(9);
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
         MockedStatic<PaperApi> paper = mockStatic(PaperApi.class)) {
      paper.when(PaperApi::isPaper).thenReturn(false);
      bukkit.when(() -> Bukkit.createInventory(isA(ChestPackWindow.class), eq(9), anyString())).thenReturn(inventory);
      assertThat(ChestPackWindow.open(windows, player, menu, title, Map.of(), mock(SurfaceSession.class))).isNull();
      verifyNoInteractions(windows);
    }
  }
}
