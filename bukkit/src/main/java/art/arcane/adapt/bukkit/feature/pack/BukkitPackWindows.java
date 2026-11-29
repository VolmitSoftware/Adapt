package art.arcane.adapt.bukkit.feature.pack;

import art.arcane.adapt.bukkit.canvas.Canvases;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.pack.surface.PackSession;
import art.arcane.adapt.pack.surface.PackSupport;
import art.arcane.adapt.pack.surface.PackSurface;
import art.arcane.adapt.pack.surface.PackWindows;
import art.arcane.adapt.pack.surface.SlotFrame;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.SurfaceSession;
import art.arcane.adapt.pack.surface.SurfaceWindow;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.util.common.scheduling.J;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryView;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Pack windows on Paper, Folia and Spigot 26.x. Where the server canvas loads, pages take the 36 player slots and
 * change title in place, and an open storage window or block container can be retitled; elsewhere they are plain chests
 * over the live inventory that reopen for a new title, and other windows keep their title.
 */
public final class BukkitPackWindows implements PackWindows {
  private static final long NANOS_PER_TICK = 50_000_000L;

  private final JavaPlugin plugin;
  private final NativeCanvases natives;
  private final Map<UUID, SurfaceSession> sessions = new ConcurrentHashMap<>();

  private BukkitPackWindows(JavaPlugin plugin) {
    this.plugin = plugin;
    this.natives = new NativeCanvases(plugin.getLogger());
  }

  /** Creates the windows and registers their listeners. */
  public static BukkitPackWindows install(JavaPlugin plugin) {
    BukkitPackWindows windows = new BukkitPackWindows(Objects.requireNonNull(plugin, "plugin"));
    plugin.getServer().getPluginManager().registerEvents(new PackWindowListener(windows), plugin);
    return windows;
  }

  @Override
  public PackSession open(PlayerRef viewer, ChestMenu menu, PackSurface surface) {
    SlotFrame.check(menu, surface);
    Player player = BukkitRefs.player(viewer);
    SurfaceSession session = new SurfaceSession(new Host(player), viewer, menu, surface);
    SurfaceSession previous = sessions.get(player.getUniqueId());
    if (previous != null && previous.isOpen()) {
      session.adopt(previous);
    }
    sessions.put(player.getUniqueId(), session);
    session.render(menu, surface);
    return session;
  }

  @Override
  public boolean retitle(PlayerRef viewer, List<TitleRun> title) {
    Player player = BukkitRefs.player(viewer);
    Canvases canvases = player == null ? null : natives.get(player);
    if (canvases == null) {
      return false;
    }
    try {
      return canvases.retitleOpen(player, PackTitles.json(title));
    } catch (LinkageError | RuntimeException failure) {
      natives.disable(failure);
      return false;
    }
  }

  @Override
  public PackSupport support(PlayerRef viewer) {
    Player player = BukkitRefs.player(viewer);
    return player != null && natives.get(player) != null ? PackSupport.FULL : PackSupport.NONE;
  }

  /** Closes every open pack window, running close callbacks. */
  public void closeAll() {
    for (SurfaceSession session : new ArrayList<>(sessions.values())) {
      session.close();
    }
    sessions.clear();
  }

  /** Puts the viewer's open pack window away without its close callback. */
  void putAway(Player player) {
    SurfaceSession session = sessions.get(player.getUniqueId());
    if (session != null) {
      session.putAway();
    }
  }

  boolean canvasView(UUID viewer, InventoryView view) {
    SurfaceSession session = sessions.get(viewer);
    return session != null && session.window() instanceof CanvasPackWindow canvas && canvas.isOpen() && canvas.view() == view;
  }

  void forget(UUID viewer) {
    sessions.remove(viewer);
  }

  /** One viewer's side of their sessions. */
  private final class Host implements SurfaceSession.Host {
    private final Player player;

    private Host(Player player) {
      this.player = player;
    }

    @Override
    public boolean canvasFor(ChestMenu menu, PackSurface surface) {
      return SlotFrame.wantsCanvas(menu, surface) && natives.get(player) != null;
    }

    @Override
    public SurfaceWindow openCanvas(int rows, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner) {
      Canvases canvases = natives.get(player);
      if (canvases != null) {
        try {
          return CanvasPackWindow.open(canvases, player, rows, title, frame, owner);
        } catch (LinkageError | RuntimeException failure) {
          natives.disable(failure);
        }
      }
      return null;
    }

    @Override
    public SurfaceWindow openChest(ChestMenu menu, List<TitleRun> title, Map<Integer, SlotFrame.Shown> frame, SurfaceSession owner) {
      return ChestPackWindow.open(BukkitPackWindows.this, player, menu, title, frame, owner);
    }

    @Override
    public void later(Runnable task, int delayTicks) {
      J.runEntity(player, task, delayTicks);
    }

    @Override
    public long tick() {
      return System.nanoTime() / NANOS_PER_TICK;
    }

    @Override
    public void forget(SurfaceSession session) {
      sessions.remove(player.getUniqueId(), session);
    }

    @Override
    public void cooldown(SlotFrame.Shown shown, SlotLook look, int ticks) {
      player.setCooldown(PackItems.dressed(shown.icon(), look), ticks);
    }

    @Override
    public void warn(String message, Throwable failure) {
      plugin.getLogger().log(Level.WARNING, message, failure);
    }
  }
}
