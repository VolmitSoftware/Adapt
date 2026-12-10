package art.arcane.adapt.content.adaptation.rift;


import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.integration.PluginContainer;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.Chunks;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Opens a container far away for a player: loads and holds its chunk while the view is open, checks the container is
 * still there and that the player may open it, and closes the view when the container breaks, burns, moves or
 * unloads. Rift Access opens its bound pearl's container through it, Pocket Realm the containers beside its anchors.
 */
public final class RiftRemoteContainers {
  private static final String SKIN = "rift:remote";
  private static final String TITLE = "adapt.window.rift_container";
  private static final int PENDING_OPEN_TIMEOUT_TICKS = 40;
  private static final long BLOCK_WATCH_PERIOD_TICKS = 1L;
  private static final AtomicLong TICKET_OWNER_SEQUENCE = new AtomicLong();
  /** Which registries hold each chunk's shared ticket; the ticket goes when the last holder lets go. Guarded by itself. */
  private static final Map<RiftAccessViewRegistry.ChunkKey, Set<Long>> TICKET_HOLDERS = new HashMap<>();

  private final Adaptation<?> owner;
  private final Consumer<PlayerRef> opened;
  private final Consumer<PlayerRef> failed;
  private final RiftAccessViewRegistry activeViews = new RiftAccessViewRegistry();
  private final ConcurrentMap<RiftAccessViewRegistry.ChunkKey, Loc> ticketAnchors = new ConcurrentHashMap<>();
  private final AtomicBoolean acceptingViews = new AtomicBoolean(true);
  private final Map<UUID, Anchor> tears = new ConcurrentHashMap<>();
  private final long ticketOwner = TICKET_OWNER_SEQUENCE.incrementAndGet();

  /** {@code opened} and {@code failed} run on the player's thread after a view opens or would not open. */
  public RiftRemoteContainers(Adaptation<?> owner, Consumer<PlayerRef> opened, Consumer<PlayerRef> failed) {
    this.owner = Objects.requireNonNull(owner);
    this.opened = Objects.requireNonNull(opened);
    this.failed = Objects.requireNonNull(failed);
  }

  /** Opens the container at {@code target} for {@code player} while {@code allowed} still holds for them. */
  public void open(PlayerRef player, Loc target, Predicate<PlayerRef> allowed) {
    Loc block = blockLocation(target);
    UUID playerId = player.uuid();
    Chunks.load(block, () -> {
      if (!acceptingViews.get()) {
        return;
      }
      if (!AdaptApi.scheduler().runAt(block, () -> prepareRemoteOpen(player, playerId, block, allowed))) {
        scheduleOpenFailure(player);
      }
    });
  }

  /** Whether the player may open every part of a container ({@code blocks}, as {@link ProtectionProbes#containerBlocks}). */
  public boolean canOpen(PlayerRef player, List<BlockRef> blocks, Loc target) {
    if (AdaptApi.scheduler().isRegionized() && !areContainerRegionsOwned(blocks)) {
      return false;
    }
    for (BlockRef block : blocks) {
      if (!owner.canAccessChest(player, block.location())) {
        return false;
      }
    }
    try {
      return ProtectionProbes.attemptContainerOpen(player, blocks);
    } catch (Throwable error) {
      AdaptApi.log().error("Failed to check container access for " + player.name() + " at " + target + ".", null);
      AdaptApi.log().error("RiftRemoteContainers failed", error);
      return false;
    }
  }

  public void blockChanged(BlockRef block) {
    releaseSessions(activeViews.closeBlock(blockKey(block.location())), true);
  }

  public void viewClosed(PlayerRef player) {
    endTear(player.uuid());
    releaseSession(activeViews.closeView(player.uuid(), player.openMenuInventory()), false);
  }

  public void playerLeft(UUID player) {
    endTear(player);
    releaseSession(activeViews.closePlayer(player), false);
  }

  public void closeFor(UUID player) {
    endTear(player);
    releaseSession(activeViews.closePlayer(player), true);
  }

  /**
   * The small rift window that hangs in front of the player's eyes while the remote container is open; the view
   * cannot turn while the container is open, so it is held at one point.
   */
  private void showTear(PlayerRef player, Loc target) {
    Loc eye = player.eyeLocation();
    Loc at = eye.add(eye.direction().multiply(0.8D));
    FxCue cue = new FxCue(RiftCues.ACCESS_TEAR, FxArgs.builder().vector("to", target.position()).build());
    AnchorSpec spec = new AnchorSpec(RiftCues.ANCHOR_CHANNEL, "access:" + player.uuid(), cue, 0, false);
    AnchorPort.current().place(at, spec).ifPresent((Anchor tear) -> tears.put(player.uuid(), tear));
  }

  private void endTear(UUID player) {
    Anchor tear = tears.remove(player);
    if (tear != null) {
      tear.remove();
    }
  }

  public void chunkUnloaded(WorldRef world, int chunkX, int chunkZ) {
    RiftAccessViewRegistry.ChunkKey chunkKey = new RiftAccessViewRegistry.ChunkKey(world.uid(), chunkX, chunkZ);
    releaseSessions(activeViews.closeChunk(chunkKey), true);
    releaseTicketOwned(chunkKey, false);
  }

  /** Closes every view and releases every chunk; nothing opens afterwards. */
  public void shutdown() {
    if (!acceptingViews.compareAndSet(true, false)) {
      return;
    }
    for (RiftAccessViewRegistry.Session session : activeViews.drain()) {
      closeSessionView(session);
    }
    for (RiftAccessViewRegistry.ChunkKey chunkKey : new HashSet<>(ticketAnchors.keySet())) {
      releaseTicketIfUnused(chunkKey);
    }
  }

  private void prepareRemoteOpen(PlayerRef player, UUID playerId, Loc target, Predicate<PlayerRef> allowed) {
    if (!acceptingViews.get()) {
      return;
    }

    BlockRef block = target.world().blockAt(target);
    List<BlockRef> physicalBlocks = ProtectionProbes.containerBlocks(block, false);
    if (AdaptApi.scheduler().isRegionized() && !areContainerRegionsOwned(physicalBlocks)) {
      scheduleOpenFailure(player);
      return;
    }
    PluginContainer advancedChest = Integrations.pluginContainer(target);
    if (advancedChest == PluginContainer.FAILED) {
      scheduleOpenFailure(player);
      return;
    }
    boolean hasInventory = false;
    if (advancedChest == PluginContainer.NONE) {
      if (!ItemKinds.isStorage(block.state()) || block.container() == null) {
        scheduleOpenFailure(player);
        return;
      }
      hasInventory = true;
    }
    List<BlockRef> containerBlocks = ProtectionProbes.containerBlocks(block, hasInventory);
    ContainerTargets containerTargets = containerTargets(containerBlocks);

    RiftAccessViewRegistry.Registration registration = activeViews.register(
        playerId,
        containerTargets.blockKeys(),
        containerTargets.chunkAnchors().keySet()
    );
    if (registration == null) {
      return;
    }
    RiftAccessViewRegistry.Session retired = registration.retired();
    if (retired != null) {
      closeSessionView(retired);
      releaseTicketsIfUnused(retired.chunkKeys());
    }

    RiftAccessViewRegistry.Session session = registration.session();
    if (!ensureTickets(containerTargets.chunkAnchors())) {
      cancelSession(session);
      scheduleOpenFailure(player);
      return;
    }
    if (!acceptingViews.get() || !activeViews.isCurrent(session)) {
      cancelSession(session);
      return;
    }

    if (!AdaptApi.scheduler().runAt(target, () -> expirePendingSession(session), PENDING_OPEN_TIMEOUT_TICKS)) {
      cancelSession(session);
      scheduleOpenFailure(player);
      return;
    }

    if (!AdaptApi.scheduler().runEntity(player, () -> completeRemoteOpen(player, session, target, containerBlocks, allowed))) {
      cancelSession(session);
    }
  }

  private void completeRemoteOpen(PlayerRef player, RiftAccessViewRegistry.Session session, Loc target,
                                  List<BlockRef> expectedContainerBlocks, Predicate<PlayerRef> allowed) {
    if (!acceptingViews.get() || !activeViews.isCurrent(session)) {
      cancelSession(session);
      return;
    }
    if (!player.isOnline()) {
      cancelSession(session);
      return;
    }
    if (AdaptApi.scheduler().isRegionized() && !areContainerRegionsOwned(expectedContainerBlocks)) {
      cancelSession(session);
      showOpenFailure(player);
      return;
    }

    BlockRef currentBlock = target.world().blockAt(target);
    List<BlockRef> physicalBlocks = ProtectionProbes.containerBlocks(currentBlock, false);
    if (AdaptApi.scheduler().isRegionized() && !areContainerRegionsOwned(physicalBlocks)) {
      cancelSession(session);
      showOpenFailure(player);
      return;
    }
    List<BlockRef> currentContainerBlocks;
    PluginContainer currentAdvancedChest = Integrations.pluginContainer(target);
    if (currentAdvancedChest == PluginContainer.FAILED) {
      cancelSession(session);
      showOpenFailure(player);
      return;
    }
    if (currentAdvancedChest == PluginContainer.NONE) {
      if (!ItemKinds.isStorage(currentBlock.state()) || currentBlock.container() == null) {
        cancelSession(session);
        showOpenFailure(player);
        return;
      }
      currentContainerBlocks = ProtectionProbes.containerBlocks(currentBlock, true);
    } else {
      if (!ItemKinds.isStorage(currentBlock.state())) {
        cancelSession(session);
        showOpenFailure(player);
        return;
      }
      currentContainerBlocks = physicalBlocks;
    }

    if (!containerTargets(currentContainerBlocks).blockKeys().equals(session.blockKeys())
        || !allowed.test(player)
        || !canOpen(player, currentContainerBlocks, target)) {
      cancelSession(session);
      showOpenFailure(player);
      return;
    }

    InventoryRef view = null;
    try {
      if (currentAdvancedChest == PluginContainer.PRESENT) {
        InventoryRef openedView = Integrations.openPluginContainer(player, target).orElse(null);
        if (openedView == null) {
          cancelSession(session);
          return;
        }
        view = openedView;
      } else {
        view = AdaptApi.platform().menus().openContainer(player, currentBlock, Text.key(TITLE).resolve(player),
            new WindowLook(SKIN, owner.getSkillId().path(), currentBlock.type()));
      }

      if (view == null || !activeViews.activate(session, view)) {
        closeViewIfCurrent(player, view);
        cancelSession(session);
        return;
      }
      if (!watchBlocks(session, target, currentContainerBlocks)) {
        closeViewIfCurrent(player, view);
        cancelSession(session);
        showOpenFailure(player);
        return;
      }

      opened.accept(player);
      showTear(player, target);
    } catch (Throwable error) {
      AdaptApi.log().error("Failed to open a remote container for " + player.name() + " at " + target + ".", null);
      AdaptApi.log().error("RiftRemoteContainers failed", error);
      closeViewIfCurrent(player, view);
      cancelSession(session);
      showOpenFailure(player);
    }
  }

  /**
   * The remote view skips the vanilla reach check, and on Bukkit that also skips the check that the container is
   * still there. /setblock, WorldEdit and other plugins replace blocks without an event, so every tick the open view
   * re-reads its blocks and closes when one is no longer the container it opened.
   */
  private boolean watchBlocks(RiftAccessViewRegistry.Session session, Loc target, List<BlockRef> blocks) {
    List<WatchedBlock> watched = new ArrayList<>(blocks.size());
    for (BlockRef block : blocks) {
      watched.add(new WatchedBlock(block, block.type()));
    }
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    TaskHandle handle = AdaptApi.scheduler().repeatAt(target, () -> {
      if (!acceptingViews.get() || !activeViews.isCurrent(session)) {
        stopWatching(task);
        return;
      }
      for (WatchedBlock entry : watched) {
        if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(entry.block().location())) {
          continue;
        }
        if (!entry.block().type().equals(entry.type())) {
          stopWatching(task);
          blockChanged(entry.block());
          return;
        }
      }
    }, BLOCK_WATCH_PERIOD_TICKS, BLOCK_WATCH_PERIOD_TICKS);
    task.set(handle);
    return !handle.isCancelled();
  }

  private static void stopWatching(AtomicReference<TaskHandle> task) {
    TaskHandle handle = task.get();
    if (handle != null) {
      handle.cancel();
    }
  }

  private void closeViewIfCurrent(PlayerRef player, InventoryRef view) {
    if (view != null && view.equals(player.openMenuInventory())) {
      player.closeInventory();
    }
  }

  private void showOpenFailure(PlayerRef player) {
    failed.accept(player);
  }

  private void scheduleOpenFailure(PlayerRef player) {
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline()) {
        showOpenFailure(player);
      }
    });
  }

  private void releaseSessions(List<RiftAccessViewRegistry.Session> sessions, boolean closeViews) {
    if (sessions.isEmpty()) {
      return;
    }

    Set<RiftAccessViewRegistry.ChunkKey> chunks = new HashSet<>();
    for (RiftAccessViewRegistry.Session session : sessions) {
      if (closeViews) {
        closeSessionView(session);
      }
      chunks.addAll(session.chunkKeys());
    }
    for (RiftAccessViewRegistry.ChunkKey chunkKey : chunks) {
      releaseTicketIfUnused(chunkKey);
    }
  }

  private void releaseSession(RiftAccessViewRegistry.Session session, boolean closeView) {
    if (session == null) {
      return;
    }
    if (closeView) {
      closeSessionView(session);
    }
    releaseTicketsIfUnused(session.chunkKeys());
  }

  private void cancelSession(RiftAccessViewRegistry.Session session) {
    RiftAccessViewRegistry.Session cancelled = activeViews.cancel(session);
    if (cancelled != null) {
      releaseSession(cancelled, false);
      return;
    }
    releaseTicketsIfUnused(session.chunkKeys());
  }

  private void expirePendingSession(RiftAccessViewRegistry.Session session) {
    if (activeViews.isPending(session)) {
      cancelSession(session);
    }
  }

  private void closeSessionView(RiftAccessViewRegistry.Session session) {
    Object viewIdentity = session.viewIdentity();
    if (viewIdentity == null) {
      return;
    }
    PlayerRef player = AdaptApi.platform().host().player(session.playerId());
    if (player == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      InventoryRef current = player.openMenuInventory();
      if (!activeViews.tracksView(session.playerId(), viewIdentity)
          && viewIdentity.equals(current)) {
        player.closeInventory();
      }
    });
  }

  private boolean ensureTickets(Map<RiftAccessViewRegistry.ChunkKey, Loc> chunkAnchors) {
    for (Map.Entry<RiftAccessViewRegistry.ChunkKey, Loc> entry : chunkAnchors.entrySet()) {
      if (!ensureTicket(entry.getValue(), entry.getKey())) {
        return false;
      }
    }
    return true;
  }

  private boolean ensureTicket(Loc target, RiftAccessViewRegistry.ChunkKey chunkKey) {
    Loc anchor = blockLocation(target);
    if (ticketAnchors.putIfAbsent(chunkKey, anchor) != null) {
      return true;
    }

    synchronized (TICKET_HOLDERS) {
      Set<Long> holders = TICKET_HOLDERS.computeIfAbsent(chunkKey,
          (RiftAccessViewRegistry.ChunkKey ignored) -> new HashSet<>());
      boolean first = holders.isEmpty();
      holders.add(ticketOwner);
      if (!first) {
        return true;
      }
      try {
        target.world().addChunkTicket(chunkKey.x(), chunkKey.z());
        return true;
      } catch (Throwable error) {
        ticketAnchors.remove(chunkKey, anchor);
        TICKET_HOLDERS.remove(chunkKey);
        AdaptApi.log().error("Failed to retain the remote container chunk ticket at " + target + ".", null);
        AdaptApi.log().error("RiftRemoteContainers failed", error);
        return false;
      }
    }
  }

  private void releaseTicketIfUnused(RiftAccessViewRegistry.ChunkKey chunkKey) {
    if (activeViews.requiresTicket(chunkKey)) {
      return;
    }
    Loc anchor = ticketAnchors.get(chunkKey);
    if (anchor == null) {
      return;
    }
    if (!AdaptApi.scheduler().runAt(anchor, () -> releaseTicketOwned(chunkKey, true))) {
      AdaptApi.log().error("Failed to schedule remote container chunk-ticket release at " + anchor + ".", null);
    }
  }

  private void releaseTicketsIfUnused(Set<RiftAccessViewRegistry.ChunkKey> chunkKeys) {
    for (RiftAccessViewRegistry.ChunkKey chunkKey : chunkKeys) {
      releaseTicketIfUnused(chunkKey);
    }
  }

  private void releaseTicketOwned(RiftAccessViewRegistry.ChunkKey chunkKey, boolean requestUnload) {
    if (activeViews.requiresTicket(chunkKey)) {
      return;
    }

    Loc anchor = ticketAnchors.get(chunkKey);
    if (anchor == null) {
      return;
    }
    synchronized (TICKET_HOLDERS) {
      Set<Long> holders = TICKET_HOLDERS.get(chunkKey);
      if (holders == null || !holders.contains(ticketOwner) || holders.size() > 1) {
        if (holders != null) {
          holders.remove(ticketOwner);
        }
        ticketAnchors.remove(chunkKey, anchor);
        return;
      }
      try {
        anchor.world().removeChunkTicket(chunkKey.x(), chunkKey.z());
        if (requestUnload) {
          anchor.world().requestChunkUnload(chunkKey.x(), chunkKey.z());
        }
        ticketAnchors.remove(chunkKey, anchor);
        TICKET_HOLDERS.remove(chunkKey);
      } catch (Throwable error) {
        AdaptApi.log().error("Failed to release the remote container chunk ticket at " + anchor + ".", null);
        AdaptApi.log().error("RiftRemoteContainers failed", error);
      }
    }
  }

  private static Loc blockLocation(Loc location) {
    return new Loc(location.world(), location.blockX(), location.blockY(), location.blockZ());
  }

  private static RiftAccessViewRegistry.BlockKey blockKey(Loc location) {
    return new RiftAccessViewRegistry.BlockKey(location.world().uid(),
        location.blockX(), location.blockY(), location.blockZ());
  }

  private static RiftAccessViewRegistry.ChunkKey chunkKey(Loc location) {
    return new RiftAccessViewRegistry.ChunkKey(location.world().uid(),
        location.blockX() >> 4, location.blockZ() >> 4);
  }

  static boolean areContainerRegionsOwned(List<BlockRef> blocks) {
    for (BlockRef block : blocks) {
      if (!AdaptApi.scheduler().owns(block.location())) {
        return false;
      }
    }
    return true;
  }

  static ContainerTargets containerTargets(List<BlockRef> blocks) {
    Set<RiftAccessViewRegistry.BlockKey> blockKeys = new LinkedHashSet<>();
    Map<RiftAccessViewRegistry.ChunkKey, Loc> chunkAnchors = new LinkedHashMap<>();
    for (BlockRef block : blocks) {
      Loc location = blockLocation(block.location());
      blockKeys.add(blockKey(location));
      chunkAnchors.putIfAbsent(chunkKey(location), location);
    }
    return new ContainerTargets(Set.copyOf(blockKeys), Map.copyOf(chunkAnchors));
  }

  private record WatchedBlock(BlockRef block, Id type) {
  }

  record ContainerTargets(
      Set<RiftAccessViewRegistry.BlockKey> blockKeys,
      Map<RiftAccessViewRegistry.ChunkKey, Loc> chunkAnchors
  ) {
  }
}
