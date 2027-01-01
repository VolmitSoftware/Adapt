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

import java.util.Locale;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.engine.preference.DarkMode;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.value.MaterialValue;
import art.arcane.adapt.engine.xp.Curves;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.pack.hud.HudPlacement;
import art.arcane.adapt.pack.link.PackOffers;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.io.StorageMigration;
import art.arcane.adapt.util.config.ConfigFileSupport;
import art.arcane.adapt.util.config.TomlCodec;
import art.arcane.adapt.util.project.redis.RedisConfig;
import art.arcane.volmlib.util.collection.KList;
import art.arcane.volmlib.util.collection.KMap;
import art.arcane.volmlib.util.io.AtomicFileIO;
import art.arcane.volmlib.util.io.IO;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.Getter;
import lombok.Setter;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

@SuppressWarnings("ALL")
@Getter
public class AdaptConfig {
  private static final long MINIMUM_POPUP_DURATION_MILLIS = 100L;
  private static final long MAXIMUM_POPUP_DURATION_MILLIS = 60_000L;
  private static final Object CONFIG_LOCK = new Object();
  private static final String DEFAULT_ACTIVATOR_BLOCK = "BOOKSHELF";
  private static final Set<String> AIR_BLOCKS = Set.of("AIR", "CAVE_AIR", "VOID_AIR");
  private static volatile AdaptConfig config;
  @ConfigDoc(value = "Locale used for Adapt player and operator interfaces.", impact = "A supported non-English locale downloads into languages/<locale>.toml when missing. Edit language files directly; missing or invalid entries use built-in English.")
  private String language = "en_US";
  @ConfigDoc(value = "Enables anonymous bStats usage reporting for Adapt.", impact = "Set to false to disable Adapt's bStats submissions entirely. Requires a restart to take effect.")
  private boolean metrics = true;
  @ConfigDoc(value = "Reloads adapt.toml, models.toml, skill and adaptation configs and language files when they change on disk.", impact = "False starts no file watcher; edits then apply on /adapt config reload or a restart. A change to this key applies like any other edit.")
  private boolean hotload = true;
  @ConfigDoc(value = "Maximum distinct metrics retained for integration snapshot demand.", impact = "Clamped to 1 through 65536. Changes clear cached publications on the next one-second collection cycle.")
  private int integrationSnapshotMaxMetrics = 65_536;
  public boolean debug = false;
  @ConfigDoc(value = "Checks stable GitHub releases and includes Adapt in shared Volmit update notices.", impact = "Enabled by default and hot-reloadable. Disable to stop Adapt checks and notifications; /volmit plugins updates reports the disabled state.")
  public volatile boolean autoUpdateCheck = true;
  public boolean splashScreen = true;
  public boolean xpInCreative = false;
  @ConfigDoc(value = "Pays skill XP for mobs from spawners, trial spawners, spawn eggs, buckets, breeding, portals, commands and golem, snowman or wither builds.", impact = "False pays nothing for them in every skill, mutation and upgrade. True pays them like naturally spawned mobs.")
  private boolean rewardSpawnedMobKills = false;
  @ConfigDoc(value = "Applies Adapt's XP anti-farming rules: skill freshness and repeat decay, novelty, stillness and field-cycle decay, the per-minute XP earning limits, less XP each time one block spot is mined again, no XP for placed, replaced or bone-mealed blocks or for spawner, egg, bucket and bred mobs, the per-victim combat XP budget, the item transfer XP allowance and the per-minute cap on upgrade XP.", impact = "False turns all of them off at once and pays every source in full, whatever farmPrevention, xpIntegrity, xpEarningLimits and rewardSpawnedMobKills say. Minions, grave mobs and the killer's own pets still pay nothing, and placed blocks still give no extra drops. A skill's own xpProtections table overrides this per rule. Hot-reloadable.")
  private boolean xpProtections = true;
  public boolean allowAdaptationsInCreative = false;
  @ConfigDoc(value = "Allows players to customize their skill and adaptation settings.", impact = "Disable to force server defaults for every skill and adaptation preference and hide their settings controls. Saved choices are retained, and learning and unlearning remain available. Personal effects and language settings remain available. Hot-reloadable.")
  private boolean playerSettingsEnabled = true;
  private transient boolean appliedPlayerSettingsEnabled = true;
  /** Set when adapt.toml could not be read and these are the built-in defaults instead. */
  private transient boolean fallback;
  public String adaptActivatorBlock = "BOOKSHELF";
  public String adaptActivatorBlockName = "a Bookshelf";
  public boolean adaptActivatorAllowVerticalFaces = false;
  public List<String> blacklistedWorlds = List.of("minecraft:some_world_adapt_should_not_run_in", "example:another_world");
  @ConfigDoc(value = "Block names that no Adapt adaptation grows, such as CAVE_VINES and CAVE_VINES_PLANT for glow berries.", impact = "Growth Aura, Compost Cascade, Bee Shepherd, Accelerate, Time in a Bottle and Harvester Core tending skip listed blocks, and players cannot enable them in Growth Aura's growables menu. Natural growth and bone meal used by players are unaffected. Unknown names are ignored with a warning. Hot-reloadable.")
  private List<String> blacklistedGrowables = List.of();
  private transient Set<String> blacklistedGrowableBlocks = Set.of();
  @ConfigDoc(value = "Hard level cap applied to every skill line.", impact = "A skill line that passes the xp for this level is dropped back to the xp of level cap-1 and the player is granted 1 wisdom; level lookups also clamp their search cursor here.")
  public int experienceMaxLevel = 1000;
  boolean preventHunterSkillsWhenHungerApplied = true;
  private ValueConfig value = new ValueConfig();
  @ConfigDoc(value = "Level curve mapping skill xp to skill level. Default ADAPT_BALANCED is xp(L) = 100*L^2 + 1200*L, inverted as L(xp) = (sqrt(1440000 + 400*xp) - 1200) / 200.", impact = "Every family in the Curves enum is selectable and each one changes xp-per-level for skills, master xp and power; docs/05 - Configuration Math.md lists the formulas.")
  private Curves xpCurve = Curves.ADAPT_BALANCED;
  @ConfigDoc(value = "Flat master xp granted for each skill level a player gains.", impact = "Clamped to a finite non-negative value. Master xp for skill level i is playerXpPerSkillLevelUpBase + i*playerXpPerSkillLevelUpLevelMultiplier.")
  private double playerXpPerSkillLevelUpBase = 489;
  @ConfigDoc(value = "Master xp added per skill level already reached when a skill levels up.", impact = "Clamped to a finite non-negative value. Increasing it back-loads master progression toward high skill levels.")
  private double playerXpPerSkillLevelUpLevelMultiplier = 44;
  @ConfigDoc(value = "Maximum power is floor(maxPowerScale * sqrt(master level)), plus any region bonus. Each held adaptation uses 1 power at any level.", impact = "Clamped to a finite non-negative value. Lowering it shrinks how many adaptations a player can hold at once.")
  private double maxPowerScale = 1.6;
  private boolean hardcoreResetOnPlayerDeath = false;
  private boolean hardcoreNoRefunds = false;

  private boolean loginBonus = true;
  private boolean welcomeMessage = true;
  private boolean advancements = true;
  @ConfigDoc(value = "Controls whether Adapt shows the client advancement toast when an achievement unlocks.", impact = "Disable this to suppress Adapt's achievement popup and its client-controlled toast sound while still recording the achievement.")
  private boolean advancementUnlockToasts = true;
  @ConfigDoc(value = "Volume of Adapt's explicit level-up sounds on every tenth skill level.", impact = "Accepts 0.0 to mute these sounds through 1.0 for full volume; this cannot change the Minecraft client's built-in advancement-toast sound volume.")
  private double levelMilestoneSoundVolume = 0.175D;
  private boolean useEnchantmentTableParticleForActiveEffects = true;
  @ConfigDoc(value = "Controls whether pressing Escape closes the entire Adapt GUI stack.", impact = "When disabled, Escape returns to the parent Adapt menu until the player reaches the root Skills menu.")
  private boolean escClosesAllGuis = false;
  @ConfigDoc(value = "Shows Back buttons in Adapt menus that have a parent menu.", impact = "When disabled, the buttons are hidden; Escape navigation still follows escClosesAllGuis.")
  private boolean guiBackButton = true;
  private boolean customModels = true;
  private boolean automaticGradients = false;
  private int maxRecipeListPrecaution = 25;
  @ConfigDoc(value = "Whether players see aggregated skill XP gains on the action bar until they choose for themselves.", impact = "Each player can change it in the settings menu or with /adapt hud xp; XP awards and progression continue either way.")
  private boolean actionbarNotifyXp = true;
  @ConfigDoc(value = "Milliseconds an aggregated skill XP gain remains visible on the action bar.", impact = "Clamped to 100-60000 milliseconds and hot-reloadable. This has no effect while actionbarNotifyXp is disabled.")
  private long actionbarXpDurationMillis = 1_500L;
  @ConfigDoc(value = "Whether players see skill-level notifications on the action bar until they choose for themselves.", impact = "Each player can change it in the settings menu or with /adapt hud level; a player who hides them also hides master-level notifications. Level-up sounds are controlled independently.")
  private boolean actionbarNotifyLevel = true;
  @ConfigDoc(value = "Shows master-level and maximum-power notifications on the action bar.", impact = "Disable this to suppress the account-wide level popup while leaving progression and level-up sounds controlled independently.")
  private boolean actionbarNotifyMasterLevel = true;
  @ConfigDoc(value = "Milliseconds skill-level and master-level notifications remain visible on the action bar.", impact = "Clamped to 100-60000 milliseconds and hot-reloadable. This does not change the XP ticker duration.")
  private long actionbarLevelDurationMillis = 2_500L;
  @ConfigDoc(value = "Plays sounds caused by skill-level and master-level progression and adaptation learning.", impact = "Disable this to mute progression sounds without muting adaptation gameplay sounds; the player's aesthetic effects preference also mutes them for that player.")
  private boolean progressionSoundsEnabled = true;
  @ConfigDoc(value = "Draws the particles of skill level-ups and adaptation learning.", impact = "Disable this to keep level-ups and learning free of particles; the burst is small either way, and the player's aesthetic effects preference also hides it.")
  private boolean progressionParticlesEnabled = true;
  private boolean unlearnAllButton = false;
  @ConfigDoc(value = "Lists every enabled skill in the skills GUI even when a player has no progress in it.", impact = "Display only; use permissions and progression requirements are still enforced.")
  private boolean guiShowAllSkills = false;
  private Gui gui = new Gui();
  private Effects effects = new Effects();
  private FarmPrevention farmPrevention = new FarmPrevention();
  private AdaptationXp adaptationXp = new AdaptationXp();
  private XpIntegrity xpIntegrity = new XpIntegrity();
  private XpEarningLimits xpEarningLimits = new XpEarningLimits();
  private Mutations mutations = new Mutations();
  private Masterwork masterwork = new Masterwork();
  private RedisConfig redis = new RedisConfig();
  private SqlSettings sql = new SqlSettings();
  private Protector protectorSupport = new Protector();
  private AbilityApi abilityApi = new AbilityApi();
  private LearningEconomy learningEconomy = new LearningEconomy();
  private PermissionXpMultipliers permissionXpMultipliers = new PermissionXpMultipliers();
  @ConfigDoc(value = "Bukkit only: the resource pack for players without the Adapt client mod.", impact = "Fabric, Forge and NeoForge servers require the client mod, so they neither write nor read this section.")
  private Pack pack = new Pack();
  private Client client = new Client();
  private Addons addons = new Addons();
  private Armor armor = new Armor();
  private Map<String, List<String>> adaptationUsageConflicts = defaultAdaptationUsageConflicts();
  private Map<String, Map<String, Boolean>> protectionOverrides = Map.of(
      "adaptation-name", Map.of(
          "WorldGuard", true
      )
  );

  @Setter
  private boolean verbose = false;

  public int getIntegrationSnapshotMaxMetrics() {
    return Math.max(1, Math.min(65_536, integrationSnapshotMaxMetrics));
  }

  public static AdaptConfig get() {
    AdaptConfig current = config;
    if (current != null) {
      return current;
    }

    synchronized (CONFIG_LOCK) {
      try {
        if (config == null) {
          installSnapshot(loadConfig(new AdaptConfig(), true));
        }
      } catch (Throwable e) {
        AdaptEnvironment.error(e);
        config = new AdaptConfig();
        config.fallback = true;
      }

      return config;
    }
  }

  public static boolean reload() {
    boolean reloaded;
    boolean reconcilePreferences = false;
    synchronized (CONFIG_LOCK) {
      try {
        AdaptConfig previous = config;
        AdaptConfig loaded = loadConfig(previous == null ? new AdaptConfig() : previous, false);
        reconcilePreferences = installSnapshot(loaded);
        reloaded = true;
      } catch (Throwable e) {
        reloaded = false;
      }
    }
    if (reloaded) {
      reloaded(reconcilePreferences);
    }
    return reloaded;
  }

  public static boolean resetToDefaults() {
    synchronized (CONFIG_LOCK) {
      try {
        ConfigFileSupport.writeDefaults(
            AdaptEnvironment.dataFile("adapt.toml"),
            new AdaptConfig(),
            "core-config",
            AdaptConfig::normalize
        );
      } catch (Throwable e) {
        AdaptEnvironment.warn("Failed to write default config adapt.toml: " + e.getMessage());
        return false;
      }
    }
    return reload();
  }

  private static void reloaded(boolean playerSettingsChanged) {
    MaterialValue.invalidateCache();
    if (playerSettingsChanged) {
      PlayerPreferences.reconcileOnline();
    }
    AdaptEnvironment.configBinding().reloaded();
  }

  public static boolean reloadSnapshot(String raw, File sourceFile) {
    boolean reloaded;
    boolean reconcilePreferences = false;
    synchronized (CONFIG_LOCK) {
      try {
        AdaptConfig loaded = ConfigFileSupport.parseSnapshot(
            raw,
            sourceFile,
            AdaptConfig.class,
            "core-config",
            AdaptConfig::normalize
        );
        reconcilePreferences = installSnapshot(loaded);
        reloaded = true;
      } catch (Throwable error) {
        AdaptEnvironment.error(error);
        reloaded = false;
      }
    }
    if (reloaded) {
      reloaded(reconcilePreferences);
    }
    return reloaded;
  }

  /**
   * Writes {@code locale} into what adapt.toml holds now, not into the live config, so an edit on disk that the watcher
   * has not applied yet survives, then installs the written config as the live one; returns the written content. A
   * missing file starts from the live config; an unreadable one is left alone.
   */
  public static String selectLanguage(String locale) throws IOException {
    File file = AdaptEnvironment.dataFile("adapt.toml");
    String raw;
    boolean reconcilePreferences;
    synchronized (CONFIG_LOCK) {
      String current = file.exists() ? IO.readAll(file) : TomlCodec.toToml(get(), "core-config");
      AdaptConfig candidate = ConfigFileSupport.parseSnapshot(current, file, AdaptConfig.class, "core-config", null);
      candidate.language = locale;
      raw = TomlCodec.toToml(candidate, "core-config");
      AtomicFileIO.writeString(file.toPath(), raw);
      candidate.normalize();
      reconcilePreferences = installSnapshot(candidate);
    }
    reloaded(reconcilePreferences);
    return raw;
  }

  static AdaptConfig preserveRestartBoundSettings(AdaptConfig previous, AdaptConfig loaded) {
    if (previous == null || loaded == null) {
      return loaded;
    }
    loaded.sql = previous.sql;
    loaded.redis = previous.redis;
    loaded.metrics = previous.metrics;
    return loaded;
  }

  private static boolean installSnapshot(AdaptConfig loaded) {
    AdaptConfig previous = config;
    boolean settingsChanged = previous != null
        && previous.appliedPlayerSettingsEnabled != loaded.playerSettingsEnabled;
    loaded.appliedPlayerSettingsEnabled = loaded.playerSettingsEnabled;
    config = preserveRestartBoundSettings(previous, loaded);
    return settingsChanged;
  }

  public boolean isGrowthBlacklisted(String blockName) {
    return blockName != null && blacklistedGrowableBlocks.contains(blockName);
  }

  public boolean isGrowthBlacklisted(Id block) {
    return block != null && isGrowthBlacklisted(block.isMinecraft() ? block.legacyName() : block.toString());
  }

  public boolean isWorldBlacklisted(String worldId) {
    return worldId != null && blacklistedWorlds.contains(worldId);
  }

  static AdaptConfig loadConfig(AdaptConfig fallback, boolean overwriteOnFailure) throws IOException {
    File canonicalFile = AdaptEnvironment.dataFile("adapt.toml");
    boolean existed = canonicalFile.exists();
    AdaptConfig loaded = ConfigFileSupport.load(
        canonicalFile,
        AdaptConfig.class,
        fallback,
        overwriteOnFailure,
        "core-config",
        "Created missing config [adapt.toml] from defaults.",
        AdaptConfig::normalize,
        false,
        (String raw, File source) -> SqlSettings.migrateLegacyKeys(raw, AdaptEnvironment.storageDirectory())
    );
    loaded.fallback = existed && loaded == fallback;
    return loaded;
  }

  static double normalizeVolume(double volume, double fallback) {
    if (!Double.isFinite(volume)) {
      return fallback;
    }
    return Math.max(0D, Math.min(1D, volume));
  }

  static double normalizeNonNegativeFinite(double value, double fallback) {
    return Double.isFinite(value) ? Math.max(0D, value) : fallback;
  }

  static long normalizePopupDuration(long durationMillis) {
    return Math.max(MINIMUM_POPUP_DURATION_MILLIS, Math.min(MAXIMUM_POPUP_DURATION_MILLIS, durationMillis));
  }

  static String activatorBlock(String configuredBlock, Function<String, String> blockNames) {
    String block = configuredBlock == null ? null : blockNames.apply(configuredBlock.trim());
    return block == null || AIR_BLOCKS.contains(block) ? DEFAULT_ACTIVATOR_BLOCK : block;
  }

  static Set<String> growthBlacklist(List<String> names, Function<String, String> blockNames, Consumer<String> warn) {
    if (names == null || names.isEmpty()) {
      return Set.of();
    }
    Set<String> blocks = new LinkedHashSet<>();
    List<String> unknown = new ArrayList<>();
    for (String name : names) {
      String block = name == null ? null : blockNames.apply(name.trim());
      if (block == null) {
        unknown.add(String.valueOf(name));
        continue;
      }
      blocks.add(block);
    }
    if (!unknown.isEmpty()) {
      warn.accept("Ignoring blacklistedGrowables entries in adapt.toml that are not blocks: " + String.join(", ", unknown));
    }
    return Collections.unmodifiableSet(blocks);
  }

  void normalize() {
    integrationSnapshotMaxMetrics = getIntegrationSnapshotMaxMetrics();
    adaptActivatorBlock = activatorBlock(adaptActivatorBlock, AdaptEnvironment.configBinding()::blockName);
    experienceMaxLevel = Math.max(1, experienceMaxLevel);
    playerXpPerSkillLevelUpBase = normalizeNonNegativeFinite(playerXpPerSkillLevelUpBase, 489D);
    playerXpPerSkillLevelUpLevelMultiplier = normalizeNonNegativeFinite(playerXpPerSkillLevelUpLevelMultiplier, 44D);
    maxPowerScale = normalizeNonNegativeFinite(maxPowerScale, 1.6D);
    xpCurve = xpCurve == null ? Curves.ADAPT_BALANCED : xpCurve;
    levelMilestoneSoundVolume = normalizeVolume(levelMilestoneSoundVolume, 0.175D);
    actionbarXpDurationMillis = normalizePopupDuration(actionbarXpDurationMillis);
    actionbarLevelDurationMillis = normalizePopupDuration(actionbarLevelDurationMillis);
    xpEarningLimits = xpEarningLimits == null ? new XpEarningLimits() : xpEarningLimits;
    xpEarningLimits.normalize();
    mutations = mutations == null ? new Mutations() : mutations;
    mutations.normalize();
    masterwork = masterwork == null ? new Masterwork() : masterwork;
    masterwork.normalize();
    pack = ClientUiService.modded() ? null : pack == null ? new Pack() : pack;
    if (pack != null) {
      pack.normalize();
    }
    client = client == null ? new Client() : client;
    client.normalize();
    effects = effects == null ? new Effects() : effects;
    effects.aestheticPreference = AestheticEffects.normalize(effects.aestheticPreference);
    gui = gui == null ? new Gui() : gui;
    gui.darkModePreference = DarkMode.normalize(gui.darkModePreference);
    blacklistedGrowables = blacklistedGrowables == null ? List.of() : blacklistedGrowables;
    blacklistedGrowableBlocks = growthBlacklist(blacklistedGrowables, AdaptEnvironment.configBinding()::blockName, AdaptEnvironment::warn);
  }

  /** Platform rules the config needs while normalizing and after a reload. */
  public interface Binding {
    /** Canonical block name for a configured name, or null when it is unknown or not a block. */
    String blockName(String configured);

    void reloaded();
  }

  /**
   * The id string a config entry names. Entries name skills and adaptations by id, and a bare one is in the
   * {@code adapt} namespace, so {@code swords} and {@code adapt:swords} name the same skill. Anything that is not an id
   * is kept, lower-cased.
   */
  public static String contentKey(String entry) {
    String trimmed = entry.trim().toLowerCase(Locale.ROOT);
    Id id = Id.tryParseAdapt(trimmed);
    return id == null ? trimmed : id.toString();
  }

  /** The value {@code entries} gives the skill or adaptation {@code key}, matching entries by {@link #contentKey}. */
  public static <V> V contentEntry(Map<String, V> entries, String key) {
    if (entries == null || entries.isEmpty() || key == null) {
      return null;
    }
    V direct = entries.get(key);
    if (direct != null) {
      return direct;
    }
    for (Map.Entry<String, V> entry : entries.entrySet()) {
      if (entry.getKey() != null && contentKey(entry.getKey()).equals(key)) {
        return entry.getValue();
      }
    }
    return null;
  }

  private static Map<String, List<String>> defaultAdaptationUsageConflicts() {
    return new HashMap<>();
  }

  @Getter
  public static class Mutations {
    @ConfigDoc(value = "Skill level both parents need before they can be merged into a mutation.", impact = "Higher values make mutations a later goal.")
    private int requiredSkillLevel = 15;
    @ConfigDoc(value = "Most mutations one player may hold; 0 for no limit.", impact = "A skill is still in one mutation only, so 24 skills allow at most 12.")
    private int maxMutations = 0;
    @ConfigDoc(value = "Share of the smaller award a mutated skill keeps when one action pays both of its parents.", impact = "0 pays only the larger award; 1 pays both in full.")
    private double sameActionSmallerShare = 0.25;
    @ConfigDoc(value = "Multiplier on the XP rate allowance of a mutated skill compared with a single skill.", impact = "Higher values let a mutated skill earn faster before the rate limit applies.")
    private double rateAllowanceMultiplier = 1.5;
    @ConfigDoc(value = "Most skill XP one upgrade pays a player each minute.", impact = "Lower values limit how fast repeating an upgrade levels a skill.")
    private double upgradeXpPerMinute = 600D;
    @ConfigDoc(value = "Multiplier on an upgrade's effect when it spends the partner skill's Fuel as an overcharge.", impact = "Higher values make paying the Fuel worth more; 1 turns overcharges into a cost with no gain.")
    private double overchargeStrength = 1.5D;
    @ConfigDoc(value = "Most blocks all build batches together place, break or undo in one server tick.", impact = "Lower values spread large fills over more ticks and keep the server smoother.")
    private int buildBlocksPerTick = 64;
    @ConfigDoc(value = "Mutations this server refuses: a skill id such as \"swords\" refuses every mutation with that skill, two ids joined by + such as \"swords+stealth\" refuse that pair in either order.", impact = "Refused partners show greyed out in the partner picker. Mutations players already hold are kept. Applies on config reload.")
    private List<String> deniedMutations = List.of();

    /** Whether {@link #deniedMutations} refuses merging the two skills, in either order. */
    public boolean denies(Id lead, Id partner) {
      for (String entry : deniedMutations) {
        String[] sides = entry.split("\\+", -1);
        if (sides.length == 1 && denied(sides[0], lead, partner)) {
          return true;
        }
        if (sides.length == 2 && ((denied(sides[0], lead) && denied(sides[1], partner))
            || (denied(sides[0], partner) && denied(sides[1], lead)))) {
          return true;
        }
      }
      return false;
    }

    private static boolean denied(String side, Id... skills) {
      String key = contentKey(side);
      for (Id skill : skills) {
        if (key.equals(skill.toString())) {
          return true;
        }
      }
      return false;
    }

    /** Whether a player holding {@code held} mutations may make another. */
    public boolean allowsAnother(int held) {
      return maxMutations <= 0 || held < maxMutations;
    }

    private void normalize() {
      requiredSkillLevel = Math.max(1, requiredSkillLevel);
      maxMutations = Math.max(0, maxMutations);
      sameActionSmallerShare = Double.isFinite(sameActionSmallerShare)
          ? Math.max(0D, Math.min(1D, sameActionSmallerShare)) : 0.25D;
      rateAllowanceMultiplier = Double.isFinite(rateAllowanceMultiplier) && rateAllowanceMultiplier > 0D
          ? rateAllowanceMultiplier : 1.5D;
      upgradeXpPerMinute = Double.isFinite(upgradeXpPerMinute) ? Math.max(0D, upgradeXpPerMinute) : 600D;
      overchargeStrength = Double.isFinite(overchargeStrength) ? Math.max(1D, Math.min(4D, overchargeStrength)) : 1.5D;
      buildBlocksPerTick = Math.max(1, Math.min(4096, buildBlocksPerTick));
      deniedMutations = deniedMutations(deniedMutations);
    }

    /** The entries that name one skill or two different skills, as {@link #contentKey}s; warns about the rest. */
    private static List<String> deniedMutations(List<String> entries) {
      if (entries == null) {
        return List.of();
      }
      List<String> kept = new ArrayList<>();
      List<String> invalid = new ArrayList<>();
      for (String entry : entries) {
        String[] sides = entry == null ? new String[0] : entry.split("\\+", -1);
        List<String> keys = new ArrayList<>();
        for (String side : sides) {
          String key = contentKey(side);
          if (Id.tryParse(key) != null) {
            keys.add(key);
          }
        }
        if (keys.size() != sides.length || keys.isEmpty() || keys.size() > 2
            || (keys.size() == 2 && keys.get(0).equals(keys.get(1)))) {
          invalid.add(String.valueOf(entry));
          continue;
        }
        kept.add(String.join("+", keys));
      }
      if (!invalid.isEmpty()) {
        AdaptEnvironment.warn("Ignoring mutations.deniedMutations entries in adapt.toml that are not a skill id or two"
            + " joined by +: " + String.join(", ", invalid));
      }
      return List.copyOf(kept);
    }
  }

  @Getter
  public static class Masterwork {
    @ConfigDoc(value = "Levels every learned adaptation of a masterworked skill acts above its learned level, at no knowledge or power cost; 0 turns the bonus off.", impact = "Adaptations that would make more items, XP or durability stop at their max level; the others act past it. Skills reach masterwork at mutations.requiredSkillLevel.")
    private int bonusLevels = 1;
    @ConfigDoc(value = "Who is told in chat when a player masterworks a skill: OFF, NEARBY (players within announceRadius blocks) or SERVER (everyone online).", impact = "The player who masterworked always sees the title and the ceremony; this only adds the chat line for others. /adapt masterwork preview never announces.")
    private Announce announce = Announce.NEARBY;
    @ConfigDoc(value = "Blocks from the player within which NEARBY announces a masterwork.", impact = "Clamped to 8 through 256. Players in other worlds are never told under NEARBY.")
    private int announceRadius = 48;
    @ConfigDoc(value = "Knowledge of the skill one Mastery of a masterworked skill costs.", impact = "A bought Mastery holds its learned adaptations in one power slot and turns on its joint effect. Undoing the masterwork returns what was paid.")
    private int masteryCost = 20;
    @ConfigDoc(value = "Knowledge of the skill the capstone of a masterworked skill costs.", impact = "The capstone upgrades the skill's masterwork perk and needs every Mastery of the skill first.")
    private int capstoneCost = 30;

    private void normalize() {
      bonusLevels = Math.max(0, Math.min(10, bonusLevels));
      masteryCost = Math.max(0, masteryCost);
      capstoneCost = Math.max(0, capstoneCost);
      announce = announce == null ? Announce.NEARBY : announce;
      announceRadius = Math.max(8, Math.min(256, announceRadius));
    }

    public enum Announce {
      OFF,
      NEARBY,
      SERVER
    }
  }

  @Getter
  public static class AbilityApi {
    private boolean enabled = true;
    private String usePolicyFailureMode = "deny";
    private String costProviderFailureMode = "allow";
    private int providerFaultLimit = 5;
    private int slowProviderMillis = 2;
    private int denyMessageThrottleMillis = 2000;
  }

  @Getter
  public static class LearningEconomy {
    @ConfigDoc(value = "Charges Vault currency when players learn Adaptations.", impact = "Vault and an economy provider are optional; without them, normal Knowledge-only learning remains active.")
    private boolean enabled = false;
    @ConfigDoc(value = "Vault currency charged for each point of Knowledge spent.", impact = "The final price is the Adaptation's Knowledge cost multiplied by this value.")
    private double moneyPerKnowledge = 1D;
    @ConfigDoc(value = "Percentage of the paid Vault cost returned when an Adaptation is unlearned.", impact = "Use 0 to disable money refunds or values up to 100 for partial or full refunds.")
    private double refundPercent = 100D;
  }

  @Getter
  public static class PermissionXpMultipliers {
    @ConfigDoc(value = "Grants passive XP multipliers to players holding configured permission nodes.", impact = "While disabled the node table is ignored and no permissions are registered.")
    private boolean enabled = false;
    @ConfigDoc(value = "Permission node to XP multiplier, for example \"adapt.xpmultiplier.vip\" = 1.5.", impact = "With stack off only the highest node a player holds is multiplied into the boost total; with stack on every held node is multiplied together. Values at or below zero are ignored.")
    private Map<String, Double> multipliers = new LinkedHashMap<>();
    @ConfigDoc(value = "Multiplies every held permission multiplier together instead of using only the highest.", impact = "False resolves to the single highest matched node; true returns the product of all matched nodes, so holding 1.5 and 2.0 yields 3.0.")
    private boolean stack = false;
  }

  @Getter
  public static class Pack {
    private static final String DEFAULT_RELEASE_URL = "https://media.volmitsoftware.com/packs/adapt/Adapt.Pack.v{version}.zip";

    @ConfigDoc(value = "Offers players without the Adapt client mod a resource pack that turns Adapt menus into book pages.", impact = "Unless required is on, players who decline or cannot load it keep the chest menus. Fabric, Forge and NeoForge servers for Minecraft 1.20.1 and 1.21.1 never offer it, since those clients cannot load it. Applies on restart.")
    private boolean enabled = true;
    @ConfigDoc(value = "When the pack is offered: join, first-open or off.", impact = "join offers it on every join once the client mod handshake window has passed, first-open when the player first opens an Adapt menu on each join, off only through /adapt pack. A player the pack is required for is offered it at join under every value. Applies on restart.")
    private String offer = "join";
    @ConfigDoc(value = "Offers the pack again on later joins to a player who declined it before.", impact = "Off remembers the declined pack and offers it unasked only once its hash changes or the player runs /adapt pack. Applies on config reload.")
    private boolean reofferAfterDecline = true;
    @ConfigDoc(value = "Tells a player without the pack about it in chat once after joining: how to load it, or how to let their client accept server packs after a decline.", impact = "Players with the Adapt client mod, Bedrock players and players who loaded the pack hear nothing. Applies on config reload.")
    private boolean joinNudge = true;
    @ConfigDoc(value = "Repeats that chat line when a player without the pack opens an Adapt menu, at most every two minutes.", impact = "Applies on config reload.")
    private boolean menuNudge = true;
    @ConfigDoc(value = "Puts a Get the book menus item into the chest menus of players without the pack; clicking it offers the pack again or prints how to accept server packs.", impact = "Applies on config reload.")
    private boolean menuItem = true;
    @ConfigDoc(value = "Names the Adapt client mod next to the pack in the prompt, the chat lines, the menu item and the required-pack message.", impact = "client.modUrl is the link. Applies on config reload.")
    private boolean mentionMod = true;
    @ConfigDoc(value = "Shows the full pack prompt text that describes the book menus.", impact = "Off shows only the short promptKey text. Applies on config reload.")
    private boolean strongPrompt = true;
    @ConfigDoc(value = "Sends the pack as required: the client prompts even with server packs disabled for this server, and declining disconnects the player.", impact = "Players with the Adapt client mod are never sent the pack; players with adapt.pack.optional get it as optional. With nothing to host the pack nobody is required to load it. Applies on config reload for later offers.")
    private boolean required = false;
    @ConfigDoc(value = "Plays vanilla click and page sounds to the player using pack book menus.", impact = "effects.aestheticSounds and the player's aesthetic effects preference also mute them. Applies on config reload.")
    private boolean uiSounds = true;
    @ConfigDoc(value = "Where players using the pack see skill xp, ability cooldowns and statuses: corner, hotbar or off.", impact = "corner draws parchment rows in the top left of the screen through the pack's text shader, as the client mod does; hotbar draws one line of icons and bars above the hotbar, for players whose other packs replace the text shader; off shows them the plain text everyone else sees. Each player can hide or show the widgets for themselves in the settings menu or with /adapt hud widgets; off sets hidden as their default, and showing them then draws the corner. Notices stay above the hotbar. Applies on config reload.")
    private String hud = "corner";
    @ConfigDoc(value = "Milliseconds after joining that Adapt waits for the Adapt client mod before offering the pack.", impact = "Players whose client mod answers in this window are never offered the pack. Clamped to 0-60000. Applies on restart.")
    private long handshakeWindowMillis = 3_000L;
    @ConfigDoc(value = "Serves the pack from a built-in HTTP listener on its own port.", impact = "The port must be reachable by players. While publicUrl is blank and the address the listener hands out is private (LAN or loopback), only players connecting from a private network are offered the pack; set publicUrl or externalUrl for everyone else. Ignored while externalUrl is set; opened only when players are not sent to releaseUrl. Applies on restart.")
    private boolean serve = true;
    @ConfigDoc(value = "Address the pack listener binds.", impact = "0.0.0.0 listens on every interface. Applies on restart.")
    private String bind = "0.0.0.0";
    @ConfigDoc(value = "TCP port of the pack listener.", impact = "0 picks a free port at start. Applies on restart.")
    private int port = 8164;
    @ConfigDoc(value = "Base address players download the served pack from, such as http://play.example.com:8164.", impact = "Blank uses the bind address, or this machine's address when binding 0.0.0.0. When that address is private (LAN or loopback), players connecting from the internet are not offered the pack. Applies on restart.")
    private String publicUrl = "";
    @ConfigDoc(value = "Address of a pack you host yourself; {sha1} is replaced with the pack hash.", impact = "When set, the built-in listener stays closed and players download from this address. Applies on restart.")
    private String externalUrl = "";
    @ConfigDoc(value = "Address of the released Adapt pack; {version} is replaced with the Adapt version.", impact = "Fetched at start, every 12 hours and after a failed player download. Players download from it while externalUrl is blank, the server has only built-in content and the fetched pack holds everything it draws; otherwise the built-in listener serves the pack. Blank turns it off. Applies on restart.")
    private String releaseUrl = DEFAULT_RELEASE_URL;
    @ConfigDoc(value = "Language key of the text shown in the pack prompt.", impact = "Unknown keys fall back to the built-in prompt. Applies on restart.")
    private String promptKey = "adapt.pack.prompt";
    @ConfigDoc(value = "Writes the pack zip and its unzipped files to pack/export for merging into Nexo, ItemsAdder or CraftEngine.", impact = "Rewritten only when the pack's hash differs from the export already there. Applies on restart.")
    private boolean export = true;
    @ConfigDoc(value = "Set when players get the Adapt pack inside another pack, such as one merged into Nexo, ItemsAdder or CraftEngine or set in server.properties.", impact = "Adapt then neither serves nor offers its own pack, but still bakes and exports it; a player gets book menus once their client reports any server pack loaded, until a pack is declined, fails or is discarded. A client that loaded an unrelated pack counts too. Bedrock players keep chest menus. Applies on restart.")
    private boolean merged = false;
    @ConfigDoc(value = "Keeps Adapt's item art and another plugin's on the same vanilla item by sending a second, small pack on top of both.", impact = "Adapt reads the packs ItemsAdder, CraftEngine, Nexo and Oraxen build in their folders and the paths in neighborPacks, looks again every 30 seconds, and serves the small pack from the built-in listener, so serve must be on and externalUrl blank. Off, the pack loaded last wins on a shared item. Not used while merged is on. Applies on restart.")
    private boolean itemBridge = true;
    @ConfigDoc(value = "Other resource packs to keep item art next to: paths of pack zips or unzipped pack folders.", impact = "Read like the packs found in plugin folders. Applies on restart.")
    private List<String> neighborPacks = List.of();
    @ConfigDoc(value = "Threads that bake the pack at start and after asset changes; 0 uses half the cores, at most four.", impact = "More threads bake faster and need more memory. Clamped to 0-16. Applies on restart.")
    private int bakeThreads = 0;

    public int bakeThreadCount() {
      return bakeThreads > 0 ? bakeThreads : Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
    }

    public HudPlacement hudPlacement() {
      HudPlacement placement = HudPlacement.of(hud);
      return placement == null ? HudPlacement.CORNER : placement;
    }

    public PackOffers.Policy offerPolicy() {
      return switch (offer) {
        case "first-open" -> PackOffers.Policy.FIRST_OPEN;
        case "off" -> PackOffers.Policy.OFF;
        default -> PackOffers.Policy.JOIN;
      };
    }

    private void normalize() {
      offer = offer == null ? "join" : offer.trim().toLowerCase(Locale.ROOT);
      if (!offer.equals("join") && !offer.equals("first-open") && !offer.equals("off")) {
        AdaptEnvironment.warn("Unknown pack.offer \"" + offer + "\" in adapt.toml; using join.");
        offer = "join";
      }
      HudPlacement placement = HudPlacement.of(hud);
      if (placement == null) {
        AdaptEnvironment.warn("Unknown pack.hud \"" + hud + "\" in adapt.toml; using corner.");
        placement = HudPlacement.CORNER;
      }
      hud = placement.key();
      handshakeWindowMillis = Math.max(0L, Math.min(60_000L, handshakeWindowMillis));
      bind = bind == null || bind.isBlank() ? "0.0.0.0" : bind.trim();
      port = port < 0 || port > 65_535 ? 8164 : port;
      publicUrl = publicUrl == null ? "" : publicUrl.trim();
      externalUrl = externalUrl == null ? "" : externalUrl.trim();
      releaseUrl = releaseUrl == null ? "" : releaseUrl.trim();
      // Follow the official mirror on upgrades without overriding a private host or an explicit opt-out.
      if (releaseUrl.equals("https://github.com/VolmitSoftware/Adapt/releases/download/ResourcePack/Adapt.Pack.zip")
          || releaseUrl.equals("https://packs.volmitsoftware.com/adapt/Adapt.Pack.v{version}.zip")
          || releaseUrl.equals("https://media.volmitsoftware.com/packs/adapt/Adapt.Pack.v3.0.0.zip")) {
        releaseUrl = DEFAULT_RELEASE_URL;
      }
      promptKey = promptKey == null || promptKey.isBlank() ? "adapt.pack.prompt" : promptKey.trim();
      bakeThreads = Math.max(0, Math.min(16, bakeThreads));
    }
  }

  @Getter
  public static class Client {
    @ConfigDoc(value = "Download page of the Adapt client mod.", impact = "Fabric, Forge and NeoForge servers put it in the message that disconnects a player without the matching mod; Bukkit links it from the pack chat lines. Blank names the mod without a link. Applies on config reload.")
    private String modUrl = "https://github.com/VolmitSoftware/Adapt/releases";

    private void normalize() {
      modUrl = modUrl == null ? "" : modUrl.trim();
    }
  }

  @Getter
  public static class Protector {
    private boolean worldguard = true;
    private boolean griefdefender = true;
    private boolean factionsClaim = false;
    private boolean residence = true;
    private boolean chestProtect = true;
    private boolean griefprevention = true;
    private boolean lockettePro = true;
  }

  @Getter
  public static class SqlSettings {
    @ConfigDoc(value = "Player data store: SQLITE, JSON or MYSQL.", impact = "SQLITE keeps every profile in the file named by sql.file. JSON writes players/<uuid>.json. MYSQL uses the server settings below. Changing it converts every profile into the new store at the next start and archives the old one under archive/; a MySQL source is left in place. Converting into MYSQL only adds players the schema does not have yet; an existing MySQL profile is never replaced. If conversion fails Adapt does not start.")
    private Mode mode = Mode.SQLITE;
    @ConfigDoc(value = "SQLite database file, relative to the Adapt data folder unless absolute.", impact = "Only read while sql.mode is SQLITE or while converting from or to it. Missing folders are created.")
    private String file = "adapt.db";
    @ConfigDoc(value = "SQLite journal mode: WAL, DELETE or TRUNCATE.", impact = "WAL keeps adapt.db-wal and adapt.db-shm beside the database and needs a local disk. DELETE and TRUNCATE use a rollback journal and work on network and container file systems. Every mode syncs each commit to disk.")
    private JournalMode journalMode = JournalMode.WAL;
    @ConfigDoc(value = "Hostname or address of the SQL server.", impact = "Used to build the jdbc:mysql url; only read while sql.mode is MYSQL or while converting from or to it.")
    private String host = "localhost";
    @ConfigDoc(value = "TCP port the SQL server listens on.", impact = "Must match the server; 3306 is the MySQL default.")
    private int port = 3306;
    @ConfigDoc(value = "Schema for player profiles, ownership fences, and advancement tables.", impact = "The schema must already exist; Adapt creates tables but never the database.")
    private String database = "adapt";
    @ConfigDoc(value = "SQL account Adapt authenticates with.", impact = "The account needs SELECT, INSERT, UPDATE, DELETE, CREATE TABLE, and REFERENCES on the configured database.")
    private String username = "user";
    @ConfigDoc(value = "Password for the SQL account.", impact = "Sent in plain text unless the SQL server enforces TLS.")
    private String password = "password";
    @ConfigDoc(value = "Connection pool size requested by the advancement database backend.", impact = "Only the advancement backend uses it; higher values allow more concurrent advancement queries at the cost of open server connections.")
    private int poolSize = 10;
    @ConfigDoc(value = "Milliseconds allowed for the jdbc connect handshake.", impact = "Clamped to 1000-5000; the socket timeout is twice the result but also capped at 5000 so bounded persistence retries finish before shutdown recovery.")
    private long connectionTimeout = 5000;
    @ConfigDoc(value = "Seconds passed to Connection.isValid when probing the SQL link.", impact = "Startup and reconnect validation clamp this to 1-5 seconds, and successful probes are reused for five seconds.")
    private int secondsCheckverify = 30;

    public Mode getMode() {
      return mode == null ? Mode.SQLITE : mode;
    }

    /** True unless profiles are kept as json files. */
    public boolean usesDatabase() {
      return getMode() != Mode.JSON;
    }

    public String getFile() {
      return file == null || file.isBlank() ? "adapt.db" : file.trim();
    }

    public JournalMode getJournalMode() {
      return journalMode == null ? JournalMode.WAL : journalMode;
    }

    /**
     * Rewrites the old sql.enabled and sql.type keys as sql.mode. A config that kept player data in json files moves
     * to SQLITE; a database user keeps their database. The old store is recorded as the store marker in
     * {@code storage} before the rewritten config can reach the disk, so an interrupted first start cannot lose it.
     */
    static String migrateLegacyKeys(String raw, Path storage) {
      if (raw == null || !raw.contains("enabled") && !raw.contains("type")) {
        return raw;
      }
      Mode previous;
      String migrated;
      try {
        JsonElement root = TomlCodec.toJsonElement(raw);
        if (!root.isJsonObject() || !root.getAsJsonObject().has("sql")
            || !root.getAsJsonObject().get("sql").isJsonObject()) {
          return raw;
        }
        JsonObject sql = root.getAsJsonObject().getAsJsonObject("sql");
        if (!sql.has("enabled") && !sql.has("type")) {
          return raw;
        }
        boolean enabled = sql.has("enabled") && sql.get("enabled").isJsonPrimitive() && sql.get("enabled").getAsBoolean();
        boolean sqlite = sql.has("type") && sql.get("type").isJsonPrimitive()
            && "SQLITE".equalsIgnoreCase(sql.get("type").getAsString());
        previous = !enabled ? Mode.JSON : sqlite ? Mode.SQLITE : Mode.MYSQL;
        sql.remove("enabled");
        sql.remove("type");
        sql.addProperty("mode", (previous == Mode.MYSQL ? Mode.MYSQL : Mode.SQLITE).name());
        if (sql.has("file") && sql.get("file").isJsonPrimitive()) {
          String file = sql.get("file").getAsString().trim();
          if (file.startsWith("data/") || file.startsWith("data\\")) {
            sql.addProperty("file", file.substring("data/".length()));
          }
        }
        migrated = TomlCodec.toToml(root);
      } catch (IOException | RuntimeException unreadable) {
        return raw;
      }
      if (storage != null) {
        try {
          StorageMigration.recordStore(storage, previous);
        } catch (IOException failure) {
          throw new UncheckedIOException("Could not record the previous player data store in " + storage, failure);
        }
      }
      return migrated;
    }

    public enum Mode {
      SQLITE,
      JSON,
      MYSQL
    }

    public enum JournalMode {
      WAL,
      DELETE,
      TRUNCATE
    }
  }

  @Getter
  public static class Gui {
    @ConfigDoc(value = "Row count for the main skills GUI.", impact = "0 auto-sizes the window to the page contents; 1-6 forces that many rows and pages anything that does not fit.")
    private int skillsGuiRows = 0;
    @ConfigDoc(value = "Skill registry name to Bukkit Material name used as that skill's icon.", impact = "Overrides the built-in icon; models.toml entries still win while customModels is enabled, and unknown material names fall back to the built-in icon.")
    private Map<String, String> skillIcons = new KMap<>();
    @ConfigDoc(value = "Adaptation registry name to Bukkit Material name used as that adaptation's icon.", impact = "Overrides the built-in icon; models.toml entries still win while customModels is enabled, and unknown material names fall back to the built-in icon.")
    private Map<String, String> adaptationIcons = new KMap<>();
    @ConfigDoc(value = "Skill registry names in the order they should appear in the skills GUI.", impact = "Listed skills are placed first in this order; every other skill follows in the normal alphabetical order and unknown names are ignored.")
    private List<String> skillOrder = new KList<>();
    @ConfigDoc(value = "Skill registry name to the ordered adaptation registry names for that skill.", impact = "Listed adaptations are placed first in this order; every other adaptation follows in the normal alphabetical order and unknown names are ignored.")
    private Map<String, List<String>> adaptationOrder = new KMap<>();
    @ConfigDoc(value = "Shows skills a player has not started, and the seats of skills merged into a mutation, greyed out on the skills page.", impact = "False hides them on the native client page and in the skills GUI, and the remaining skills close up in the same order.")
    private boolean showInactiveSkills = true;
    @ConfigDoc(value = "Default and permitted choices of the player's dark mode preference: LIGHT or DARK.", impact = "DARK draws the book on dark paper in the client mod's screens and HUD and in the resource pack's pages and corner HUD. Chest menus keep the client's look. playerEditable false holds every player at defaultValue.")
    private PreferencePolicy darkModePreference = DarkMode.SETTING.defaultPolicy();
  }

  @Getter
  public static class ValueConfig {
    private double baseValue = 1;
    private Map<String, Double> valueMultipliers = defaultValueMultipliersOverrides();

    private Map<String, Double> defaultValueMultipliersOverrides() {
      Map<String, Double> f = new HashMap<>();
      f.put("BLAZE_ROD", 50D);
      f.put("ENDER_PEARL", 75D);
      f.put("GHAST_TEAR", 100D);
      f.put("LEATHER", 1.5D);
      f.put("BEEF", 1.125D);
      f.put("PORKCHOP", 1.125D);
      f.put("EGG", 1.335D);
      f.put("CHICKEN", 1.13D);
      f.put("MUTTON", 1.125D);
      f.put("WHEAT", 1.25D);
      f.put("BEETROOT", 1.25D);
      f.put("CARROT", 1.25D);
      f.put("FLINT", 1.35D);
      f.put("IRON_ORE", 1.75D);
      f.put("DIAMOND_ORE", 5D);
      f.put("GOLD_ORE", 4D);
      f.put("LAPIS_ORE", 3.5D);
      f.put("COAL_ORE", 1.35D);
      f.put("REDSTONE_ORE", 4.5D);
      f.put("NETHER_GOLD_ORE", 4.5D);
      f.put("NETHER_QUARTZ_ORE", 1.11D);
      return f;
    }
  }

  @Getter
  public static class FarmPrevention {
    private boolean enabled = true;
    private boolean perActivityTracking = true;
    private long skillRecoveryMillis = 180000;
    private long activityRecoveryMillis = 300000;
    private long activityStateTtlMillis = 1800000;
    private double skillBasePressure = 0.01;
    private double skillXpPressure = 0.0002;
    private double skillDecayCurve = 14.0;
    private double skillFloorMultiplier = 0.08;
    private double activityBasePressure = 0.01;
    private double activityXpPressure = 0.0003;
    private double activityDecayCurve = 9.0;
    private double activityFloorMultiplier = 0.12;
  }

  @Getter
  public static class XpIntegrity {
    private boolean provenanceEnabled = true;
    private long placedBlockTtlMillis = 86400000;
    private long replaceDenyTtlMillis = 900000;
    private boolean bonemealTrackingEnabled = true;
    private long bonemealTtlMillis = 600000;
    private double bonemealHarvestMultiplier = 0.5;
    private boolean noveltyEnabled = true;
    private int spatialCellShift = 2;
    private int spatialCellCap = 256;
    private long spatialCellTtlMillis = 900000;
    private double spatialRepeatDecay = 0.3;
    private double spatialFloorMultiplier = 0.25;
    private int entropyWindow = 48;
    private double entropyFloorMultiplier = 0.7;
    private boolean adjacencyBonusEnabled = true;
    private double adjacencyBonusMax = 0.25;
    private double adjacencyBonusPerStreak = 0.05;
    private boolean stillnessEnabled = true;
    private long stillnessWindowMillis = 60000;
    private int stillnessMinEvents = 20;
    private double stillnessEpsilon = 0.75;
    private double stillnessFloorMultiplier = 0.25;
    private long fieldCycleMillis = 240000;
    private double fieldCycleFloorMultiplier = 0.15;
    private boolean pooledPayoutEnabled = true;
    private long pooledWindowMillis = 30000;
    private long pooledIdleFlushMillis = 8000;
    private boolean inspiredPopupEnabled = false;
    private long inspiredCooldownMillis = 300000;
  }

  @Getter
  public static class XpEarningLimits {
    private boolean enabled = true;
    private double skillBurstXp = 10000D;
    private double skillXpPerMinute = 6000D;
    private double playerBurstXp = 20000D;
    private double playerXpPerMinute = 12000D;
    private double absoluteBurstXp = 80000D;
    private double absoluteXpPerMinute = 48000D;
    private double maximumAllowanceBoost = 4D;

    private void normalize() {
      skillBurstXp = positive(skillBurstXp, 10000D);
      skillXpPerMinute = positive(skillXpPerMinute, 6000D);
      playerBurstXp = positive(playerBurstXp, 20000D);
      playerXpPerMinute = positive(playerXpPerMinute, 12000D);
      absoluteBurstXp = positive(absoluteBurstXp, 80000D);
      absoluteXpPerMinute = positive(absoluteXpPerMinute, 48000D);
      maximumAllowanceBoost = Math.max(1D, Math.min(100D, positive(maximumAllowanceBoost, 4D)));
    }

    private static double positive(double value, double fallback) {
      return Double.isFinite(value) && value > 0D ? value : fallback;
    }
  }

  @Getter
  public static class Effects {
    @ConfigDoc(value = "How skill and adaptation effects are drawn: FULL, SIMPLE or PER_PLAYER.", impact = "FULL draws every effect as designed: client meshes on the modded client and display-entity rigs elsewhere. SIMPLE replaces meshes and rigs with small vanilla particles in the skill's colour, plus the effect's sounds, seen by everyone nearby. PER_PLAYER draws the same particles and plays the sounds for the player who caused the effect only; effects without a causing player show to nobody. Functional effects such as pings, range markers and telegraphs are drawn as in FULL in every mode. Hot-reloadable.")
    private Mode mode = Mode.FULL;
    @ConfigDoc(value = "Draws the aesthetic particles of skills and adaptations: trails, sparkles, auras and celebration bursts.", impact = "False hides them for everyone. Functional particles such as pings, range markers and telegraphs always show. Hot-reloadable.")
    private boolean aestheticParticles = true;
    @ConfigDoc(value = "Plays the aesthetic sounds of skills and adaptations, and menu click sounds.", impact = "False mutes them for everyone. Functional sounds such as warnings and ready cues always play. Hot-reloadable.")
    private boolean aestheticSounds = true;
    @ConfigDoc(value = "Default and permitted choices of the player's aesthetic effects preference.", impact = "With the preference off, the aesthetic particles and sounds of that player's own skills and adaptations, level-ups included, are not sent to anyone. playerEditable false holds every player at defaultValue.")
    private PreferencePolicy aestheticPreference = AestheticEffects.defaultPolicy();
    private Map<String, Boolean> adaptationParticleOverrides = Map.of(
        "adaptation-name", true
    );
    private Map<String, Boolean> skillParticleOverrides = Map.of(
        "skill-name", true
    );

    public Mode getMode() {
      return mode == null ? Mode.FULL : mode;
    }

    public enum Mode {
      FULL,
      SIMPLE,
      PER_PLAYER
    }
  }

  @Getter
  public static class AdaptationXp {
    private boolean usageBaselineEnabled = true;
    private double usageBaselineXp = 0.8;
    private double usageBaselineXpPerLevel = 0.18;
    private long usageBaselineCooldownMillis = 12000;
  }

  @Getter
  public static class Addons {
    @ConfigDoc(value = "Namespaces whose skills and adaptations other addons may not disable at runtime.", impact = "List adapt to keep every built-in skill and adaptation available whatever addons are installed. An addon's attempt to disable listed content is refused and logged. Hot-reloadable for later attempts; vetoes already in force stay until lifted.")
    private List<String> vetoProtectedNamespaces = List.of();

    public boolean allowsVetoOn(String namespace) {
      return vetoProtectedNamespaces == null || !vetoProtectedNamespaces.contains(namespace);
    }
  }

  @Getter
  public static class Armor {
    @ConfigDoc(value = "Items that count as armor besides the ones Adapt finds by tag, equipment slot and armor value: item ids such as examplemod:robe_top, or #tags such as #forge:armors/hazmat.", impact = "Listed items count as armor for Corpse Lance, Masterwork, Deconstruction, golem armor slots and Multi-Armor. Glass Cannon goes by the armor points worn items add, so a listed item without armor points leaves it naked. Unknown items and empty tags are logged once. Hot-reloadable.")
    private List<String> extraArmor = List.of();
    @ConfigDoc(value = "Items that never count as armor, by id or #tag, even when a tag or their armor value says so.", impact = "Wins over extraArmor; their armor points are ignored too. Unknown items and empty tags are logged once. Hot-reloadable.")
    private List<String> excludedArmor = List.of();
  }
}
