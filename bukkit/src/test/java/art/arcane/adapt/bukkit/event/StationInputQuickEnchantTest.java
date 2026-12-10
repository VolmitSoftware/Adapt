package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.TestVersion;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingQuickEnchant;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Quick Enchant on a click as Paper posts it. Paper's InventoryView.getSlotType reports CRAFTING for both anvil inputs
 * and both enchanting slots, so a book dropped on an item there is left to the station; the mod loaders map the same
 * raw slots to CRAFTING (ModEventMapsTest). The same book on the player's own rows under the station is applied.
 */
class StationInputQuickEnchantTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @TempDir
  Path data;

  private final Map<ItemStack, ItemRef> items = new IdentityHashMap<>();
  private final Player player = mock(Player.class);
  private FakePlayer enchanter;
  private TestAdapt adapt;
  private MockedStatic<BukkitRefs> refs;

  @BeforeAll
  static void menuTypes() {
    TestVersion.mockMenuRegistry();
  }

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    enchanter = platform.player("Enchanter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    AdaptPlayer profile = adapt.join(enchanter);
    profile.getData().getSkillLine("enchanting").setAdaptation(quickEnchant(), 7);
    refs = mockStatic(BukkitRefs.class);
    refs.when(() -> BukkitRefs.player(any(Player.class))).thenReturn(enchanter);
    refs.when(() -> BukkitRefs.item(any(ItemStack.class))).thenAnswer((InvocationOnMock call) -> items.get(call.getArgument(0)));
    refs.when(() -> BukkitRefs.item(any(ItemRef.class))).thenAnswer((InvocationOnMock call) -> mock(ItemStack.class));
  }

  @AfterEach
  void stop() {
    refs.close();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBookOnTheAnvilsLeftInputIsLeftToTheAnvil() {
    FakeItem sword = FakeItem.of("diamond_sword");
    Inventory anvil = top(InventoryType.ANVIL, sword, FakeItem.empty(), FakeItem.empty());

    Click click = click(anvil, anvil, 0, InventoryType.SlotType.CRAFTING);

    assertLeftToTheStation(click, InventoryKind.ANVIL, sword);
  }

  @Test
  void aBookOnTheAnvilsRightInputIsLeftToTheAnvil() {
    FakeItem sword = FakeItem.of("diamond_sword");
    Inventory anvil = top(InventoryType.ANVIL, FakeItem.empty(), sword, FakeItem.empty());

    Click click = click(anvil, anvil, 1, InventoryType.SlotType.CRAFTING);

    assertLeftToTheStation(click, InventoryKind.ANVIL, sword);
  }

  @Test
  void aBookOnTheEnchantingTablesItemIsLeftToTheTable() {
    FakeItem sword = FakeItem.of("diamond_sword");
    Inventory table = top(InventoryType.ENCHANTING, sword, FakeItem.of("lapis_lazuli"));

    Click click = click(table, table, 0, InventoryType.SlotType.CRAFTING);

    assertLeftToTheStation(click, InventoryKind.ENCHANTING, sword);
  }

  @Test
  void theSameBookOnThePlayersRowsUnderAnAnvilIsApplied() {
    FakeItem sword = FakeItem.of("diamond_sword");
    Inventory anvil = top(InventoryType.ANVIL, FakeItem.empty(), FakeItem.empty(), FakeItem.empty());
    Inventory own = top(InventoryType.PLAYER, sword);

    Click click = click(anvil, own, 3, InventoryType.SlotType.CONTAINER);

    assertThat(click.core().slotKind()).isEqualTo(SlotKind.CONTAINER);
    assertThat(click.core().clickedKind()).isEqualTo(InventoryKind.PLAYER);
    assertThat(click.core().isCancelled()).isTrue();
    assertThat(click.core().currentItem().enchantmentLevel(SHARPNESS)).isEqualTo(3);
    assertThat(click.bukkit().getResult()).isEqualTo(Event.Result.DENY);
  }

  private record Click(org.bukkit.event.inventory.InventoryClickEvent bukkit, InventoryClickEvent core) {
  }

  /**
   * A book storing Sharpness III on the cursor, dropped on {@code rawSlot} of {@code clicked} with the slot type Paper
   * reports for it. Raw slots past the top inventory count from the first slot of {@code clicked}.
   */
  private Click click(Inventory top, Inventory clicked, int rawSlot, InventoryType.SlotType type) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(SHARPNESS, 3);
    ItemStack cursor = stack(book);
    InventoryView view = mock(InventoryView.class);
    when(view.getPlayer()).thenReturn(player);
    when(view.getTopInventory()).thenReturn(top);
    when(view.getInventory(anyInt())).thenReturn(clicked);
    when(view.getItem(anyInt())).thenAnswer((InvocationOnMock call) -> {
      int raw = call.getArgument(0);
      return raw < top.getSize() ? top.getItem(raw) : clicked.getItem(raw - top.getSize());
    });
    when(view.getCursor()).thenReturn(cursor);
    when(view.convertSlot(anyInt())).thenAnswer((InvocationOnMock call) -> call.getArgument(0));
    org.bukkit.event.inventory.InventoryClickEvent event = new org.bukkit.event.inventory.InventoryClickEvent(view, type, rawSlot,
        ClickType.LEFT, InventoryAction.SWAP_WITH_CURSOR);
    AtomicReference<InventoryClickEvent> seen = new AtomicReference<>();
    InventoryTranslations.CLICK.bridge(event, (AdaptEvent core) -> seen.set((InventoryClickEvent) adapt.post(core)));
    return new Click(event, seen.get());
  }

  private void assertLeftToTheStation(Click click, InventoryKind station, FakeItem item) {
    assertThat(click.core().slotKind()).isEqualTo(SlotKind.CRAFTING);
    assertThat(click.core().clickedKind()).isEqualTo(station);
    assertThat(click.core().isCancelled()).isFalse();
    assertThat(item.enchantmentLevel(SHARPNESS)).isZero();
    assertThat(click.core().currentItem()).isSameAs(item);
    assertThat(click.bukkit().getResult()).isNotEqualTo(Event.Result.DENY);
  }

  /** A top inventory holding {@code slots}; Paper reports each raw slot through getSize and getItem. */
  private Inventory top(InventoryType type, ItemRef... slots) {
    Inventory top = mock(Inventory.class);
    when(top.getType()).thenReturn(type);
    when(top.getSize()).thenReturn(slots.length);
    for (int slot = 0; slot < slots.length; slot++) {
      ItemStack stack = stack(slots[slot]);
      when(top.getItem(slot)).thenReturn(stack);
    }
    return top;
  }

  private ItemStack stack(ItemRef item) {
    ItemStack stack = mock(ItemStack.class);
    items.put(stack, item);
    return stack;
  }

  private static Adaptation<?> quickEnchant() {
    for (Adaptation<?> adaptation : AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("enchanting").getAdaptations()) {
      if (adaptation instanceof EnchantingQuickEnchant) {
        return adaptation;
      }
    }
    throw new AssertionError("No Quick Enchant");
  }
}
