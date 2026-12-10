package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.TestVersion;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Every click carries the top inventory's stacks in slot order, result slot included, so the take guards of
 * cartography tables and looms see their inputs. Paper's result inventories leave the output out of getContents, so
 * the bridge reads the slots one by one, which is what the mod loaders report too.
 */
class InventoryTranslationsTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((Object owner, AdaptEvent event, Throwable error) -> failures.add(error));
  private GapRefs refs;
  private Player player;

  @BeforeAll
  static void menuTypes() {
    TestVersion.mockMenuRegistry();
  }

  @BeforeEach
  void setUp() {
    refs = new GapRefs();
    player = mock(Player.class);
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void keepsTheDirectionOfBundleTransfersWithoutChangingTheLegacyAction() {
    InventoryView view = view(top(Inventory.class, InventoryType.DISPENSER, mock(ItemStack.class)));
    for (InventoryAction action : List.of(InventoryAction.PICKUP_FROM_BUNDLE, InventoryAction.PICKUP_ALL_INTO_BUNDLE,
        InventoryAction.PICKUP_SOME_INTO_BUNDLE, InventoryAction.PLACE_FROM_BUNDLE, InventoryAction.PLACE_ALL_INTO_BUNDLE,
        InventoryAction.PLACE_SOME_INTO_BUNDLE)) {
      InventoryClickEvent projected = translate(new org.bukkit.event.inventory.InventoryClickEvent(view,
          InventoryType.SlotType.CONTAINER, 0, ClickType.RIGHT, action));
      assertThat(projected.bundleTransfer()).as(action.name())
          .isEqualTo(action.name().startsWith("PICKUP") ? InventoryClickEvent.BundleTransfer.TO_CURSOR
              : InventoryClickEvent.BundleTransfer.TO_SLOT);
      assertThat(projected.action()).isEqualTo(art.arcane.adapt.platform.event.inventory.InventoryAction.UNKNOWN);
    }
  }

  @Test
  void takingACartographyOutputCarriesTheMapAndThePaper() {
    ItemStack map = mock(ItemStack.class);
    ItemStack paper = mock(ItemStack.class);
    ItemStack copy = mock(ItemStack.class);
    InventoryView view = view(top(Inventory.class, InventoryType.CARTOGRAPHY, map, paper, copy));

    InventoryClickEvent core = translate(new org.bukkit.event.inventory.InventoryClickEvent(view, InventoryType.SlotType.RESULT, 2,
        ClickType.LEFT, InventoryAction.PICKUP_ALL));

    assertThat(core.topItems()).containsExactly(wrapped(map, paper, copy));
    assertThat(core.selectedTradeCost()).isEmpty();
  }

  @Test
  void takingALoomOutputCarriesBannerDyeAndPattern() {
    ItemStack banner = mock(ItemStack.class);
    ItemStack dye = mock(ItemStack.class);
    ItemStack pattern = mock(ItemStack.class);
    ItemStack result = mock(ItemStack.class);
    InventoryView view = view(top(Inventory.class, InventoryType.LOOM, banner, dye, pattern, result));

    InventoryClickEvent core = translate(new org.bukkit.event.inventory.InventoryClickEvent(view, InventoryType.SlotType.RESULT, 3,
        ClickType.LEFT, InventoryAction.PICKUP_ALL));

    assertThat(core.topItems()).containsExactly(wrapped(banner, dye, pattern, result));
  }

  @Test
  void aCraftCarriesTheResultAndTheGrid() {
    ItemStack result = mock(ItemStack.class);
    ItemStack[] grid = new ItemStack[9];
    for (int cell = 0; cell < grid.length; cell++) {
      grid[cell] = mock(ItemStack.class);
    }
    CraftingInventory workbench = top(CraftingInventory.class, InventoryType.WORKBENCH, concat(result, grid));
    when(workbench.getMatrix()).thenReturn(grid);
    InventoryView view = view(workbench);

    InventoryClickEvent core = translate(new org.bukkit.event.inventory.CraftItemEvent(mock(Recipe.class), view,
        InventoryType.SlotType.RESULT, 0, ClickType.LEFT, InventoryAction.PICKUP_ALL));

    assertThat(core).isInstanceOf(CraftItemEvent.class);
    assertThat(core.topItems()).containsExactly(wrapped(concat(result, grid)));
  }

  private InventoryClickEvent translate(org.bukkit.event.inventory.InventoryClickEvent event) {
    AtomicReference<InventoryClickEvent> seen = new AtomicReference<>();
    bus.register(this, InventoryClickEvent.class, EventPriority.HIGHEST, seen::set);
    InventoryTranslations.CLICK.bridge(event, (AdaptEvent core) -> bus.post(core, EventPriority.HIGHEST));
    return seen.get();
  }

  /** A top inventory whose raw slots hold {@code slots}, the way Paper's top inventory reports getSize and getItem. */
  private static <T extends Inventory> T top(Class<T> type, InventoryType kind, ItemStack... slots) {
    T top = mock(type);
    when(top.getType()).thenReturn(kind);
    when(top.getSize()).thenReturn(slots.length);
    for (int slot = 0; slot < slots.length; slot++) {
      when(top.getItem(slot)).thenReturn(slots[slot]);
    }
    return top;
  }

  private InventoryView view(Inventory top) {
    InventoryView view = mock(InventoryView.class);
    when(view.getPlayer()).thenReturn(player);
    when(view.getTopInventory()).thenReturn(top);
    when(view.getInventory(anyInt())).thenReturn(top);
    when(view.getItem(anyInt())).thenAnswer((InvocationOnMock call) -> top.getItem(call.getArgument(0)));
    when(view.getCursor()).thenReturn(mock(ItemStack.class));
    return view;
  }

  private ItemRef[] wrapped(ItemStack... stacks) {
    return Arrays.stream(stacks).map((ItemStack stack) -> refs.wrap(stack, ItemRef.class)).toArray(ItemRef[]::new);
  }

  private static ItemStack[] concat(ItemStack first, ItemStack[] rest) {
    ItemStack[] all = new ItemStack[rest.length + 1];
    all[0] = first;
    System.arraycopy(rest, 0, all, 1, rest.length);
    return all;
  }
}
