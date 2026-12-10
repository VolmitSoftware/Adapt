package art.arcane.adapt.util.config;

import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.util.common.io.Json;
import art.arcane.adapt.util.project.config.ConfigRewriteReporter;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import art.arcane.volmlib.util.io.IO;
import com.google.gson.JsonElement;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Consumer;

public final class ConfigFileSupport {
  private static final long MAX_CONFIG_BYTES_DEFAULT = 2L * 1024L * 1024L;
  private static final long MAX_CONFIG_BYTES_SKILL_OR_ADAPTATION = 256L * 1024L;
  private static final AtomicInteger CREATED_MISSING_CONFIGS = new AtomicInteger();

  private ConfigFileSupport() {
  }

  public static <T> T load(
      File canonicalFile,
      Class<T> type,
      T fallback,
      boolean overwriteOnReadFailure,
      String sourceTag,
      String createdMessage
  ) throws IOException {
    return load(canonicalFile, type, fallback, overwriteOnReadFailure, sourceTag, createdMessage, null, false);
  }

  public static <T> T load(
      File canonicalFile,
      Class<T> type,
      T fallback,
      boolean overwriteOnReadFailure,
      String sourceTag,
      String createdMessage,
      Consumer<T> normalizeBeforeWrite,
      boolean forceCanonicalizeExisting
  ) throws IOException {
    return load(canonicalFile, type, fallback, overwriteOnReadFailure, sourceTag, createdMessage, normalizeBeforeWrite,
        forceCanonicalizeExisting, null);
  }

  public static <T> T load(
      File canonicalFile,
      Class<T> type,
      T fallback,
      boolean overwriteOnReadFailure,
      String sourceTag,
      String createdMessage,
      Consumer<T> normalizeBeforeWrite,
      boolean forceCanonicalizeExisting,
      BiFunction<String, File, String> migrateBeforeRead
  ) throws IOException {
    long maxConfigBytes = maxConfigBytesForSourceTag(sourceTag);
    boolean canonicalizeExisting = overwriteOnReadFailure
        && (forceCanonicalizeExisting || shouldCanonicalizeExisting(sourceTag));
    if (canonicalFile != null && canonicalFile.exists()) {
      try {
        if (canonicalFile.length() > maxConfigBytes) {
          throw new IOException("Config file is too large (" + canonicalFile.length() + " bytes)");
        }
        String raw = IO.readAll(canonicalFile);
        String migratedRaw = migrateBeforeRead == null ? raw : migrateBeforeRead.apply(raw, canonicalFile);
        T loaded = normalizeConfig(deserialize(migratedRaw, canonicalFile, type), normalizeBeforeWrite);
        if (loaded == null) {
          throw new IOException("Config parser returned null.");
        }

        if (canonicalizeExisting) {
          String canonical = serialize(loaded, canonicalFile, sourceTag);
          if (!normalize(canonical).equals(normalize(raw))) {
            ConfigRewriteReporter.reportRewrite(canonicalFile, sourceTag, raw, canonical);
            writeTracked(canonicalFile, canonical);
          }
        }
        return loaded;
      } catch (Throwable e) {
        if (overwriteOnReadFailure) {
          ConfigRewriteReporter.reportFallback(canonicalFile, sourceTag, reason("invalid config", e));
          return normalizeConfig(fallback, normalizeBeforeWrite);
        }

        throw new IOException("Invalid config", e);
      }
    }

    if (!overwriteOnReadFailure) {
      throw new IOException("Config file is missing");
    }

    T normalizedFallback = normalizeConfig(fallback, normalizeBeforeWrite);
    writeTracked(canonicalFile, serialize(normalizedFallback, canonicalFile, sourceTag));
    recordMissingConfigCreated();
    return normalizedFallback;
  }

  public static <T> void writeDefaults(
      File canonicalFile,
      T defaults,
      String sourceTag,
      Consumer<T> normalizeBeforeWrite
  ) throws IOException {
    T normalized = normalizeConfig(defaults, normalizeBeforeWrite);
    writeTracked(canonicalFile, serialize(normalized, canonicalFile, sourceTag) + System.lineSeparator());
  }

  /** Replaces the file through the running hotload, so its watcher does not apply Adapt's own write as an edit. */
  private static void writeTracked(File file, String content) throws IOException {
    Path target = file.toPath().toAbsolutePath();
    try {
      ConfigHotload.<Void>writeTracked(file, () -> {
        Files.createDirectories(target.getParent());
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
          Files.writeString(temporary, content);
          Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
          Files.deleteIfExists(temporary);
        }
        return new ConfigHotloadEngine.Written<>(content, null);
      });
    } catch (IOException | RuntimeException failure) {
      throw failure;
    } catch (Exception failure) {
      throw new IOException("Failed to write " + file, failure);
    }
  }

  public static void recordMissingConfigCreated() {
    CREATED_MISSING_CONFIGS.incrementAndGet();
  }

  public static <T> T parseSnapshot(
      String raw,
      File sourceFile,
      Class<T> type,
      String sourceTag,
      Consumer<T> normalizeAfterRead
  ) throws IOException {
    if (raw == null) {
      throw new IOException("Config snapshot is missing");
    }
    long maxConfigBytes = maxConfigBytesForSourceTag(sourceTag);
    int contentBytes = raw.getBytes(StandardCharsets.UTF_8).length;
    if (contentBytes > maxConfigBytes) {
      throw new IOException("Config snapshot is too large (" + contentBytes + " bytes)");
    }

    T loaded = normalizeConfig(deserialize(raw, sourceFile, type), normalizeAfterRead);
    if (loaded == null) {
      throw new IOException("Config parser returned null.");
    }
    return loaded;
  }

  public static void flushCreatedConfigSummary() {
    int created = CREATED_MISSING_CONFIGS.getAndSet(0);
    if (created <= 0) {
      return;
    }

    AdaptEnvironment.info("Created " + created + " missing config " + (created == 1 ? "entry" : "entries") + " from defaults.");
  }

  public static String normalize(String text) {
    if (text == null) {
      return "";
    }
    return text.replace("\r\n", "\n").stripTrailing();
  }

  public static File toTomlFile(File file) {
    if (file == null) {
      return null;
    }
    return replaceExtension(file, ".toml");
  }

  public static File replaceExtension(File file, String extension) {
    String name = file.getName();
    int idx = name.lastIndexOf('.');
    String base = idx >= 0 ? name.substring(0, idx) : name;
    return new File(file.getParentFile(), base + extension);
  }

  public static boolean isTomlFile(File file) {
    return file != null && file.getName().toLowerCase(Locale.ROOT).endsWith(".toml");
  }

  public static boolean isJsonFile(File file) {
    if (file == null) {
      return false;
    }
    String name = file.getName().toLowerCase(Locale.ROOT);
    return name.endsWith(".json") || name.endsWith(".yml") || name.endsWith(".yaml");
  }

  public static boolean isSupportedConfigFile(File file) {
    return isTomlFile(file) || isJsonFile(file);
  }

  public static JsonElement parseToJsonElement(String raw, File file) {
    if (raw == null || raw.isBlank()) {
      return null;
    }

    try {
      if (isTomlFile(file)) {
        return TomlCodec.toJsonElement(raw);
      }

      return Json.fromJson(raw, JsonElement.class);
    } catch (Throwable ignored) {
    }

    try {
      return TomlCodec.toJsonElement(raw);
    } catch (Throwable ignored) {
      return null;
    }
  }

  public static String serializeJsonElementToToml(JsonElement element) {
    return TomlCodec.toToml(element);
  }

  private static <T> T deserialize(String raw, File sourceFile, Class<T> type) throws IOException {
    try {
      if (isTomlFile(sourceFile)) {
        return TomlCodec.fromToml(raw, type);
      }
      return Json.fromJson(raw, type);
    } catch (Throwable e) {
      throw new IOException("Failed to parse " + sourceFile.getName(), e);
    }
  }

  private static <T> T normalizeConfig(T config, Consumer<T> normalizer) {
    if (config != null && normalizer != null) {
      normalizer.accept(config);
    }
    return config;
  }

  private static String serialize(Object loaded, File targetFile, String sourceTag) {
    if (isTomlFile(targetFile)) {
      return TomlCodec.toToml(loaded, sourceTag);
    }
    return Json.toJson(loaded, true);
  }

  private static long maxConfigBytesForSourceTag(String sourceTag) {
    if (sourceTag != null && (sourceTag.startsWith("skill:") || sourceTag.startsWith("adaptation:"))) {
      return MAX_CONFIG_BYTES_SKILL_OR_ADAPTATION;
    }
    return MAX_CONFIG_BYTES_DEFAULT;
  }

  private static boolean shouldCanonicalizeExisting(String sourceTag) {
    if (sourceTag == null) {
      return true;
    }

    // During initial startup of skill/adaptation content we prioritize fast parse/load.
    // Canonical rewrites still occur via explicit canonicalization/hotload paths.
    if (sourceTag.startsWith("skill:") || sourceTag.startsWith("adaptation:")) {
      return false;
    }

    return true;
  }

  private static String reason(String prefix, Throwable error) {
    String message = null;
    for (Throwable cause = error; cause != null; cause = cause.getCause()) {
      if (cause.getMessage() != null && !cause.getMessage().isBlank()) {
        message = cause.getMessage();
      }
    }
    return message == null ? prefix : prefix + ": " + message;
  }
}
