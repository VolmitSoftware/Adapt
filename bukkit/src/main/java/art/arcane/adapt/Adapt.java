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

import art.arcane.adapt.engine.tick.Ticker;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.util.common.plugin.VolmitPlugin;
import art.arcane.volmlib.integration.ReloadAware;
import de.crazydev22.platformutils.AudienceProvider;
import de.crazydev22.platformutils.Platform;
import de.slikey.effectlib.EffectManager;
import io.github.slimjar.app.builder.SpigotApplicationBuilder;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.PluginManager;

import java.io.File;
import java.util.function.Supplier;

/**
 * The plugin class. Startup, shutdown and the runtime's services live in {@link AdaptLifecycle} and logging in
 * {@link AdaptLogging}: the packed jar keeps every class this one names outside its compressed runtime, so this class
 * names as few as it can.
 */
public class Adapt extends VolmitPlugin implements ReloadAware {
  private static final boolean SLIMJAR_DEBUG = Boolean.getBoolean("adapt.debug-slimjar");
  public static Adapt instance;
  public static Platform platform;
  public static AudienceProvider audiences;

  static {
    AdaptLifecycle.installEnvironment();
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

  public AdaptLifecycle lifecycle() {
    return lifecycle;
  }

  public Ticker getTicker() {
    return lifecycle.ticker();
  }

  public AdaptServer getAdaptServer() {
    return lifecycle.adaptServer();
  }

  public static void debug(String string) {
    AdaptLogging.debug(() -> string);
  }

  public static void debug(Supplier<String> messageSupplier) {
    AdaptLogging.debug(messageSupplier);
  }

  public static void warn(String string) {
    AdaptLogging.warn(string, null);
  }

  public static void warn(String string, Throwable throwable) {
    AdaptLogging.warn(string, throwable);
  }

  public static void error(String string) {
    AdaptLogging.error(string, null);
  }

  public static void error(String string, Throwable throwable) {
    AdaptLogging.error(string, throwable);
  }

  public static void error(Throwable throwable) {
    String message = throwable == null || throwable.getMessage() == null || throwable.getMessage().isBlank()
        ? "Unhandled Adapt failure"
        : throwable.getMessage();
    error(message, throwable);
  }

  public static void verbose(String string) {
    AdaptLogging.verbose(() -> string);
  }

  public static void verbose(Supplier<String> messageSupplier) {
    AdaptLogging.verbose(messageSupplier);
  }

  public static void success(String string) {
    AdaptLogging.success(string);
  }

  public static void info(String string) {
    AdaptLogging.info(string);
  }

  public static void msg(String string) {
    AdaptLogging.msg(string);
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

  public void postShutdown(Runnable r) {
    lifecycle.postShutdown(r);
  }

  @Override
  public void stop() {
    lifecycle.stop();
  }

  @EventHandler(priority = EventPriority.MONITOR)
  public void onPlayerQuit(PlayerQuitEvent event) {
    lifecycle.discardViewer(event.getPlayer().getUniqueId());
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
    return AdaptLogging.tag();
  }
}
