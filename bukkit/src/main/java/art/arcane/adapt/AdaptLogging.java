package art.arcane.adapt;

import art.arcane.adapt.util.common.format.C;
import art.arcane.volmlib.util.plugin.ComponentLog;

import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The console output behind {@link Adapt}'s logging methods. Kept apart from {@link Adapt} so the colour and config
 * classes it needs ship inside the packed jar's compressed runtime.
 */
final class AdaptLogging {
  private static final Logger FALLBACK_LOGGER = Logger.getLogger("Adapt");
  private static final String LOG_DISCRIMINATOR = ComponentLog.discriminator("Adapt", "&4");

  private AdaptLogging() {
  }

  static void debug(Supplier<String> messageSupplier) {
    if (AdaptConfig.get().isDebug()) {
      log(Level.INFO, C.DARK_PURPLE + messageSupplier.get(), null);
    }
  }

  static void verbose(Supplier<String> messageSupplier) {
    if (AdaptConfig.get().isVerbose()) {
      log(Level.INFO, C.LIGHT_PURPLE + messageSupplier.get(), null);
    }
  }

  static void warn(String message, Throwable throwable) {
    log(Level.WARNING, C.YELLOW + message, throwable);
  }

  static void error(String message, Throwable throwable) {
    log(Level.SEVERE, C.RED + message, throwable);
  }

  static void success(String message) {
    log(Level.INFO, C.GREEN + message, null);
  }

  static void info(String message) {
    log(Level.INFO, C.WHITE + message, null);
  }

  static void msg(String message) {
    log(Level.INFO, message, null);
  }

  static String tag() {
    return C.BOLD + "" + C.DARK_GRAY + "[" + C.BOLD + "" + C.DARK_RED + "Adapt" + C.BOLD + C.DARK_GRAY + "]" + C.RESET + "" + C.GRAY + ": ";
  }

  private static void log(Level level, String message, Throwable throwable) {
    ComponentLog.logLegacy(Adapt.instance, FALLBACK_LOGGER, LOG_DISCRIMINATOR, level, message, throwable);
  }
}
