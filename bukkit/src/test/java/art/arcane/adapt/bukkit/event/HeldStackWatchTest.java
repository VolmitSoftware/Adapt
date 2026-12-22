package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Spigot's stand-in for Paper's slot change: one next-tick comparison of both hands per player. */
class HeldStackWatchTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private final List<Runnable> nextTick = new ArrayList<>();
  private final List<PlayerInventorySlotChangeEvent> seen = new ArrayList<>();
  private final Player player = mock(Player.class);
  private final PlayerInventory inventory = mock(PlayerInventory.class);
  private final ItemStack air = stack(Material.AIR);
  private GapRefs refs;
  private HeldStackWatch watch;

  @BeforeEach
  void setUp() {
    refs = new GapRefs();
    AdaptScheduler scheduler = mock(AdaptScheduler.class);
    when(scheduler.runGlobal(any(Runnable.class), anyLong())).thenAnswer(call -> nextTick.add(call.getArgument(0)));
    watch = new HeldStackWatch(bus, () -> scheduler, () -> List.of(player));
    when(player.getInventory()).thenReturn(inventory);
    when(player.isOnline()).thenReturn(true);
    when(inventory.getHeldItemSlot()).thenReturn(3);
    when(inventory.getItem(3)).thenReturn(air);
    when(inventory.getItemInOffHand()).thenReturn(air);
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void aPickupIntoTheSelectedSlotPostsOneSlotChangeOnTheNextTick() {
    listen();
    ItemStack crook = stack(Material.STICK);

    watch.on(new EntityPickupItemEvent(player, mock(Item.class), 0));
    watch.on(new EntityPickupItemEvent(player, mock(Item.class), 0));
    when(inventory.getItem(3)).thenReturn(crook);
    assertThat(seen).isEmpty();
    assertThat(nextTick).hasSize(1);
    run();

    assertThat(seen).hasSize(1);
    PlayerInventorySlotChangeEvent change = seen.getFirst();
    assertThat(change.player()).isSameAs(refs.wrap(player, PlayerRef.class));
    assertThat(change.slot()).isEqualTo(3);
    assertThat(change.rawSlot()).isEqualTo(39);
    assertThat(change.oldItem()).isSameAs(refs.wrap(air, ItemRef.class));
    assertThat(change.newItem()).isSameAs(refs.wrap(crook, ItemRef.class));
  }

  @Test
  void aDropThatEmptiesTheOffHandIsSeenAgainstTheLastStacksNotTheEventTime() {
    listen();
    ItemStack shield = stack(Material.SHIELD);
    when(inventory.getItemInOffHand()).thenReturn(shield);
    watch.on(new org.bukkit.event.player.PlayerJoinEvent(player, "joined"));
    run();
    assertThat(seen).isEmpty();

    when(inventory.getItemInOffHand()).thenReturn(air);
    watch.on(new PlayerDropItemEvent(player, mock(Item.class)));
    run();

    assertThat(seen).singleElement().satisfies(change -> {
      assertThat(change.slot()).isEqualTo(HeldStackWatch.OFF_HAND_SLOT);
      assertThat(change.newItem()).isSameAs(refs.wrap(air, ItemRef.class));
    });
  }

  @Test
  void aNewHeldSlotIsLeftToTheHeldEvent() {
    listen();
    watch.on(new EntityPickupItemEvent(player, mock(Item.class), 0));
    ItemStack stick = stack(Material.STICK);
    when(inventory.getHeldItemSlot()).thenReturn(4);
    when(inventory.getItem(4)).thenReturn(stick);
    run();

    assertThat(seen).isEmpty();
  }

  @Test
  void nothingIsWatchedWhileNoHandlerListens() {
    watch.on(new EntityPickupItemEvent(player, mock(Item.class), 0));

    assertThat(nextTick).isEmpty();
  }

  @Test
  void aCommandChecksEveryOnlinePlayer() {
    listen();
    watch.on(new org.bukkit.event.player.PlayerCommandPreprocessEvent(mock(Player.class), "/give x stick",
        new java.util.HashSet<>()));
    ItemStack given = stack(Material.STICK);
    when(inventory.getItem(3)).thenReturn(given);
    run();

    assertThat(seen).singleElement().satisfies(change -> assertThat(change.slot()).isEqualTo(3));
  }

  private void listen() {
    bus.register(this, PlayerInventorySlotChangeEvent.class, EventPriority.MONITOR, seen::add);
  }

  private void run() {
    List<Runnable> tasks = List.copyOf(nextTick);
    nextTick.clear();
    tasks.forEach(Runnable::run);
  }

  private static ItemStack stack(Material type) {
    ItemStack stack = mock(ItemStack.class);
    when(stack.getType()).thenReturn(type);
    when(stack.getAmount()).thenReturn(type == Material.AIR ? 0 : 1);
    when(stack.clone()).thenReturn(stack);
    return stack;
  }
}
