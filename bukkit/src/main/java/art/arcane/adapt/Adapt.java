/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt;

import art.arcane.adapt.bukkit.platform.BukkitLog;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.engine.advancement.AdvancementManager;
import art.arcane.adapt.engine.fx.FxDirector;
import art.arcane.adapt.engine.fx.ViewerGlowCoordinator;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.tick.Ticker;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerDataPersistenceQueue;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.io.SQLManager;
import art.arcane.adapt.util.common.plugin.VolmitPlugin;
import art.arcane.adapt.util.common.plugin.VolmitSender;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.adapt.util.project.redis.RedisSync;
import art.arcane.volmlib.integration.ReloadAware;
import art.arcane.volmlib.integration.VaultEconomy;
import art.arcane.volmlib.nativelib.entity.EntityGlow;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.diagnostics.BukkitDebugDump;
import art.arcane.volmlib.util.io.JarScanner;
import art.arcane.volmlib.util.plugin.ComponentLog;
import art.arcane.volmlib.util.plugin.ComponentMessenger;
import de.crazydev22.platformutils.AudienceProvider;
import de.crazydev22.platformutils.Platform;
import de.slikey.effectlib.EffectManager;
import io.github.slimjar.app.builder.SpigotApplicationBuilder;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.PluginManager;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.annotation.Annotation;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The plugin class. Startup and shutdown live in {@link AdaptLifecycle}: the packed jar keeps every class this one
 * names outside its compressed runtime, so this class stays small.
 */
public class Adapt extends VolmitPlugin implements ReloadAware {
  private static final boolean SLIMJAR_DEBUG = Boolean.getBoolean("adapt.debug-slimjar");
  private static final Logger FALLBACK_LOGGER = Logger.getLogger("Adapt");
  private static final String LOG_DISCRIMINATOR = ComponentLog.discriminator("Adapt", "&4");
  private static final Object GLOWING_ENTITIES_LOCK = new Object();
  public static Adapt instance;
  public static Platform platform;
  public static AudienceProvider audiences;
  private static VolmitSender sender;

  static {
    AdaptEnvironment.install(new BukkitLog(), Adapt::dataDirectory);
    AdaptEnvironment.bindConfig(new BukkitAdaptConfig());
  }

  private static Path dataDirectory() {
    Adapt current = instance;
    File folder = current == null ? null : current.getDataFolder();
    return folder == null ? null : folder.toPath();
  }

  public final EffectManager adaptEffectManager;
  private final AdaptLifecycle lifecycle = new AdaptLifecycle(this);

  public Adapt() {
    instance = this;
    long libraryLoadStart = System.currentTimeMillis();
    getLogger().info("Loading libraries...");
    new SpigotApplicationBuilder(this)
        .debug(SLIMJAR_DEBUG)
        .build();
    long libraryLoadElapsed = System.currentTimeMillis() - libraryLoadStart;
    getLogger().info("Libraries loaded (" + libraryLoadElapsed + "ms).");
    adaptEffectManager = new EffectManager(this);
  }

  @SuppressWarnings("unchecked")
  public static <T> T service(Class<T> c) {
    Adapt current = instance;
    return current == null ? null : (T) current.lifecycle.service(c);
  }

  public static Object glowingEntitiesLock() {
    return GLOWING_ENTITIES_LOCK;
  }

  public static VolmitSender getSender() {
    if (sender == null) {
      sender = new VolmitSender(Bukkit.getConsoleSender());
      sender.setTag(instance.getTag());
    }
    return sender;
  }

  public static List<Object> initialize(String s) {
    return initialize(s, null);
  }

  public static KList<Object> initialize(String s, Class<? extends Annotation> slicedClass) {
    JarScanner js = new JarScanner(instance.getJarFile(), s);
    KList<Object> v = new KList<>();
    J.attempt(js::scan);
    for (Class<?> i : js.getClasses()) {
      if (slicedClass == null || i.isAnnotationPresent(slicedClass)) {
        try {
          Adapt.verbose("Found class: " + i.getName());
          v.add(i.getDeclaredConstructor().newInstance());
        } catch (Throwable e) {
          Adapt.verbose("Failed to load class: " + i.getName());
          StringWriter writer = new StringWriter();
          e.printStackTrace(new PrintWriter(writer));
          for (String line : writer.toString().split("\n")) {
            verbose(line);
          }
        }
      }
    }

    return v;
  }

  public EntityGlow getGlowingEntities() {
    return lifecycle.glowingEntities();
  }

  public ViewerGlowCoordinator getViewerGlowCoordinator() {
    return lifecycle.viewerGlowCoordinator();
  }

  public AdaptCore getCore() {
    return lifecycle.core();
  }

  public RedisSync getRedisSync() {
    return lifecycle.redisSync();
  }

  public VaultEconomy getVaultEconomy() {
    return lifecycle.vaultEconomy();
  }

  public Ticker getTicker() {
    AdaptCore running = lifecycle.core();
    return running == null ? null : running.getTicker();
  }

  public FxDirector getFxDirector() {
    AdaptCore running = lifecycle.core();
    return running == null ? null : running.getFxDirector();
  }

  public AdaptServer getAdaptServer() {
    AdaptCore running = lifecycle.core();
    return running == null ? null : running.getAdaptServer();
  }

  public SQLManager getSqlManager() {
    AdaptCore running = lifecycle.core();
    return running == null ? null : running.getSqlManager();
  }

  public AdvancementManager getManager() {
    AdaptCore running = lifecycle.core();
    return running == null ? null : running.getAdvancementManager();
  }

  public PlayerDataPersistenceQueue getPlayerDataPersistenceQueue() {
    AdaptCore running = lifecycle.core();
    return running == null ? null : running.getPlayerDataPersistenceQueue();
  }

  public static void actionbar(Player p, String msg) {
    AdaptHud.actionBar(BukkitRefs.player(p), msg);
  }

  public static void debug(String string) {
    debug(() -> string);
  }

  public static void debug(Supplier<String> messageSupplier) {
    if (AdaptConfig.get().isDebug()) {
      log(Level.INFO, C.DARK_PURPLE + messageSupplier.get(), null);
    }
  }

  public static void warn(String string) {
    log(Level.WARNING, C.YELLOW + string, null);
  }

  public static void warn(String string, Throwable throwable) {
    log(Level.WARNING, C.YELLOW + string, throwable);
  }

  public static void error(String string) {
    log(Level.SEVERE, C.RED + string, null);
  }

  public static void error(String string, Throwable throwable) {
    log(Level.SEVERE, C.RED + string, throwable);
  }

  public static void error(Throwable throwable) {
    String message = throwable == null || throwable.getMessage() == null || throwable.getMessage().isBlank()
        ? "Unhandled Adapt failure"
        : throwable.getMessage();
    error(message, throwable);
  }

  public static void verbose(String string) {
    verbose(() -> string);
  }

  public static void verbose(Supplier<String> messageSupplier) {
    if (AdaptConfig.get().isVerbose()) {
      log(Level.INFO, C.LIGHT_PURPLE + messageSupplier.get(), null);
    }
  }

  public static void success(String string) {
    log(Level.INFO, C.GREEN + string, null);
  }

  public static void info(String string) {
    log(Level.INFO, C.WHITE + string, null);
  }

  public static void messagePlayer(Player p, String string) {
    String msg = C.GRAY + "[" + C.DARK_RED + "Adapt" + C.GRAY + "]: " + string;
    ComponentMessenger.sendSection(p, msg);
  }

  public static void msg(String string) {
    log(Level.INFO, string, null);
  }

  private static void log(Level level, String message, Throwable throwable) {
    ComponentLog.logLegacy(instance, FALLBACK_LOGGER, LOG_DISCRIMINATOR, level, message, throwable);
  }

  @Override
  public void onLoad() {
    lifecycle.onLoad();
  }

  @Override
  public void start() {
    lifecycle.start();
  }

  static boolean isHiddenOreIntegrationAvailable(PluginManager pluginManager) {
    return pluginManager.isPluginEnabled("HiddenOre");
  }

  public void reconfigureUpdates() {
    lifecycle.reconfigureUpdates();
  }

  public BukkitDebugDump debugDump() {
    return lifecycle.debugDump();
  }

  public void postShutdown(Runnable r) {
    lifecycle.postShutdown(r);
  }

  @Override
  public void stop() {
    lifecycle.stop();
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerQuit(PlayerQuitEvent event) {
    ViewerGlowCoordinator coordinator = lifecycle.viewerGlowCoordinator();
    if (coordinator != null) {
      coordinator.discardViewer(event.getPlayer().getUniqueId());
    }
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPluginDisable(PluginDisableEvent event) {
    if (event.getPlugin() != this) {
      return;
    }
    stop();
  }

  @Override
  public CompletionStage<Void> commitReload(ReloadAware.PreUnloadReason reason) {
    Adapt.info("BileTools pre-unload hook fired (" + reason + "). Draining Adapt (persistence flush + services).");
    stop();
    return CompletableFuture.completedFuture(null);
  }

  public File getJarFile() {
    return getFile();
  }

  @Override
  public String getTag(String subTag) {
    return C.BOLD + "" + C.DARK_GRAY + "[" + C.BOLD + "" + C.DARK_RED + "Adapt" + C.BOLD + C.DARK_GRAY + "]" + C.RESET + "" + C.GRAY + ": ";
  }
}
