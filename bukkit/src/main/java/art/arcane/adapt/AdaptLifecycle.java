package art.arcane.adapt;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.projectile.ProjectileReplacements;
import art.arcane.adapt.bukkit.feature.BukkitFeatures;
import art.arcane.adapt.bukkit.feature.menu.MenuCursor;
import art.arcane.adapt.bukkit.platform.AddonProviders;
import art.arcane.adapt.bukkit.platform.BukkitLog;
import art.arcane.adapt.bukkit.platform.BukkitNatives;
import art.arcane.adapt.bukkit.platform.BukkitPlatform;
import art.arcane.adapt.bukkit.platform.BukkitSupportedVersions;
import art.arcane.adapt.bukkit.platform.data.BlockDataListener;
import art.arcane.adapt.bukkit.port.BukkitClientLink;
import art.arcane.adapt.bukkit.port.BukkitPorts;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.content.integration.hiddenore.HiddenOreLink;
import art.arcane.adapt.content.protector.BukkitClaimsProtector;
import art.arcane.adapt.content.protector.BukkitProtector;
import art.arcane.adapt.content.protector.ChestProtectProtector;
import art.arcane.adapt.content.protector.FactionsClaimProtector;
import art.arcane.adapt.content.protector.GriefDefenderProtector;
import art.arcane.adapt.content.protector.GriefPreventionProtector;
import art.arcane.adapt.content.protector.LocketteProProtector;
import art.arcane.adapt.content.protector.ResidenceProtector;
import art.arcane.adapt.content.protector.WorldGuardFlags;
import art.arcane.adapt.content.protector.WorldGuardProtector;
import art.arcane.adapt.content.protector.WorldGuardRegionPolicySource;
import art.arcane.adapt.engine.AdaptPermissionRegistrar;
import art.arcane.adapt.engine.ComponentRegistrar;
import art.arcane.adapt.engine.asset.BuiltinAssets;
import art.arcane.adapt.engine.bridge.HostKeys;
import art.arcane.adapt.engine.data.WorldData;
import art.arcane.adapt.engine.data.WorldDataLoader;
import art.arcane.adapt.engine.fx.ViewerDisplayDirector;
import art.arcane.adapt.engine.fx.ViewerGlowCoordinator;
import art.arcane.adapt.engine.protection.RegionPolicyService;
import art.arcane.adapt.engine.tick.Ticker;
import art.arcane.adapt.engine.version.Version;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.papi.AdaptPlaceholderInstaller;
import art.arcane.adapt.papi.AdaptPlaceholders;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.common.plugin.AdaptService;
import art.arcane.adapt.util.common.scheduling.J;
import art.arcane.adapt.util.common.world.WorldBlockScanScheduler;
import art.arcane.adapt.util.config.ConfigFileSupport;
import art.arcane.adapt.util.project.redis.RedisSync;
import art.arcane.adapt.util.secret.SecretSplash;
import art.arcane.volmlib.integration.VaultEconomy;
import art.arcane.volmlib.nativelib.entity.EntityGlow;
import art.arcane.volmlib.nativelib.entity.EntityGlowAccess;
import art.arcane.volmlib.util.bukkit.papi.PlaceholderRegistration;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.collection.KMap;
import art.arcane.volmlib.util.diagnostics.BukkitDebugDump;
import art.arcane.volmlib.util.diagnostics.DebugDumpContributor;
import art.arcane.volmlib.util.director.help.DirectorMiniMenu;
import art.arcane.volmlib.util.io.JarScanner;
import art.arcane.volmlib.util.plugin.ComponentText;
import art.arcane.volmlib.util.plugin.SplashScreenSupport;
import art.arcane.volmlib.util.update.BukkitUpdateService;
import de.crazydev22.platformutils.PlatformUtils;
import org.bukkit.Bukkit;
import org.bukkit.plugin.PluginManager;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import static art.arcane.adapt.util.director.context.AdaptationListingHandler.initializeAdaptationListings;

/**
 * Starts and stops Adapt's runtime for the plugin class and hands out its services. Kept apart from {@link Adapt} so
 * the classes these touch stay out of the packed jar's bootstrap and ship inside its compressed runtime.
 */
public final class AdaptLifecycle {
  private static final long STARTUP_SLOW_PHASE_MS = 1500L;
  private static final long SHUTDOWN_CLEANUP_TIMEOUT_MS = 5_000L;
  private static final int BSTATS_PLUGIN_ID = 24221;
  private static final Logger GLOWING_ENTITIES_LOGGER = Logger.getLogger("GlowingEntities");

  private final Adapt adapt;
  private final AtomicBoolean alreadyDrained = new AtomicBoolean(false);
  private final KList<Runnable> postShutdown = new KList<>();
  private final List<BukkitProtector> protectors = new ArrayList<>();
  private KMap<Class<? extends AdaptService>, AdaptService> services;
  private EntityGlow glowingEntities;
  private ViewerGlowCoordinator viewerGlowCoordinator;
  private volatile AdaptCore core;
  private RedisSync redisSync;
  private VaultEconomy vaultEconomy;
  private volatile PlaceholderRegistration papiRegistration;
  // AdaptMetrics owns all bstats types; never reference them from this class (slimjar link trap)
  private AdaptMetrics metrics;
  private BukkitDebugDump debugDump;
  private volatile BukkitUpdateService updates;

  AdaptLifecycle(Adapt adapt) {
    this.adapt = adapt;
  }

  static void installEnvironment() {
    AdaptEnvironment.install(new BukkitLog(), AdaptLifecycle::dataDirectory);
    AdaptEnvironment.bindConfig(new BukkitAdaptConfig());
  }

  private static Path dataDirectory() {
    Adapt current = Adapt.instance;
    File folder = current == null ? null : current.getDataFolder();
    return folder == null ? null : folder.toPath();
  }

  private EntityGlow glowingEntities() {
    return glowingEntities;
  }

  public ViewerGlowCoordinator viewerGlowCoordinator() {
    return viewerGlowCoordinator;
  }

  public AdaptCore core() {
    return core;
  }

  public RedisSync redisSync() {
    return redisSync;
  }

  public VaultEconomy vaultEconomy() {
    return vaultEconomy;
  }

  public BukkitDebugDump debugDump() {
    return debugDump;
  }

  Ticker ticker() {
    AdaptCore running = core;
    return running == null ? null : running.getTicker();
  }

  AdaptServer adaptServer() {
    AdaptCore running = core;
    return running == null ? null : running.getAdaptServer();
  }

  void discardViewer(UUID viewer) {
    ViewerGlowCoordinator coordinator = viewerGlowCoordinator;
    if (coordinator != null) {
      coordinator.discardViewer(viewer);
    }
  }

  void postShutdown(Runnable r) {
    postShutdown.add(r);
  }

  void reconfigureUpdates() {
    BukkitUpdateService current = updates;
    if (current != null) {
      current.reconfigure();
    }
  }

  void onLoad() {
    BuiltinAssets.preload(AdaptCore.class.getClassLoader());
    HostKeys.key();
    if (adapt.getServer().getPluginManager().getPlugin("WorldGuard") != null) {
      WorldGuardFlags.register();
    }
  }

  private static void runStartupPhaseVoid(String phase, Runnable action) {
    runStartupPhase(phase, () -> {
      action.run();
      return null;
    });
  }

  private static <T> T runStartupPhase(String phase, Supplier<T> action) {
    if (phase == null || phase.isBlank()) {
      return action.get();
    }

    Adapt.verbose(() -> "Startup phase: " + phase);
    long start = System.currentTimeMillis();
    try {
      return action.get();
    } finally {
      long elapsed = System.currentTimeMillis() - start;
      if (elapsed >= STARTUP_SLOW_PHASE_MS) {
        Adapt.warn("Startup phase '" + phase + "' took " + elapsed + "ms.");
      } else {
        Adapt.verbose("Startup phase '" + phase + "' took " + elapsed + "ms.");
      }
    }
  }

  @SuppressWarnings("unchecked")
  void start() {
    alreadyDrained.set(false);
    Adapt.platform = PlatformUtils.createPlatform(adapt);
    Adapt.audiences = Adapt.platform.getAudienceProvider();
    services = new KMap<>();
    runStartupPhaseVoid("discover-services", () -> initialize("art.arcane.adapt.service")
        .forEach((i) -> services.put((Class<? extends AdaptService>) i.getClass(), (AdaptService) i)));
    runStartupPhaseVoid("platform", () -> {
      installPlatformFeatures();
      BukkitPlatform.start(adapt);
    });
    BukkitPorts.install(adapt);
    if (Engine.addons().find(Id.ADAPT).isEmpty()) {
      Engine.addons().installBuiltin(HostKeys.key(), new BuiltinAddon());
    }
    core = new AdaptCore(BukkitPlatform.platform(), BukkitPlatform.bus(), new ComponentRegistrar(BukkitPlatform.bus()));
    runStartupPhaseVoid("core-services", core::startServices);
    updates = BukkitUpdateService.register(adapt, new BukkitUpdateService.Options(
        "VolmitSoftware", "Adapt", "adapt.update", () -> AdaptConfig.get().isAutoUpdateCheck()));
    debugDump = BukkitDebugDump.create(adapt, new BukkitDebugDump.Options(() -> true, this::captureDebugState,
        new BukkitDebugDump.Presentation("/adapt debug dump", "/adapt debug",
            DirectorMiniMenu.Theme.adaptRed(),
            (key, arguments) -> ComponentText.literal(AdaptLanguage.directorResolver().resolve(key, arguments)))));
    vaultEconomy = new VaultEconomy(adapt);
    registerPapiExpansion();
    redisSync = new RedisSync();
    initializeGlowingEntities();
    runStartupPhase("start-sim", () -> {
      startSim();
      return null;
    });
    adapt.registerListener(new BlockDataListener(adapt));
    adapt.registerListener(new AddonProviders());
    adapt.registerListener(new MenuCursor());
    adapt.registerListener(Version.get());
    setupMetrics();
    startupPrint(); // Splash screen
    PluginManager pluginManager = adapt.getServer().getPluginManager();
    if (pluginManager.isPluginEnabled("WorldGuard")) {
      registerProtector(new WorldGuardProtector());
      RegionPolicyService.install(new WorldGuardRegionPolicySource());
    }
    if (pluginManager.isPluginEnabled("Factions")) {
      registerProtector(new FactionsClaimProtector());
    }
    if (pluginManager.isPluginEnabled("ChestProtect")) {
      registerProtector(new ChestProtectProtector());
    }
    if (pluginManager.isPluginEnabled("Residence")) {
      registerProtector(new ResidenceProtector());
    }
    if (pluginManager.isPluginEnabled("GriefDefender")) {
      registerProtector(new GriefDefenderProtector());
    }
    if (pluginManager.isPluginEnabled("GriefPrevention")) {
      registerProtector(new GriefPreventionProtector());
    }
    if (pluginManager.isPluginEnabled("LockettePro")) {
      registerProtector(new LocketteProProtector());
    }
    registerProtector(new BukkitClaimsProtector());
    if (Adapt.isHiddenOreIntegrationAvailable(pluginManager)) {
      HiddenOreLink.activate(adapt);
    } else if (pluginManager.getPlugin("HiddenOre") != null) {
      Adapt.warn("HiddenOre is installed but disabled. Adapt will continue without HiddenOre integration; review HiddenOre's startup error and configuration.");
    }
    initializeAdaptationListings();
    services.values().forEach(AdaptService::onEnable);
    services.values().forEach(adapt::registerListener);
    ConfigFileSupport.flushCreatedConfigSummary();
  }

  private KList<Object> initialize(String packageName) {
    JarScanner js = new JarScanner(adapt.getJarFile(), packageName);
    KList<Object> v = new KList<>();
    J.attempt(js::scan);
    for (Class<?> i : js.getClasses()) {
      try {
        Adapt.verbose("Found class: " + i.getName());
        v.add(i.getDeclaredConstructor().newInstance());
      } catch (Throwable e) {
        Adapt.verbose("Failed to load class: " + i.getName());
        StringWriter writer = new StringWriter();
        e.printStackTrace(new PrintWriter(writer));
        for (String line : writer.toString().split("\n")) {
          Adapt.verbose(line);
        }
      }
    }
    return v;
  }

  private void installPlatformFeatures() {
    try {
      BukkitFeatures.install(adapt, this::glowingEntities, ViewerGlowCoordinator.glowingEntitiesLock());
    } catch (RuntimeException | LinkageError failure) {
      Adapt.warn("Platform features are unavailable: " + summarizeThrowable(failure));
    }
  }

  private void initializeGlowingEntities() {
    GLOWING_ENTITIES_LOGGER.setFilter(record -> record.getLevel().intValue() >= Level.WARNING.intValue());
    try {
      glowingEntities = BukkitNatives.find(EntityGlowAccess.class).map(access -> access.create(adapt)).orElse(null);
    } catch (Throwable t) {
      glowingEntities = null;
      Adapt.warn("GlowingEntities is unavailable: " + summarizeThrowable(t) + ". Glow-based effects will be disabled.");
    }
    viewerGlowCoordinator = new ViewerGlowCoordinator(glowingEntities);
  }

  private String summarizeThrowable(Throwable throwable) {
    if (throwable == null) {
      return "unknown";
    }

    Throwable root = throwable;
    while (root.getCause() != null && root.getCause() != root) {
      root = root.getCause();
    }

    StringBuilder summary = new StringBuilder(throwable.getClass().getSimpleName());
    appendMessage(summary, throwable.getMessage());
    if (root != throwable) {
      summary.append(" | cause=").append(root.getClass().getSimpleName());
      appendMessage(summary, root.getMessage());
    }
    return summary.toString();
  }

  private void appendMessage(StringBuilder builder, String message) {
    if (message != null && !message.isBlank()) {
      builder.append(": ").append(message);
    }
  }

  private void startSim() {
    ViewerDisplayDirector.startRuntime();
    ViewerDisplayDirector.purgeOrphans();
    adapt.registerListener(new WorldDataLoader());
    WorldDataLoader.load(Bukkit.getWorlds());
    long startServer = System.currentTimeMillis();
    core.startRuntime();
    int registeredPermissions = AdaptPermissionRegistrar.registerXpMultiplierNodes(Bukkit.getPluginManager(), AdaptConfig.get().getPermissionXpMultipliers());
    Adapt.verbose("start-sim detail: registered " + registeredPermissions + " XP multiplier permission nodes");
    long serverMs = System.currentTimeMillis() - startServer;
    if (serverMs >= STARTUP_SLOW_PHASE_MS) {
      Adapt.warn("start-sim detail: core runtime init took " + serverMs + "ms.");
    } else {
      Adapt.verbose("start-sim detail: core runtime init in " + serverMs + "ms");
    }

  }

  private DebugDumpContributor.Report captureDebugState() {
    String state = "Language: " + AdaptLanguage.activeLocale()
        + "\nLanguage source: " + AdaptLanguage.sourceState()
        + "\nServices: " + (services == null ? 0 : services.size());
    return () -> state;
  }

  private void stopSim() {
    runShutdownPhase("world block scan scheduler", WorldBlockScanScheduler::reset);
    for (Runnable task : List.copyOf(postShutdown)) {
      runShutdownPhase("post-shutdown task", task::run);
    }
    postShutdown.clear();
    runShutdownPhase("station headers", () -> {
      if (!BukkitClientLink.drainStationHeaders(SHUTDOWN_CLEANUP_TIMEOUT_MS)) {
        Adapt.warn("Station header cleanup was incomplete at shutdown.");
      }
    });
    // Stored items encode through the running API, which stops with the core runtime.
    runShutdownPhase("world data save", WorldData::saveAll);
    AdaptCore running = core;
    if (running != null) {
      runShutdownPhase("core runtime", running::stopRuntime);
    }
    runShutdownPhase("projectile replacements", ProjectileReplacements::clear);
    runShutdownPhase("viewer displays", () -> {
      if (!ViewerDisplayDirector.clearAllAndAwait(SHUTDOWN_CLEANUP_TIMEOUT_MS)) {
        Adapt.warn("Private display cleanup was incomplete at shutdown.");
      }
    });
    runShutdownPhase("world data", WorldData::stop);
  }

  void stop() {
    runShutdownPhase("PlaceholderAPI", this::unregisterPapiExpansion);
    if (!alreadyDrained.compareAndSet(false, true)) {
      return;
    }
    if (debugDump != null) {
      debugDump.close();
      debugDump = null;
    }
    if (updates != null) {
      updates.close();
      updates = null;
    }
    if (services != null) {
      for (AdaptService service : List.copyOf(services.values())) {
        runShutdownPhase("service " + service.getClass().getSimpleName(), service::onDisable);
      }
    }
    if (metrics != null) {
      runShutdownPhase("metrics", metrics::shutdown);
      metrics = null;
    }
    runShutdownPhase("simulation", this::stopSim);
    AdaptCore running = core;
    if (running != null) {
      runShutdownPhase("core services", running::stopServices);
    }
    if (redisSync != null) {
      RedisSync activeRedisSync = redisSync;
      redisSync = null;
      runShutdownPhase("Redis", activeRedisSync::close);
    }
    if (viewerGlowCoordinator != null) {
      ViewerGlowCoordinator activeCoordinator = viewerGlowCoordinator;
      viewerGlowCoordinator = null;
      runShutdownPhase("viewer glow coordinator", () -> {
        if (!activeCoordinator.clearAndAwait(2_000L)) {
          Adapt.warn("Private viewer glow cleanup did not complete before shutdown.");
        }
      });
    }
    if (glowingEntities != null) {
      EntityGlow activeGlowingEntities = glowingEntities;
      glowingEntities = null;
      runShutdownPhase("glowing entities", activeGlowingEntities::disable);
    }
    vaultEconomy = null;
    runShutdownPhase("region policy", RegionPolicyService::clear);
    runShutdownPhase("protectors", this::unregisterProtectors);
    if (services != null) {
      services.clear();
    }
    runShutdownPhase("platform", BukkitPlatform::stop);
    runShutdownPhase("ports", BukkitPorts::uninstall);
    core = null;
  }

  private void registerProtector(BukkitProtector protector) {
    AdaptApi.protection().register(protector);
    protectors.add(protector);
    Adapt.verbose("Protector: \"" + protector.name() + "\" registered.");
  }

  private void unregisterProtectors() {
    for (BukkitProtector protector : List.copyOf(protectors)) {
      AdaptApi.protection().unregister(protector);
      protector.unregister();
    }
    protectors.clear();
  }

  private void runShutdownPhase(String phase, ShutdownAction action) {
    try {
      action.run();
    } catch (Throwable error) {
      Adapt.warn("Shutdown phase failed (" + phase + "): " + error.getMessage());
      Adapt.error(error);
    }
  }

  private void registerPapiExpansion() {
    PlaceholderRegistration registration = new PlaceholderRegistration(adapt.getLogger());
    papiRegistration = registration;
    if (!PlaceholderRegistration.isPlaceholderApiEnabled()) {
      return;
    }

    AdaptPlaceholderInstaller.install(registration, AdaptPlaceholders.get(), adapt.getLogger());
  }

  private void unregisterPapiExpansion() {
    PlaceholderRegistration registration = papiRegistration;
    papiRegistration = null;

    if (registration != null) {
      registration.unregister();
    }

    AdaptPlaceholders.get().clear();
  }

  private void startupPrint() {
    if (!AdaptConfig.get().isSplashScreen()) {
      return;
    }
    String supportedMcVersion = BukkitSupportedVersions.RANGE;
    Random r = new Random();
    int game = r.nextInt(100);
    if (game < 90) {
      Adapt.info("\n" + C.DARK_GRAY + " █████" + C.DARK_RED + "╗ " + C.DARK_GRAY + "██████" + C.DARK_RED + "╗  " + C.DARK_GRAY + "█████" + C.DARK_RED + "╗ " + C.DARK_GRAY + "██████" + C.DARK_RED + "╗ " + C.DARK_GRAY + "████████" + C.DARK_RED + "╗\n" +
          C.DARK_GRAY + "██" + C.DARK_RED + "╔══" + C.DARK_GRAY + "██" + C.DARK_RED + "╗" + C.DARK_GRAY + "██" + C.DARK_RED + "╔══" + C.DARK_GRAY + "██" + C.DARK_RED + "╗" + C.DARK_GRAY + "██" + C.DARK_RED + "╔══" + C.DARK_GRAY + "██" + C.DARK_RED + "╗" + C.DARK_GRAY + "██" + C.DARK_RED + "╔══" + C.DARK_GRAY + "██" + C.DARK_RED + "╗╚══" + C.DARK_GRAY + "██" + C.DARK_RED + "╔══╝" + C.DARK_RED + "         Adapt, " + C.RED + "Abilities Refined" + C.RED + "[" + SplashScreenSupport.releaseTrain(adapt.getDescription().getVersion()) + " RELEASE]\n" +
          C.DARK_GRAY + "███████" + C.DARK_RED + "║" + C.DARK_GRAY + "██" + C.DARK_RED + "║  " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.DARK_GRAY + "███████" + C.DARK_RED + "║" + C.DARK_GRAY + "██████" + C.DARK_RED + "╔╝   " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.WHITE + "            Version: " + C.DARK_RED + adapt.getDescription().getVersion() + "     \n" +
          C.DARK_GRAY + "██" + C.DARK_RED + "╔══" + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.DARK_GRAY + "██" + C.DARK_RED + "║  " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.DARK_GRAY + "██" + C.DARK_RED + "╔══" + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.DARK_GRAY + "██" + C.DARK_RED + "╔═══╝    " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.WHITE + "            By: " + C.WHITE + "Volmit Software (Arcane Arts)" + C.WHITE + " | " + C.DARK_RED + "VolmitSoftware.com\n" +
          C.DARK_GRAY + "██" + C.DARK_RED + "║  " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.DARK_GRAY + "██████" + C.DARK_RED + "╔╝" + C.DARK_GRAY + "██" + C.DARK_RED + "║  " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.DARK_GRAY + "██" + C.DARK_RED + "║        " + C.DARK_GRAY + "██" + C.DARK_RED + "║" + C.WHITE + "            Server: " + C.DARK_RED + SplashScreenSupport.serverVersionWithoutMcSuffix(Bukkit.getVersion()) + C.WHITE + " | MC Support: " + C.DARK_RED + supportedMcVersion + "\n" +
          C.DARK_RED + "╚═╝  ╚═╝╚═════╝ ╚═╝  ╚═╝╚═╝        ╚═╝   " + C.WHITE + "            Java: " + C.DARK_RED + SplashScreenSupport.javaMajorVersion() + C.WHITE + " | Date: " + C.DARK_RED + SplashScreenSupport.startupDate() + "\n");
    } else {
      Adapt.info(SecretSplash.getSecretSplash().getRandom());
    }
  }

  private void setupMetrics() {
    if (BSTATS_PLUGIN_ID <= 0 || !AdaptConfig.get().isMetrics()) {
      return;
    }

    metrics = AdaptMetrics.start(adapt, BSTATS_PLUGIN_ID);
  }

  @FunctionalInterface
  private interface ShutdownAction {
    void run() throws Exception;
  }
}
