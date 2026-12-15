package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.client.link.ClientLink;
import art.arcane.adapt.client.link.ClientSessions;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.link.FidelityLinkTransport;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.FxFrameCodec;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.fx.MarkFrames;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * {@link ClientLink} over the {@code adapt:ui} plugin messaging channel. A client may send its hello before the server
 * sees the channel registration; the accept is then held until {@link PlayerRegisterChannelEvent}. Inbound payloads go
 * to the running {@link ClientUiService}. It also carries {@code adapt:fx} for the shapes, cues, marks and station
 * headers a Bukkit server serves.
 */
public final class BukkitClientLink implements ClientLink, ScreenPort, PluginMessageListener, Listener {
  private static final int STATION_HEADER_VERSION = 15;
  private static volatile BukkitClientLink installed;

  private final Plugin plugin;
  private final Map<UUID, byte[]> heldAccepts = new ConcurrentHashMap<>();
  private final Map<UUID, OpenHeader> headers = new ConcurrentHashMap<>();
  private final FxTransport fx = new FxTransport();
  private boolean acceptingHeaders = true;

  private BukkitClientLink(Plugin plugin) {
    this.plugin = Objects.requireNonNull(plugin, "plugin");
  }

  public static void install(Plugin plugin) {
    BukkitClientLink link = new BukkitClientLink(plugin);
    Messenger messenger = plugin.getServer().getMessenger();
    messenger.registerOutgoingPluginChannel(plugin, ClientProtocol.CHANNEL);
    messenger.registerIncomingPluginChannel(plugin, ClientProtocol.CHANNEL, link);
    messenger.registerOutgoingPluginChannel(plugin, FidelityProtocol.FX_CHANNEL);
    plugin.getServer().getPluginManager().registerEvents(link, plugin);
    AdaptPorts.install(ClientLink.class, link);
    AdaptPorts.install(FidelityChannels.Transport.class, link.fx);
    AdaptPorts.install(ClientFeatures.class, link.fx);
    AdaptPorts.install(ScreenPort.class, link);
    AdaptPorts.install(MarkPort.class, MarkFrames.INSTANCE);
    installed = link;
  }

  public static void uninstall() {
    BukkitClientLink link = installed;
    if (link == null) {
      return;
    }
    link.drainHeaders(1L);
    synchronized (link.headers) {
      installed = null;
      link.headers.clear();
    }
    AdaptPorts.uninstall(ClientLink.class);
    AdaptPorts.uninstall(FidelityChannels.Transport.class);
    AdaptPorts.uninstall(ClientFeatures.class);
    AdaptPorts.uninstall(ScreenPort.class);
    AdaptPorts.uninstall(MarkPort.class);
    HandlerList.unregisterAll(link);
    Messenger messenger = link.plugin.getServer().getMessenger();
    messenger.unregisterIncomingPluginChannel(link.plugin, ClientProtocol.CHANNEL, link);
    messenger.unregisterOutgoingPluginChannel(link.plugin, ClientProtocol.CHANNEL);
    messenger.unregisterOutgoingPluginChannel(link.plugin, FidelityProtocol.FX_CHANNEL);
    link.heldAccepts.clear();
  }

  public static boolean drainStationHeaders(long timeoutMillis) {
    BukkitClientLink link = installed;
    return link == null || link.drainHeaders(timeoutMillis);
  }

  private boolean drainHeaders(long timeoutMillis) {
    Map<UUID, OpenHeader> pending;
    synchronized (headers) {
      if (!acceptingHeaders) {
        return true;
      }
      acceptingHeaders = false;
      pending = Map.copyOf(headers);
    }
    List<CompletableFuture<Boolean>> sent = pending.entrySet().stream()
        .map(entry -> clearOnOwner(entry.getKey(), entry.getValue())).toList();
    try {
      CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new)).get(timeoutMillis, TimeUnit.MILLISECONDS);
      return sent.stream().allMatch(CompletableFuture::join);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      return false;
    } catch (ExecutionException | TimeoutException incomplete) {
      return false;
    }
  }

  private CompletableFuture<Boolean> clearOnOwner(UUID id, OpenHeader header) {
    CompletableFuture<Boolean> done = new CompletableFuture<>();
    Runnable clear = () -> {
      try {
        clearHeader(id, header);
        done.complete(true);
      } catch (RuntimeException failure) {
        done.completeExceptionally(failure);
      }
    };
    if (J.isOwnedByCurrentRegion(header.player)) {
      clear.run();
    } else if (!J.runEntity(header.player, clear, () -> done.complete(true))) {
      done.complete(!header.player.isOnline());
    }
    return done;
  }

  @Override
  public boolean open(UUID playerId) {
    Player player = plugin.getServer().getPlayer(playerId);
    return player != null && player.isOnline() && player.getListeningPluginChannels().contains(ClientProtocol.CHANNEL);
  }

  @Override
  public void send(UUID playerId, byte[] frame) {
    Player player = plugin.getServer().getPlayer(playerId);
    if (player == null || !player.isOnline()) {
      return;
    }
    if (player.getListeningPluginChannels().contains(ClientProtocol.CHANNEL)) {
      player.sendPluginMessage(plugin, ClientProtocol.CHANNEL, frame);
    } else if (frame.length > 0 && frame[0] == FrameCodec.S2C_ACCEPT) {
      heldAccepts.put(playerId, frame.clone());
    }
  }

  @Override
  public int maxPayloadBytes() {
    return Messenger.MAX_MESSAGE_SIZE;
  }

  @Override
  public void onPluginMessageReceived(String channel, Player player, byte[] message) {
    ClientUiService service = ClientUiService.current();
    if (service != null && ClientProtocol.CHANNEL.equals(channel)) {
      service.receive(player.getUniqueId(), message);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerRegisterChannelEvent event) {
    if (!ClientProtocol.CHANNEL.equals(event.getChannel())) {
      return;
    }
    Player player = event.getPlayer();
    byte[] accept = heldAccepts.remove(player.getUniqueId());
    if (accept != null) {
      player.sendPluginMessage(plugin, ClientProtocol.CHANNEL, accept);
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent event) {
    UUID id = event.getPlayer().getUniqueId();
    heldAccepts.remove(id);
    headers.remove(id);
    fx.quit(id);
  }

  @Override
  public boolean hud(PlayerRef viewer, Id widget, FxArgs args) {
    if (!HudWidgets.MENU_HEADER.equals(widget) || installed != this || !Tasks.isOwnedByCurrentRegion(viewer)) {
      return false;
    }
    UUID id = viewer.uuid();
    ClientSessions sessions = ClientUiService.activeSessions();
    if (sessions == null || sessions.capability(id).filter(capability -> capability.version() >= STATION_HEADER_VERSION
        && capability.has(ClientProtocol.SKINS)).isEmpty() || !fx.has(id, FidelityProtocol.FX_CUES)) {
      return false;
    }
    Player player = BukkitRefs.player(viewer);
    InventoryView view = player.getOpenInventory();
    boolean station = switch (view.getType()) {
      case WORKBENCH, ANVIL, GRINDSTONE, STONECUTTER, CARTOGRAPHY, LOOM, ENCHANTING, BREWING, FURNACE, BLAST_FURNACE, SMOKER -> true;
      default -> false;
    };
    if (!station) {
      return false;
    }
    byte[] frame = FxFrameCodec.encode(new FxFrame.Hud(widget, args));
    synchronized (headers) {
      if (!acceptingHeaders) {
        return false;
      }
      // Keep the open and clear ordered even if other effects fill this tick's byte budget.
      player.sendPluginMessage(plugin, FidelityProtocol.FX_CHANNEL, frame);
      headers.put(id, new OpenHeader(player, view, player.getWorld()));
    }
    return true;
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent event) {
    if (event.getPlayer() instanceof Player player) {
      UUID id = player.getUniqueId();
      OpenHeader header = headers.get(id);
      if (header != null && header.view == event.getView()) {
        clearHeader(id, header);
      }
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent event) {
    Player player = event.getPlayer();
    UUID id = player.getUniqueId();
    OpenHeader header = headers.get(id);
    if (header != null && header.world == event.getFrom()) {
      clearHeader(id, header);
    }
  }

  private void clearHeader(UUID id, OpenHeader header) {
    synchronized (headers) {
      if (installed != this || !headers.remove(id, header)) {
        return;
      }
      Player player = header.player;
      if (plugin.isEnabled() && player.isOnline() && player.getListeningPluginChannels().contains(FidelityProtocol.FX_CHANNEL)) {
        player.sendPluginMessage(plugin, FidelityProtocol.FX_CHANNEL,
            FxFrameCodec.encode(new FxFrame.HudClear(HudWidgets.MENU_HEADER, null)));
      }
    }
  }

  private static final class OpenHeader {
    private final Player player;
    private final InventoryView view;
    private final World world;

    private OpenHeader(Player player, InventoryView view, World world) {
      this.player = player;
      this.view = view;
      this.world = world;
    }
  }

  /** {@code adapt:fx} as a plugin message channel, serving only the Bukkit tier's capabilities. */
  private final class FxTransport extends FidelityLinkTransport implements ClientFeatures {
    private FxTransport() {
      super(FidelityProtocol.BUKKIT_TIER, System::currentTimeMillis);
    }

    // Display rigs must exclude precisely the viewers receiving the corresponding native effects.
    @Override
    public boolean renders(PlayerRef viewer, ClientFeature feature) {
      return viewer != null && feature != null && has(viewer.uuid(), FidelityProtocol.bit(feature));
    }

    @Override
    protected boolean open(UUID playerId, String channel) {
      Player player = plugin.getServer().getPlayer(playerId);
      return player != null && player.isOnline() && player.getListeningPluginChannels().contains(channel);
    }

    @Override
    protected void deliver(UUID playerId, String channel, byte[] frame) {
      Player player = plugin.getServer().getPlayer(playerId);
      if (player != null && player.isOnline() && frame.length <= Messenger.MAX_MESSAGE_SIZE) {
        player.sendPluginMessage(plugin, channel, frame);
      }
    }
  }
}
