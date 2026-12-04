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

package art.arcane.adapt.util.common.plugin;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.util.common.parallel.MultiBurst;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.adapt.util.reflect.events.ReflectiveEvents;
import art.arcane.volmlib.util.io.IO;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

public abstract class VolmitPlugin extends JavaPlugin implements Listener {
  public void l(Object l) {
    Adapt.info(String.valueOf(l));
  }

  public void w(Object l) {
    Adapt.warn(String.valueOf(l));
  }

  public void f(Object l) {
    Adapt.error(String.valueOf(l));
  }

  public void v(Object l) {
    Adapt.verbose(() -> String.valueOf(l));
  }

  public void onEnable() {
    MultiBurst.burst.reopen();
    J.a(this::outputInfo);
    registerListener(this);
    start();
  }

  private void outputInfo() {
    try {
      IO.delete(getDataFolder("info"));
      getDataFolder("info").mkdirs();
      outputPluginInfo();
    } catch (Throwable ex) {
      Adapt.verbose("Failed to output plugin info: " + ex.getClass().getSimpleName()
          + (ex.getMessage() == null ? "" : " - " + ex.getMessage()));
    }
  }


  private void outputPluginInfo() throws IOException {
    FileConfiguration fc = new YamlConfiguration();
    fc.set("version", getDescription().getVersion());
    fc.set("name", getDescription().getName());
    fc.save(getDataFile("info", "plugin.yml"));
  }


  @Override
  public void onDisable() {
    try {
      stop();
    } catch (Throwable error) {
      Adapt.warn("Unhandled plugin shutdown failure: " + error.getMessage());
      Adapt.error(error);
    } finally {
      runDisablePhase("async workgroup", MultiBurst.burst::close);
      runDisablePhase("plugin tasks", J::cancelPluginTasks);
      runDisablePhase("root listener", () -> unregisterListener(this));
      runDisablePhase("plugin listeners", this::unregisterListeners);
    }
  }

  private void runDisablePhase(String phase, Runnable action) {
    try {
      action.run();
    } catch (Throwable error) {
      Adapt.warn("Plugin disable phase failed (" + phase + "): " + error.getMessage());
      Adapt.error(error);
    }
  }

  public String getTag() {
    return getTag("");
  }

  public void registerListener(Listener l) {
    Bukkit.getPluginManager().registerEvents(l, this);
    ReflectiveEvents.register(l);
  }

  public void unregisterListener(Listener l) {
    HandlerList.unregisterAll(l);
  }

  public void unregisterListeners() {
    HandlerList.unregisterAll((Listener) this);
  }

  public File getDataFile(String... strings) {
    File f = new File(getDataFolder(), String.join(File.separator, strings));
    f.getParentFile().mkdirs();
    return f;
  }

  public File getDataFolder(String... strings) {
    if (strings.length == 0) {
      return super.getDataFolder();
    }

    File f = new File(getDataFolder(), String.join(File.separator, strings));
    f.mkdirs();

    return f;
  }

  public abstract void start();

  public abstract void stop();

  public abstract String getTag(String subTag);
}
