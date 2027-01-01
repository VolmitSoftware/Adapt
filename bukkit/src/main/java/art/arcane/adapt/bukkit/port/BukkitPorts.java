package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.util.common.compat.PaperApi;
import art.arcane.adapt.util.common.scheduling.J;
import org.bukkit.event.Listener;

/**
 * Installs every Bukkit implementation of the core ports. Call before {@code AdaptCore.startServices()} and
 * uninstall after {@code AdaptCore.stop()}. Ports backed by objects that only exist after a later plugin phase
 * resolve them on each call, so install order does not depend on those phases.
 */
public final class BukkitPorts {
  private static Listener tickTimes;

  private BukkitPorts() {
  }

  public static void install(Adapt plugin) {
    BukkitTextPorts.install(plugin);
    BukkitWorldPorts.install(plugin);
    BukkitAdaptationPorts.install(plugin);
    BukkitCommandPorts.install();
    BukkitClientLink.install(plugin);
    BukkitPackLink.install(plugin);
    // Folia's global tick says nothing about the regions that do the work.
    if (PaperApi.isPaper() && !J.isFoliaThreading()) {
      tickTimes = PaperTickTimes.start(plugin);
    }
  }

  public static void uninstall() {
    if (tickTimes != null) {
      PaperTickTimes.stop(tickTimes);
      tickTimes = null;
    }
    BukkitPackLink.uninstall();
    BukkitClientLink.uninstall();
    BukkitCommandPorts.uninstall();
    BukkitAdaptationPorts.uninstall();
    BukkitWorldPorts.uninstall();
    BukkitTextPorts.uninstall();
  }
}
