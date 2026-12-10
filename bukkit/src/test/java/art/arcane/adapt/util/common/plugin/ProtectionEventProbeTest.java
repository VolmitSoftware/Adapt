package art.arcane.adapt.util.common.plugin;

import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.volmlib.util.event.ProtectionProbe;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerPickupItemEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProtectionEventProbeTest {
  private final ProbeListeners listeners = new ProbeListeners();

  @AfterEach
  void unregister() {
    listeners.close();
  }

  @Test
  void blockMutationProbesDispatchMarkedStandardEventsAndHonorDenial() {
    Player player = mock(Player.class);
    PlayerInventory inventory = mock(PlayerInventory.class);
    ItemStack held = stubStack(Material.STONE, 1);
    World world = mock(World.class);
    Block block = mock(Block.class);
    BlockState state = mock(BlockState.class);
    Location location = mock(Location.class);
    List<Event> events = new ArrayList<>();
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(world);
    when(player.getInventory()).thenReturn(inventory);
    when(inventory.getItemInMainHand()).thenReturn(held);
    when(block.getWorld()).thenReturn(world);
    when(block.getLocation()).thenReturn(location);
    when(block.getState()).thenReturn(state);
    listeners.every(EventPriority.NORMAL, (Event event) -> {
      assertThat(ProtectionEventProbe.isActive(event)).isTrue();
      assertThat(ProtectionProbe.isProbe(event)).as("other plugins can tell the probe from a real action").isTrue();
      events.add(event);
      if (event instanceof BlockBreakEvent blockBreakEvent) {
        blockBreakEvent.setCancelled(true);
      } else if (event instanceof BlockPlaceEvent blockPlaceEvent) {
        blockPlaceEvent.setBuild(false);
      }
    });

    boolean breakAllowed;
    boolean placeAllowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      breakAllowed = ProtectionEventProbe.attemptBlockBreakProbe(player, block);
      placeAllowed = ProtectionEventProbe.attemptBlockPlaceProbe(player, block);
    }

    assertThat(breakAllowed).isFalse();
    assertThat(placeAllowed).isFalse();
    assertThat(events).hasSize(2);
    BlockBreakEvent breakProbe = (BlockBreakEvent) events.get(0);
    assertThat(breakProbe.getBlock()).isSameAs(block);
    assertThat(breakProbe.getPlayer()).isSameAs(player);
    BlockPlaceEvent placeProbe = (BlockPlaceEvent) events.get(1);
    assertThat(placeProbe.getBlockPlaced()).isSameAs(block);
    assertThat(placeProbe.getBlockAgainst()).isSameAs(block);
    assertThat(placeProbe.getBlockReplacedState()).isSameAs(state);
    assertThat(placeProbe.getItemInHand()).isSameAs(held);
    assertThat(placeProbe.getPlayer()).isSameAs(player);
    assertThat(placeProbe.getHand()).isEqualTo(EquipmentSlot.HAND);
  }

  @Test
  void crossWorldSyntheticBlockUseRemainsAvailableOffFolia() {
    List<Event> seen = new ArrayList<>();
    listeners.every(EventPriority.NORMAL, seen::add);
    Player player = mock(Player.class);
    PlayerInventory inventory = mock(PlayerInventory.class);
    World playerWorld = mock(World.class);
    World blockWorld = mock(World.class);
    Block block = mock(Block.class);
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(playerWorld);
    when(player.getInventory()).thenReturn(inventory);
    when(block.getWorld()).thenReturn(blockWorld);

    boolean allowed;
    try (MockedStatic<J> scheduling = mockStatic(J.class);
         MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      scheduling.when(J::isFoliaThreading).thenReturn(false);
      allowed = ProtectionEventProbe.attemptBlockUse(player, block);
    }

    assertThat(allowed).isTrue();
    assertThat(seen).singleElement().isInstanceOf(PlayerInteractEvent.class);
  }

  @Test
  void nativeBlockBreakStillRejectsACrossWorldTarget() {
    Player player = mock(Player.class);
    World playerWorld = mock(World.class);
    World blockWorld = mock(World.class);
    Block block = mock(Block.class);
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(playerWorld);
    when(block.getWorld()).thenReturn(blockWorld);

    boolean allowed;
    try (MockedStatic<J> scheduling = mockStatic(J.class)) {
      scheduling.when(J::isFoliaThreading).thenReturn(false);
      allowed = ProtectionEventProbe.attemptBlockBreak(player, block);
    }

    assertThat(allowed).isFalse();
    verify(player, never()).breakBlock(block);
  }

  @Test
  void physicalMutationProbesRejectACrossWorldTarget() {
    List<Event> seen = new ArrayList<>();
    listeners.every(EventPriority.NORMAL, seen::add);
    Player player = mock(Player.class);
    World playerWorld = mock(World.class);
    World blockWorld = mock(World.class);
    Block block = mock(Block.class);
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(playerWorld);
    when(block.getWorld()).thenReturn(blockWorld);

    boolean breakAllowed;
    boolean placeAllowed;
    try (MockedStatic<J> scheduling = mockStatic(J.class);
         MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      scheduling.when(J::isFoliaThreading).thenReturn(false);
      breakAllowed = ProtectionEventProbe.attemptBlockBreakProbe(player, block);
      placeAllowed = ProtectionEventProbe.attemptBlockPlaceProbe(player, block);
    }

    assertThat(breakAllowed).isFalse();
    assertThat(placeAllowed).isFalse();
    assertThat(seen).isEmpty();
  }

  @Test
  void itemPickupDispatchesThePaperPickupEventSequence() {
    Player player = mock(Player.class);
    Item item = mock(Item.class);
    List<Class<? extends Event>> eventTypes = new ArrayList<>();
    List<Integer> remainingAmounts = new ArrayList<>();
    List<Integer> visibleAmounts = new ArrayList<>();
    when(player.getCanPickupItems()).thenReturn(true);
    AtomicReference<ItemStack> itemStack = stubEligiblePickup(player, item, 8);
    listeners.every(EventPriority.NORMAL, (Event event) -> {
      assertThat(ProtectionEventProbe.isActive(event)).isTrue();
      eventTypes.add(event.getClass());
      visibleAmounts.add(item.getItemStack().getAmount());
      if (event instanceof PlayerAttemptPickupItemEvent attemptEvent) {
        remainingAmounts.add(attemptEvent.getRemaining());
      } else if (event instanceof PlayerPickupItemEvent playerEvent) {
        remainingAmounts.add(playerEvent.getRemaining());
      } else if (event instanceof EntityPickupItemEvent entityEvent) {
        remainingAmounts.add(entityEvent.getRemaining());
      }
    });

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      allowed = ProtectionEventProbe.attemptItemPickup(player, item, 7);
    }

    assertThat(allowed).isTrue();
    assertThat(eventTypes).containsExactly(
        PlayerAttemptPickupItemEvent.class,
        PlayerPickupItemEvent.class,
        EntityPickupItemEvent.class
    );
    assertThat(remainingAmounts).containsExactly(7, 7, 7);
    assertThat(visibleAmounts).containsExactly(8, 1, 1);
    assertThat(itemStack.get().getAmount()).isEqualTo(8);
  }

  @Test
  void itemPickupStopsAtEveryCancelledStage() {
    List<Class<? extends Event>> stages = List.of(
        PlayerAttemptPickupItemEvent.class,
        PlayerPickupItemEvent.class,
        EntityPickupItemEvent.class
    );

    for (Class<? extends Event> deniedStage : stages) {
      listeners.close();
      Player player = mock(Player.class);
      Item item = mock(Item.class);
        List<Class<? extends Event>> dispatched = new ArrayList<>();
      when(player.getCanPickupItems()).thenReturn(true);
      stubEligiblePickup(player, item, 8);
      listeners.every(EventPriority.NORMAL, (Event event) -> {
        dispatched.add(event.getClass());
        if (deniedStage.isInstance(event)) {
          ((Cancellable) event).setCancelled(true);
        }
      });

      boolean allowed;
      try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
          allowed = ProtectionEventProbe.attemptItemPickup(player, item, -3);
      }

      assertThat(allowed).as(deniedStage.getSimpleName()).isFalse();
      assertThat(dispatched).as(deniedStage.getSimpleName())
          .containsExactlyElementsOf(stages.subList(0, stages.indexOf(deniedStage) + 1));
    }
  }

  @Test
  void itemPickupHonorsPlayersWithPickupDisabled() {
    Player player = mock(Player.class);
    Item item = mock(Item.class);
    List<Class<? extends Event>> dispatched = new ArrayList<>();
    when(player.getCanPickupItems()).thenReturn(false);
    stubEligiblePickup(player, item, 1);
    listeners.every(EventPriority.NORMAL, (Event event) -> {
      dispatched.add(event.getClass());
    });

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      allowed = ProtectionEventProbe.attemptItemPickup(player, item, 0);
    }

    assertThat(allowed).isFalse();
    assertThat(dispatched).containsExactly(
        PlayerAttemptPickupItemEvent.class,
        PlayerPickupItemEvent.class
    );
  }

  @Test
  void itemPickupWithNoCapacityOnlyDispatchesTheAttemptEvent() {
    Player player = mock(Player.class);
    Item item = mock(Item.class);
    List<Class<? extends Event>> dispatched = new ArrayList<>();
    stubEligiblePickup(player, item, 8);
    listeners.every(EventPriority.NORMAL, (Event event) -> {
      dispatched.add(event.getClass());
    });

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      allowed = ProtectionEventProbe.attemptItemPickup(player, item, 8);
    }

    assertThat(allowed).isFalse();
    assertThat(dispatched).containsExactly(PlayerAttemptPickupItemEvent.class);
  }

  @Test
  void entityItemPickupDispatchesOnlyTheEntityPickupEventWithTheMobAsPicker() {
    IronGolem golem = mock(IronGolem.class);
    Item item = mock(Item.class);
    List<Event> dispatched = new ArrayList<>();
    List<Integer> visibleAmounts = new ArrayList<>();
    AtomicReference<ItemStack> itemStack = stubEligibleMobPickup(golem, item, 8);
    listeners.every(EventPriority.NORMAL, (Event event) -> {
      assertThat(ProtectionEventProbe.isActive(event)).isTrue();
      dispatched.add(event);
      visibleAmounts.add(item.getItemStack().getAmount());
    });

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class); MockedStatic<J> scheduling = mockStatic(J.class)) {
      scheduling.when(() -> J.isOwnedByCurrentRegion(item)).thenReturn(true);
      allowed = ProtectionEventProbe.attemptEntityItemPickup(golem, item, 7);
    }

    assertThat(allowed).isTrue();
    assertThat(dispatched).hasSize(1);
    assertThat(dispatched.getFirst()).isInstanceOfSatisfying(EntityPickupItemEvent.class, event -> {
      assertThat(event.getEntity()).isSameAs(golem);
      assertThat(event.getRemaining()).isEqualTo(7);
    });
    assertThat(visibleAmounts).containsExactly(1);
    assertThat(itemStack.get().getAmount()).isEqualTo(8);
  }

  @Test
  void entityItemPickupHonorsACancelledEventAndRestoresTheStack() {
    IronGolem golem = mock(IronGolem.class);
    Item item = mock(Item.class);
    AtomicReference<ItemStack> itemStack = stubEligibleMobPickup(golem, item, 8);
    listeners.every(EventPriority.NORMAL, (Event event) -> ((Cancellable) event).setCancelled(true));

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class); MockedStatic<J> scheduling = mockStatic(J.class)) {
      scheduling.when(() -> J.isOwnedByCurrentRegion(item)).thenReturn(true);
      allowed = ProtectionEventProbe.attemptEntityItemPickup(golem, item, 0);
    }

    assertThat(allowed).isFalse();
    assertThat(itemStack.get().getAmount()).isEqualTo(8);
  }

  @Test
  void entityItemPickupNeedsTheItemInTheCurrentRegionAndSomethingToTake() {
    List<Event> seen = new ArrayList<>();
    listeners.every(EventPriority.NORMAL, seen::add);
    IronGolem golem = mock(IronGolem.class);
    Item item = mock(Item.class);
    stubEligibleMobPickup(golem, item, 8);

    boolean foreign;
    boolean nothing;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class); MockedStatic<J> scheduling = mockStatic(J.class)) {
      foreign = ProtectionEventProbe.attemptEntityItemPickup(golem, item, 0);
      scheduling.when(() -> J.isOwnedByCurrentRegion(item)).thenReturn(true);
      nothing = ProtectionEventProbe.attemptEntityItemPickup(golem, item, 8);
    }

    assertThat(foreign).isFalse();
    assertThat(nothing).isFalse();
    assertThat(seen).isEmpty();
  }

  @Test
  void pendingBlockDropUsesPickupEventsBeforeTheEntityIsSpawned() {
    Player player = mock(Player.class);
    Item item = mock(Item.class);
    World world = mock(World.class);
    Location source = mock(Location.class);
    List<Class<? extends Event>> dispatched = new ArrayList<>();
    AtomicReference<ItemStack> itemStack = new AtomicReference<>(stubStack(Material.STONE, 8));
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(world);
    when(player.getCanPickupItems()).thenReturn(true);
    when(item.isValid()).thenReturn(false);
    when(item.getWorld()).thenReturn(world);
    when(item.getItemStack()).thenAnswer(invocation -> itemStack.get());
    when(source.getWorld()).thenReturn(world);
    doAnswer(invocation -> {
      ItemStack replacement = invocation.getArgument(0);
      itemStack.set(replacement.clone());
      return null;
    }).when(item).setItemStack(any(ItemStack.class));
    listeners.every(EventPriority.NORMAL, (Event event) -> {
      dispatched.add(event.getClass());
    });

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      allowed = ProtectionEventProbe.attemptBlockDropPickup(player, item, 4, source);
    }

    assertThat(allowed).isTrue();
    assertThat(dispatched).containsExactly(
        PlayerAttemptPickupItemEvent.class,
        PlayerPickupItemEvent.class,
        EntityPickupItemEvent.class
    );
    assertThat(itemStack.get().getAmount()).isEqualTo(8);
  }

  @Test
  void livePickupRejectsAnUnspawnedItemWithoutDispatching() {
    List<Event> seen = new ArrayList<>();
    listeners.every(EventPriority.NORMAL, seen::add);
    Player player = mock(Player.class);
    Item item = mock(Item.class);
    World world = mock(World.class);
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(world);
    when(item.getWorld()).thenReturn(world);
    when(item.isValid()).thenReturn(false);

    boolean allowed;
    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      allowed = ProtectionEventProbe.attemptItemPickup(player, item, 0);
    }

    assertThat(allowed).isFalse();
    assertThat(seen).isEmpty();
  }

  @Test
  void announceAlwaysClearsTheScopedProbeMarker() {
    Player player = mock(Player.class);
    Block block = mock(Block.class);
    PlayerInteractEvent event = new PlayerInteractEvent(
        player, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP, EquipmentSlot.HAND);
    PluginManager pluginManager = mock(PluginManager.class);
    doAnswer(invocation -> {
      assertThat(ProtectionEventProbe.isActive(event)).isTrue();
      throw new IllegalStateException("listener failure");
    }).when(pluginManager).callEvent(event);

    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);
      assertThatThrownBy(() -> ProtectionEventProbe.announce(event))
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("listener failure");
    }

    assertThat(ProtectionEventProbe.isActive(event)).isFalse();
  }

  @Test
  void aFailingListenerDoesNotStopTheProbeOrLeaveItMarked() {
    Player player = mock(Player.class);
    Block block = mock(Block.class);
    PlayerInteractEvent event = new PlayerInteractEvent(
        player, Action.RIGHT_CLICK_BLOCK, null, block, BlockFace.UP, EquipmentSlot.HAND);
    List<EventPriority> reached = new ArrayList<>();
    listeners.every(EventPriority.LOW, (Event seen) -> {
      throw new IllegalStateException("listener failure");
    });
    listeners.every(EventPriority.HIGH, (Event seen) -> {
      assertThat(ProtectionEventProbe.isActive(seen)).isTrue();
      reached.add(EventPriority.HIGH);
    });

    ProtectionEventProbe.probe(event);

    assertThat(reached).containsExactly(EventPriority.HIGH);
    assertThat(ProtectionEventProbe.isActive(event)).isFalse();
  }

  @Test
  void probesNeverReachMonitorListeners() {
    Player player = mock(Player.class);
    PlayerInventory inventory = mock(PlayerInventory.class);
    World world = mock(World.class);
    Block block = mock(Block.class);
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(world);
    when(player.getInventory()).thenReturn(inventory);
    ItemStack held = stubStack(Material.STONE, 1);
    BlockState state = mock(BlockState.class);
    when(inventory.getItemInMainHand()).thenReturn(held);
    when(block.getWorld()).thenReturn(world);
    when(block.getState()).thenReturn(state);
    List<Event> asked = new ArrayList<>();
    List<Event> observed = new ArrayList<>();
    listeners.every(EventPriority.HIGHEST, asked::add);
    listeners.every(EventPriority.MONITOR, observed::add);

    try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(player, block)).isTrue();
      assertThat(ProtectionEventProbe.attemptBlockPlaceProbe(player, block)).isTrue();
      assertThat(ProtectionEventProbe.attemptBlockUse(player, block)).isTrue();
    }

    assertThat(asked).hasSize(3);
    assertThat(observed).as("reward and logging plugins watch MONITOR for real actions").isEmpty();
  }

  @Test
  void aNonOpCannotBreakPlaceOrUseInsideSpawnProtection() {
    Player player = spawnPlayer(false);
    Block inside = spawnBlock(3, 3);
    List<Event> seen = new ArrayList<>();
    listeners.every(EventPriority.NORMAL, seen::add);

    try (MockedStatic<Bukkit> bukkit = spawnServer(16, true)) {
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(player, inside)).isFalse();
      assertThat(ProtectionEventProbe.attemptBlockPlaceProbe(player, inside)).isFalse();
      assertThat(ProtectionEventProbe.attemptBlockUse(player, inside)).isFalse();
      assertThat(ProtectionEventProbe.attemptBlockBreak(player, inside)).isFalse();
    }

    assertThat(seen).isEmpty();
    verify(player, never()).breakBlock(any(Block.class));
  }

  @Test
  void spawnProtectionSparesOpsTheEdgeBeyondTheRadiusAndServersWithoutOps() {
    Player member = spawnPlayer(false);
    Player op = spawnPlayer(true);
    Block inside = spawnBlock(3, 3);
    Block edge = spawnBlock(16, -16);
    Block beyond = spawnBlock(17, 0);
    when(member.breakBlock(beyond)).thenReturn(true);

    try (MockedStatic<Bukkit> bukkit = spawnServer(16, true)) {
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(op, inside)).isTrue();
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(member, edge)).isFalse();
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(member, beyond)).isTrue();
      assertThat(ProtectionEventProbe.attemptBlockBreak(member, beyond)).isTrue();
    }
    try (MockedStatic<Bukkit> bukkit = spawnServer(16, false)) {
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(member, inside)).isTrue();
    }
    try (MockedStatic<Bukkit> bukkit = spawnServer(0, true)) {
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(member, inside)).isTrue();
    }
  }

  @Test
  void spawnProtectionCoversOnlyTheMainWorld() {
    Player player = spawnPlayer(false);
    World nether = mock(World.class);
    when(player.getWorld()).thenReturn(nether);
    Block block = mock(Block.class);
    when(block.getWorld()).thenReturn(nether);
    when(block.getX()).thenReturn(0);
    when(block.getZ()).thenReturn(0);

    try (MockedStatic<Bukkit> bukkit = spawnServer(16, true)) {
      assertThat(ProtectionEventProbe.attemptBlockBreakProbe(player, block)).isTrue();
    }
  }

  @Test
  void remainingAfterPickupCountsMergesAndEmptyStorageSlots() {
    Inventory inventory = mock(Inventory.class);
    ItemStack requested = stubStack(Material.STONE, 120);
    ItemStack partial = stubStack(Material.STONE, 32);
    ItemStack full = stubStack(Material.DIRT, 64);
    when(inventory.getMaxStackSize()).thenReturn(64);
    when(inventory.getStorageContents()).thenReturn(new ItemStack[]{
        partial,
        full,
        null
    });

    assertThat(ProtectionEventProbe.remainingAfterPickup(inventory, requested)).isEqualTo(24);
  }

  private final World overworld = mock(World.class);

  private Player spawnPlayer(boolean op) {
    Player player = mock(Player.class);
    PlayerInventory inventory = mock(PlayerInventory.class);
    when(player.isOnline()).thenReturn(true);
    when(player.isOp()).thenReturn(op);
    when(player.getWorld()).thenReturn(overworld);
    when(player.getInventory()).thenReturn(inventory);
    return player;
  }

  private Block spawnBlock(int dx, int dz) {
    Block block = mock(Block.class);
    when(block.getWorld()).thenReturn(overworld);
    when(block.getX()).thenReturn(100 + dx);
    when(block.getZ()).thenReturn(-40 + dz);
    BlockState state = mock(BlockState.class);
    when(block.getState()).thenReturn(state);
    return block;
  }

  private MockedStatic<Bukkit> spawnServer(int radius, boolean anyOps) {
    Location spawn = mock(Location.class);
    when(spawn.getBlockX()).thenReturn(100);
    when(spawn.getBlockZ()).thenReturn(-40);
    when(overworld.getSpawnLocation()).thenReturn(spawn);
    List<World> worlds = List.of(overworld, mock(World.class));
    MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
    bukkit.when(Bukkit::getSpawnRadius).thenReturn(radius);
    bukkit.when(Bukkit::getWorlds).thenReturn(worlds);
    Set<OfflinePlayer> operators = anyOps ? Set.of(mock(OfflinePlayer.class)) : Set.of();
    bukkit.when(Bukkit::getOperators).thenReturn(operators);
    return bukkit;
  }

  private AtomicReference<ItemStack> stubEligiblePickup(Player player, Item item, int amount) {
    World world = mock(World.class);
    AtomicReference<ItemStack> stack = new AtomicReference<>(stubStack(Material.STONE, amount));
    when(player.isOnline()).thenReturn(true);
    when(player.getWorld()).thenReturn(world);
    when(item.isValid()).thenReturn(true);
    when(item.getWorld()).thenReturn(world);
    when(item.getItemStack()).thenAnswer(invocation -> stack.get());
    doAnswer(invocation -> {
      ItemStack replacement = invocation.getArgument(0);
      stack.set(replacement.clone());
      return null;
    }).when(item).setItemStack(any(ItemStack.class));
    return stack;
  }

  private AtomicReference<ItemStack> stubEligibleMobPickup(IronGolem golem, Item item, int amount) {
    World world = mock(World.class);
    AtomicReference<ItemStack> stack = new AtomicReference<>(stubStack(Material.STONE, amount));
    when(golem.getWorld()).thenReturn(world);
    when(item.isValid()).thenReturn(true);
    when(item.getWorld()).thenReturn(world);
    when(item.getItemStack()).thenAnswer(invocation -> stack.get());
    doAnswer(invocation -> {
      ItemStack replacement = invocation.getArgument(0);
      stack.set(replacement.clone());
      return null;
    }).when(item).setItemStack(any(ItemStack.class));
    return stack;
  }

  private ItemStack stubStack(Material material, int amount) {
    ItemStack stack = mock(ItemStack.class);
    AtomicInteger currentAmount = new AtomicInteger(amount);
    when(stack.getType()).thenReturn(material);
    when(stack.getAmount()).thenAnswer(invocation -> currentAmount.get());
    when(stack.getMaxStackSize()).thenReturn(64);
    when(stack.isSimilar(any(ItemStack.class))).thenAnswer(invocation -> {
      ItemStack other = invocation.getArgument(0);
      return other != null && other.getType() == material;
    });
    when(stack.clone()).thenAnswer(invocation -> stubStack(material, currentAmount.get()));
    doAnswer(invocation -> {
      currentAmount.set(invocation.getArgument(0));
      return null;
    }).when(stack).setAmount(anyInt());
    return stack;
  }
}
