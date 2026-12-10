package art.arcane.adapt.util.config;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.engine.gui.ConfigGui;
import art.arcane.adapt.engine.gui.SkillsGui;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.RuntimeMessages;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.inventorygui.GuiSessions;
import art.arcane.adapt.util.common.inventorygui.GuiWindow;
import art.arcane.adapt.util.common.misc.CustomModel;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import art.arcane.volmlib.util.hotload.ConfigHotloadEngine;
import com.google.gson.JsonElement;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;
import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * Watches adapt.toml, models.toml, the skill and adaptation configs and the language files, reloads whatever changed on
 * the global server context and reopens the Adapt menus players have open. Writes Adapt makes itself go through
 * {@link #write(File, ConfigHotloadEngine.FileWrite)} so they are not reloaded back. With {@code hotload} off no
 * watcher, worker or poll runs; the files are only read at startup and by {@link #reload()}.
 */
public final class ConfigHotload {
  private static final long WATCHER_POLL_MS = 500L;
  private static final long HOTLOAD_COOLDOWN_MS = 3_000L;
  private static final int MAX_DIFF_MESSAGES_PER_FILE = 12;
  private static final int MAX_HOTLOAD_CONFIG_BYTES = 3 * 1024 * 1024;
  private static final long HOTLOAD_IO_SHUTDOWN_MILLIS = 2_000L;

  private final AtomicBoolean hotloadPollInFlight = new AtomicBoolean();
  private final AtomicLong hotloadGeneration = new AtomicLong();
  private final ConfigHotloadEngine hotloadEngine = new ConfigHotloadEngine(
      this::isManagedConfigFile,
      this::listKnownConfigFiles,
      this::readFileContent,
      this::normalizeContent
  );
  private TickedObject configTicker;
  private ExecutorService hotloadIo;
  private ExecutorService operatorDiffs;
  private File adaptConfigFile;
  private File modelsFile;
  private File skillsFolder;
  private File adaptationsFolder;
  private File localeLanguageFolder;
  private boolean watching;

  /** The running core's hotload, or null when Adapt is not running. */
  public static ConfigHotload current() {
    AdaptCore core = AdaptCore.current();
    return core == null ? null : core.getHotload();
  }

  /** Writes through the running hotload so the watcher does not reload the write; writes directly when none runs. */
  public static <T> T writeTracked(File file, ConfigHotloadEngine.FileWrite<T> writer) throws Exception {
    ConfigHotload hotload = current();
    return hotload == null ? writer.write().value() : hotload.write(file, writer);
  }

  public static void noteTrackedWrite(File file, String content) {
    ConfigHotload hotload = current();
    if (hotload != null) {
      hotload.noteSelfWrite(file, content);
    }
  }

  public static void refreshLocalization() {
    ConfigHotload hotload = current();
    if (hotload != null) {
      hotload.refreshLocalizationConsumers();
    }
  }

  public void start() {
    adaptConfigFile = AdaptEnvironment.dataFile("adapt.toml");
    modelsFile = AdaptEnvironment.dataFile("models.toml");
    skillsFolder = dataFolder("skills");
    adaptationsFolder = dataFolder("adaptations");
    localeLanguageFolder = AdaptLanguage.languageFolder();
    hotloadGeneration.incrementAndGet();
    if (AdaptConfig.get().isHotload()) {
      startWatching();
    } else {
      rememberWithoutWatching();
      AdaptLog.info("Config hotload is off; /adapt config reload applies config edits.");
    }
  }

  public void stop() {
    stopWatching();
    hotloadEngine.clear();
  }

  /**
   * Applies every config file whose content changed since Adapt last loaded it, in the order the watcher uses, on the
   * global server context; completes with the number of files applied. Works whether or not hotload is on, and starts
   * or stops the watcher when adapt.toml changed {@code hotload}.
   */
  public CompletableFuture<Integer> reload() {
    CompletableFuture<Integer> applied = new CompletableFuture<>();
    AdaptScheduler scheduler = Tasks.scheduler();
    Runnable task = () -> {
      try {
        applied.complete(reloadChangedFiles());
      } catch (Throwable failure) {
        applied.completeExceptionally(failure);
      }
    };
    if (scheduler == null || !scheduler.runGlobal(task)) {
      applied.completeExceptionally(new IllegalStateException("The global server context is unavailable"));
    }
    return applied;
  }

  private int reloadChangedFiles() {
    List<File> files = listKnownConfigFiles();
    files.sort(Comparator.comparingInt(this::filePriority).thenComparing(File::getAbsolutePath));
    int applied = 0;
    for (File file : files) {
      boolean changed = hotloadEngine.processFileChange(file,
          (File changedFile) -> applyConfigChange(changedFile, normalizeContent(readFileContent(changedFile))),
          (ConfigHotloadEngine.ContentDelta delta) -> {
            if (!isModelsConfigFile(file)) {
              notifyOps(file, delta.before(), delta.after());
            }
          });
      if (changed) {
        applied++;
      }
    }
    if (applied > 0) {
      refreshOpenAdaptGuis();
    }
    syncWatching();
    return applied;
  }

  /** Each watched folder watches its whole tree on one watch service, so only the three roots are passed. */
  private void startWatching() {
    hotloadEngine.configure(
        WATCHER_POLL_MS,
        HOTLOAD_COOLDOWN_MS,
        List.of(adaptConfigFile, modelsFile),
        List.of(skillsFolder, adaptationsFolder, localeLanguageFolder)
    );
    hotloadIo = worker("Adapt-Config-Hotload-IO");
    operatorDiffs = worker("Adapt-Config-Hotload-Diff");
    AdaptLog.info("Config hotload watcher enabled for Adapt configs and language files.");

    configTicker = new TickedObject("config", "config-hotload-service", WATCHER_POLL_MS) {
      @Override
      public void onTick() {
        queueConfigPoll();
      }
    };
    configTicker.activateRuntime();
    watching = true;
  }

  /** Records what every config file holds now, so {@link #reload()} applies only later edits; opens no watcher. */
  private void rememberWithoutWatching() {
    hotloadEngine.configure(WATCHER_POLL_MS, HOTLOAD_COOLDOWN_MS, List.of(), List.of());
  }

  private void stopWatching() {
    if (configTicker != null) {
      configTicker.unregister();
      configTicker = null;
    }
    hotloadGeneration.incrementAndGet();
    ExecutorService io = hotloadIo;
    ExecutorService diffs = operatorDiffs;
    hotloadIo = null;
    operatorDiffs = null;
    drain(io, "Config hotload IO worker");
    drain(diffs, "Config hotload diff worker");
    hotloadPollInFlight.set(false);
    watching = false;
  }

  private void syncWatching() {
    boolean wanted = AdaptConfig.get().isHotload();
    if (wanted == watching) {
      return;
    }
    if (wanted) {
      startWatching();
    } else {
      stopWatching();
      rememberWithoutWatching();
      AdaptLog.info("Config hotload is off; /adapt config reload applies config edits.");
    }
  }

  private static ExecutorService worker(String name) {
    return Executors.newSingleThreadExecutor((Runnable task) -> {
      Thread thread = new Thread(task, name);
      thread.setDaemon(true);
      return thread;
    });
  }

  private static void drain(ExecutorService worker, String name) {
    if (worker == null) {
      return;
    }
    worker.shutdownNow();
    try {
      if (!worker.awaitTermination(HOTLOAD_IO_SHUTDOWN_MILLIS, TimeUnit.MILLISECONDS)) {
        AdaptLog.warn(name + " did not stop within two seconds.");
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      AdaptLog.error(interrupted);
    }
  }

  public void refreshLocalizationConsumers() {
    SkillRegistry registry = skillRegistry();
    if (registry != null) {
      registry.synchronizeAdvancementRuntime();
    }
    refreshOpenAdaptGuis();
  }

  public <T> T write(File file, ConfigHotloadEngine.FileWrite<T> writer) throws Exception {
    return hotloadEngine.write(file, writer);
  }

  public void noteSelfWrite(File file, String content) {
    hotloadEngine.noteSelfWrite(file, content);
  }

  private static File dataFolder(String name) {
    Path directory = AdaptEnvironment.dataDirectory();
    if (directory == null) {
      throw new IllegalStateException("Adapt data directory is not available");
    }
    File folder = directory.resolve(name).toFile();
    folder.mkdirs();
    return folder;
  }

  private void queueConfigPoll() {
    ExecutorService active = hotloadIo;
    if (active == null || !hotloadPollInFlight.compareAndSet(false, true)) {
      return;
    }
    long generation = hotloadGeneration.get();
    try {
      active.execute(() -> pollConfigChanges(generation));
    } catch (RejectedExecutionException rejected) {
      hotloadPollInFlight.set(false);
    }
  }

  private void pollConfigChanges(long generation) {
    boolean handedOff = false;
    try {
      List<ConfigHotloadEngine.StableContentSnapshot> touched = pollConfigSnapshots();
      if (touched.isEmpty() || generation != hotloadGeneration.get()) {
        return;
      }
      AdaptScheduler scheduler = Tasks.scheduler();
      if (scheduler == null || !scheduler.runGlobal(() -> applyConfigChanges(generation, touched))) {
        retainSnapshotsForRetry(touched);
        AdaptLog.warn("Config hotload could not reach the global server context; the batch remains queued.");
        return;
      }
      handedOff = true;
    } catch (Throwable failure) {
      AdaptLog.warn("Config hotload filesystem scan failed: " + failure.getMessage());
      AdaptLog.error(failure);
    } finally {
      if (!handedOff) {
        hotloadPollInFlight.set(false);
      }
    }
  }

  private List<ConfigHotloadEngine.StableContentSnapshot> pollConfigSnapshots() {
    List<ConfigHotloadEngine.StableContentSnapshot> touched = new ArrayList<>(hotloadEngine.pollTouchedSnapshots());
    touched.sort(Comparator
        .comparingInt(this::hotloadPriority)
        .thenComparing((ConfigHotloadEngine.StableContentSnapshot snapshot) -> snapshot.file().getAbsolutePath()));
    return touched;
  }

  private void applyConfigChanges(long generation, List<ConfigHotloadEngine.StableContentSnapshot> touched) {
    try {
      if (generation != hotloadGeneration.get()) {
        return;
      }

      boolean refreshedSomething = false;
      for (ConfigHotloadEngine.StableContentSnapshot snapshot : touched) {
        refreshedSomething = processConfigChange(snapshot) || refreshedSomething;
      }

      if (refreshedSomething) {
        refreshOpenAdaptGuis();
      }
      if (watching && !AdaptConfig.get().isHotload()) {
        syncWatching();
      }
    } finally {
      hotloadPollInFlight.set(false);
    }
  }

  private void retainSnapshotsForRetry(List<ConfigHotloadEngine.StableContentSnapshot> snapshots) {
    for (ConfigHotloadEngine.StableContentSnapshot snapshot : snapshots) {
      hotloadEngine.retrySnapshot(snapshot);
    }
  }

  private boolean processConfigChange(ConfigHotloadEngine.StableContentSnapshot snapshot) {
    File file = snapshot.file();
    if ("missing".equals(snapshot.signature()) && !isLocaleLanguageFile(file)) {
      hotloadEngine.processSnapshotChange(snapshot, (ConfigHotloadEngine.StableContentSnapshot ignored) -> true, null);
      AdaptLog.warn("Config was removed; retaining the last valid runtime state without recreating " + file.getPath() + ".");
      return false;
    }

    return hotloadEngine.processSnapshotChange(snapshot,
        (ConfigHotloadEngine.StableContentSnapshot changed) -> isCurrent(changed)
            && applyConfigChange(changed.file(), changed.normalizedContent()),
        (ConfigHotloadEngine.ContentDelta delta) -> {
      if (isModelsConfigFile(file)) {
        return;
      }

      notifyOps(file, delta.before(), delta.after());
    });
  }

  /**
   * The snapshot was read on the IO worker; the file may have been edited again, or applied by {@link #reload()}, before
   * this batch reached the server thread. A stale snapshot is skipped: the engine sees the file no longer matches it
   * and queues the newer content for the next poll.
   */
  private boolean isCurrent(ConfigHotloadEngine.StableContentSnapshot snapshot) {
    try {
      return Objects.equals(snapshot.normalizedContent(), normalizeContent(readFileContent(snapshot.file())));
    } catch (UncheckedIOException unreadable) {
      return false;
    }
  }

  private boolean applyConfigChange(File file, String raw) {
    try {
      if (isAdaptConfigFile(file)) {
        boolean ok = AdaptConfig.reloadSnapshot(raw, file);
        if (ok) {
          refreshGlobalRuntimeSettings();
        } else {
          AdaptLog.warn("Skipped hotload for " + file.getPath() + " due to invalid config.");
        }
        return ok;
      }

      if (isLocaleLanguageFile(file)) {
        boolean ok = AdaptLanguage.reloadLanguageSnapshot(file, raw);
        SkillRegistry registry = skillRegistry();
        if (ok && registry != null) {
          registry.synchronizeAdvancementRuntime();
        }
        return ok;
      }

      if (isSkillConfigFile(file)) {
        return reloadSkillConfig(file, raw);
      }

      if (isAdaptationConfigFile(file)) {
        return reloadAdaptationConfig(file, raw);
      }

      if (isModelsConfigFile(file)) {
        return CustomModel.reloadSnapshot(raw);
      }

      return validateConfig(raw, file);
    } catch (Throwable e) {
      AdaptLog.warn("Skipped hotload for " + file.getPath() + " due to invalid config: " + e.getMessage());
      AdaptLog.error(e);
      return false;
    }
  }

  private boolean reloadSkillConfig(File file, String raw) {
    Id skillName = contentId(skillsFolder, file);
    SkillRegistry registry = skillRegistry();
    if (skillName == null || registry == null) {
      return false;
    }

    boolean ok = registry.hotReloadSkillConfig(skillName, raw, file);
    if (ok) {
      AdaptationListingHandler.initializeAdaptationListings();
    } else {
      AdaptLog.warn("Skipped hotload for " + file.getPath() + " due to invalid skill config.");
    }
    return ok;
  }

  private boolean reloadAdaptationConfig(File file, String raw) {
    Id adaptationName = contentId(adaptationsFolder, file);
    SkillRegistry registry = skillRegistry();
    if (adaptationName == null || registry == null) {
      return false;
    }

    for (Skill<?> skill : registry.getAllSkills()) {
      for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
        if (!adaptation.getId().equals(adaptationName)) {
          continue;
        }

        boolean ok = registry.hotReloadAdaptationConfig(adaptationName, raw, file);
        if (ok) {
          AdaptationListingHandler.initializeAdaptationListings();
        } else {
          AdaptLog.warn("Skipped hotload for " + file.getPath() + " due to invalid adaptation config.");
        }
        return ok;
      }
    }

    return validateConfig(raw, file);
  }

  private void refreshGlobalRuntimeSettings() {
    String previousLocale = AdaptLanguage.activeLocale();
    if (AdaptLanguage.reloadConfiguredLocale() && !previousLocale.equals(AdaptLanguage.activeLocale())) {
      AdaptLanguage.requestConfiguredLocale();
    }

    if (AdaptConfig.get().isCustomModels()) {
      CustomModel.reloadFromDiskPassive();
    } else {
      CustomModel.clear();
    }

    SkillRegistry registry = skillRegistry();
    if (registry != null) {
      registry.synchronizeAdvancementRuntime();
    }
  }

  private boolean validateConfig(String raw, File file) {
    try {
      return parseStructured(raw, file) != null;
    } catch (Throwable e) {
      AdaptLog.error(e);
      return false;
    }
  }

  private int hotloadPriority(ConfigHotloadEngine.StableContentSnapshot snapshot) {
    return filePriority(snapshot.file());
  }

  private int filePriority(File file) {
    if (isAdaptConfigFile(file)) {
      return 0;
    }
    if (isSkillConfigFile(file)) {
      return 1;
    }
    if (isAdaptationConfigFile(file)) {
      return 2;
    }
    if (isModelsConfigFile(file)) {
      return 3;
    }
    return 4;
  }

  private boolean isAdaptConfigFile(File file) {
    return sameFile(file, adaptConfigFile);
  }

  private boolean isModelsConfigFile(File file) {
    return sameFile(file, modelsFile);
  }

  private boolean isSkillConfigFile(File file) {
    return isBelow(skillsFolder, file) && ConfigFileSupport.isTomlFile(file);
  }

  private boolean isAdaptationConfigFile(File file) {
    return isBelow(adaptationsFolder, file) && ConfigFileSupport.isTomlFile(file);
  }

  private boolean isLocaleLanguageFile(File file) {
    return isDirectChild(localeLanguageFolder, file)
        && AdaptLanguage.isLanguageFile(file);
  }

  private boolean isManagedConfigFile(File file) {
    return !isTemporaryArtifact(file)
        && (isAdaptConfigFile(file)
        || isModelsConfigFile(file)
        || isSkillConfigFile(file)
        || isAdaptationConfigFile(file)
        || isLocaleLanguageFile(file));
  }

  private boolean isTemporaryArtifact(File file) {
    if (file == null) {
      return false;
    }
    String name = file.getName().toLowerCase(Locale.ROOT);
    return name.startsWith(".")
        || name.startsWith("~")
        || name.startsWith("#")
        || name.endsWith("~")
        || name.contains(".tmp.")
        || name.contains(".temp.")
        || name.contains(".part.")
        || name.contains(".swp.")
        || name.contains(".swx.")
        || name.contains(".bak.");
  }

  private boolean isDirectChild(File parent, File child) {
    if (parent == null || child == null) {
      return false;
    }

    File childParent = child.getParentFile();
    return childParent != null && sameFile(parent, childParent);
  }

  private boolean sameFile(File a, File b) {
    return a != null && b != null && a.getAbsoluteFile().equals(b.getAbsoluteFile());
  }

  private boolean isBelow(File parent, File child) {
    if (parent == null || child == null) {
      return false;
    }
    File current = child.getParentFile();
    while (current != null) {
      if (sameFile(parent, current)) {
        return true;
      }
      current = current.getParentFile();
    }
    return false;
  }

  /** The skill or adaptation a config file below {@code folder} belongs to: {@code <namespace>/<path>.toml}. */
  private Id contentId(File folder, File file) {
    return AdaptEnvironment.contentIdOfConfig(folder.getAbsoluteFile().toPath().relativize(file.getAbsoluteFile().toPath()).toString());
  }

  private List<File> listKnownConfigFiles() {
    List<File> files = new ArrayList<>();
    Map<String, File> added = new HashMap<>();

    addIfManaged(files, added, adaptConfigFile);
    addIfManaged(files, added, modelsFile);

    addDescendants(skillsFolder, files, added);
    addDescendants(adaptationsFolder, files, added);
    addDirectChildren(localeLanguageFolder, files, added);

    return files;
  }

  private void addDirectChildren(File folder, List<File> out, Map<String, File> added) {
    if (folder == null || !folder.exists() || !folder.isDirectory()) {
      return;
    }

    File[] children = folder.listFiles();
    if (children == null || children.length == 0) {
      return;
    }

    for (File child : children) {
      if (child == null || !child.isFile()) {
        continue;
      }
      addIfManaged(out, added, child);
    }
  }

  private void addDescendants(File folder, List<File> out, Map<String, File> added) {
    File[] children = folder == null ? null : folder.listFiles();
    if (children == null) {
      return;
    }
    for (File child : children) {
      if (child.isDirectory()) {
        addDescendants(child, out, added);
      } else if (child.isFile()) {
        addIfManaged(out, added, child);
      }
    }
  }

  private void addIfManaged(List<File> out, Map<String, File> added, File file) {
    if (file == null || !isManagedConfigFile(file)) {
      return;
    }

    String path = file.getAbsolutePath();
    if (added.putIfAbsent(path, file) != null) {
      return;
    }

    out.add(file);
  }

  private String readFileContent(File file) {
    if (file == null || !file.exists() || !file.isFile()) {
      return null;
    }

    try (InputStream input = Files.newInputStream(file.toPath())) {
      byte[] content = input.readNBytes(MAX_HOTLOAD_CONFIG_BYTES + 1);
      if (content.length > MAX_HOTLOAD_CONFIG_BYTES) {
        throw new IOException("Config exceeds " + MAX_HOTLOAD_CONFIG_BYTES + " bytes: " + file);
      }
      return new String(content, StandardCharsets.UTF_8);
    } catch (IOException failure) {
      throw new UncheckedIOException("Failed to capture hotload content from " + file, failure);
    }
  }

  private String normalizeContent(String text) {
    if (text == null) {
      return null;
    }
    return ConfigFileSupport.normalize(text);
  }

  private JsonElement parseStructured(String raw, File file) {
    if (raw == null || raw.isBlank()) {
      return null;
    }

    return ConfigFileSupport.parseToJsonElement(raw, file);
  }

  /**
   * The operator diff parses both versions of the file (a language file is thousands of keys), so it is built on its
   * own worker, which keeps the file poll free and which {@link #stop()} drains before the plugin unloads; the messages
   * go out from the server thread.
   */
  private void notifyOps(File file, String before, String after) {
    ExecutorService active = operatorDiffs;
    if (active == null) {
      return;
    }
    long generation = hotloadGeneration.get();
    try {
      active.execute(() -> notifyOpsOfDiff(generation, file, before, after));
    } catch (RejectedExecutionException stopped) {
      AdaptLog.verbose("Skipped the operator diff for " + file.getName() + ": config hotload stopped.");
    }
  }

  private void notifyOpsOfDiff(long generation, File file, String before, String after) {
    if (generation != hotloadGeneration.get()) {
      return;
    }
    List<ConfigHotloadEngine.DiffEntry> diffs = ConfigHotloadEngine.computeStructuredDiff(
        before,
        after,
        (String raw) -> parseStructured(raw, null)
    );
    if (diffs.isEmpty()) {
      return;
    }

    String relative = relativizeToDataFolder(file);
    List<String> messages = new ArrayList<>();
    int shown = Math.min(MAX_DIFF_MESSAGES_PER_FILE, diffs.size());
    for (int i = 0; i < shown; i++) {
      ConfigHotloadEngine.DiffEntry diff = diffs.get(i);
      messages.add(formatHotloadMessage(relative, diff.key(), diff.oldValue(), diff.newValue()));
    }

    if (diffs.size() > shown) {
      int remaining = diffs.size() - shown;
      messages.add(AdaptLanguage.text(
          RuntimeMessages.CONFIG_HOTLOAD_TRUNCATED,
          untrusted("file", relative),
          trusted("remaining", remaining)
      ));
    }

    if (generation != hotloadGeneration.get()) {
      return;
    }
    Tasks.s(() -> {
      AdaptServer server = adaptServer();
      if (server == null) {
        return;
      }
      int refused = 0;
      for (PlayerRef player : server.getOnlinePlayerSnapshot()) {
        if (!scheduleOperatorNotification(player, messages, Sounds.BLOCK_NOTE_BLOCK_PLING)) {
          refused++;
        }
      }
      if (refused > 0) {
        AdaptLog.warn("Config hotload could not schedule operator notifications for " + refused + " online players.");
      }
    });
  }

  static boolean scheduleOperatorNotification(PlayerRef player, List<String> messages, Id sound) {
    return Tasks.runEntity(player, () -> {
      if (!player.isOp()) {
        return;
      }
      player.playSound(player.location(), sound, SoundCategory.MASTER, 0.8f, 1.6f);
      messages.forEach(player::sendMessage);
    });
  }

  private String formatHotloadMessage(String file, String key, String oldValue, String newValue) {
    return AdaptLanguage.text(
        RuntimeMessages.CONFIG_HOTLOADED,
        untrusted("file", file),
        untrusted("key", key),
        untrusted("oldValue", formatValue(oldValue)),
        untrusted("newValue", formatValue(newValue))
    );
  }

  private String formatValue(String value) {
    return ConfigHotloadEngine.compactValue(value, 120);
  }

  private String relativizeToDataFolder(File file) {
    try {
      return AdaptEnvironment.dataDirectory().relativize(file.toPath()).toString();
    } catch (Throwable e) {
      return file.getName();
    }
  }

  private void refreshOpenAdaptGuis() {
    Tasks.s(() -> {
      for (Map.Entry<UUID, GuiWindow> entry : GuiSessions.snapshot().entrySet()) {
        UUID playerId = entry.getKey();
        GuiWindow window = entry.getValue();
        PlayerRef player = onlinePlayer(playerId);
        if (isStaleGuiEntry(player, window)) {
          GuiSessions.untrack(playerId, window);
          continue;
        }

        reopenFromTag(player, window.getTag());
      }
    });
  }

  /** A menu drops visibility synchronously inside the close event, before its close callback runs. */
  static boolean isStaleGuiEntry(PlayerRef player, GuiWindow window) {
    if (player == null || window == null || !player.isOnline()) {
      return true;
    }

    if (!window.isVisible()) {
      return true;
    }

    PlayerRef viewer = window.getViewer();
    return viewer == null || !player.uuid().equals(viewer.uuid());
  }

  private void reopenFromTag(PlayerRef player, String tag) {
    if ("/".equals(tag)) {
      SkillsGui.open(player);
      return;
    }

    if (tag == null) {
      return;
    }

    if (tag.startsWith("config/")) {
      ConfigGui.reopenFromTag(player, tag);
      return;
    }

    if (!tag.startsWith("skill/")) {
      return;
    }

    String[] parts = tag.substring("skill/".length()).split("\\|");
    SkillRegistry registry = skillRegistry();
    Skill<?> skill = registry == null || parts[0].isEmpty() ? null : registry.getSkill(parts[0]);
    if (skill == null || !skill.isEnabled()) {
      SkillsGui.open(player);
      return;
    }

    if (parts.length == 1) {
      ComponentHost.of(skill).openGui(player);
      return;
    }

    Id adaptationName = Id.tryParse(parts[1]);
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(skill)) {
      if (!adaptation.getId().equals(adaptationName)) {
        continue;
      }

      if (adaptation.isEnabled()) {
        ComponentHost.of(adaptation).openGui(player);
      } else {
        ComponentHost.of(skill).openGui(player);
      }
      return;
    }

    ComponentHost.of(skill).openGui(player);
  }

  private static PlayerRef onlinePlayer(UUID playerId) {
    AdaptCore core = AdaptCore.current();
    return core == null ? null : core.getPlatform().host().player(playerId);
  }

  private static AdaptServer adaptServer() {
    AdaptCore core = AdaptCore.current();
    return core == null ? null : core.getAdaptServer();
  }

  private static SkillRegistry skillRegistry() {
    AdaptServer server = adaptServer();
    return server == null ? null : server.getSkillRegistry();
  }
}
