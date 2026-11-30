package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.engine.skill.SkillHost;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One skill's XP tuning from its config, resolved once per load: the skill multiplier, per-source multipliers and
 * which anti-farming rules it overrides. Lines without a loaded skill config, such as mutation pairs, use
 * {@link #GLOBAL}.
 */
public final class XpTuning {
  private static final String ADAPTATION_PREFIX = "adaptation:";
  private static final XpProtection[] PROTECTIONS = XpProtection.values();
  private static final Map<String, XpTuning> SKILLS = new ConcurrentHashMap<>();

  /** Scales nothing and follows {@code xpProtections} for every rule. */
  public static final XpTuning GLOBAL = new XpTuning("", 1D, Map.of(), inheritAll());

  private final String line;
  private final double multiplier;
  private final Map<String, Double> sources;
  private final Mode[] protections;

  private XpTuning(String line, double multiplier, Map<String, Double> sources, Mode[] protections) {
    this.line = line;
    this.multiplier = multiplier;
    this.sources = sources;
    this.protections = protections;
  }

  /** The tuning of the skill line {@code line}, or {@link #GLOBAL} when its skill has not loaded a config. */
  public static XpTuning of(@Nullable String line) {
    XpTuning tuning = line == null ? null : SKILLS.get(line);
    return tuning == null ? GLOBAL : tuning;
  }

  public static XpTuning of(@Nullable Skill<?> skill) {
    return skill == null ? GLOBAL : of(SkillHost.lineKey(skill));
  }

  /** Resolves {@code config} for the skill line {@code line} and makes it the line's tuning. */
  public static XpTuning apply(String line, SkillConfig config) {
    XpTuning tuning = resolve(line, config);
    SKILLS.put(line, tuning);
    return tuning;
  }

  /** Drops {@code tuning} as the line's tuning, unless a newer load already replaced it. */
  public static void forget(String line, XpTuning tuning) {
    SKILLS.remove(line, tuning);
  }

  static XpTuning resolve(String line, SkillConfig config) {
    double multiplier = Double.isFinite(config.xpMultiplier) ? Math.max(0D, config.xpMultiplier) : 1D;
    Map<String, Double> sources = new HashMap<>();
    if (config.xpSources != null) {
      for (Map.Entry<String, Double> entry : config.xpSources.entrySet()) {
        Double value = entry.getValue();
        if (entry.getKey() != null && !entry.getKey().isBlank() && value != null && Double.isFinite(value)) {
          sources.put(entry.getKey().trim().toLowerCase(Locale.ROOT), Math.max(0D, value));
        }
      }
    }
    SkillConfig.XpProtections overrides = config.xpProtections == null
        ? new SkillConfig.XpProtections() : config.xpProtections;
    Mode all = Mode.parse(line, "all", overrides.all, Mode.INHERIT);
    Mode[] protections = new Mode[PROTECTIONS.length];
    protections[XpProtection.FRESHNESS.ordinal()] = Mode.parse(line, "freshness", overrides.freshness, all);
    protections[XpProtection.NOVELTY.ordinal()] = Mode.parse(line, "novelty", overrides.novelty, all);
    protections[XpProtection.EARNING_LIMITS.ordinal()] = Mode.parse(line, "earningLimits", overrides.earningLimits, all);
    protections[XpProtection.PLACED_BLOCKS.ordinal()] = Mode.parse(line, "placedBlocks", overrides.placedBlocks, all);
    protections[XpProtection.REPEAT_BLOCKS.ordinal()] = Mode.parse(line, "repeatBlocks", overrides.repeatBlocks, all);
    protections[XpProtection.SPAWNED_MOBS.ordinal()] = Mode.parse(line, "spawnedMobs", overrides.spawnedMobs, all);
    protections[XpProtection.COMBAT_BUDGET.ordinal()] = Mode.parse(line, "combatBudget", overrides.combatBudget, all);
    protections[XpProtection.ITEM_TRANSFER.ordinal()] = Mode.parse(line, "itemTransfer", overrides.itemTransfer, all);
    protections[XpProtection.UPGRADE_XP_CAP.ordinal()] = Mode.parse(line, "upgradeXpCap", overrides.upgradeXpCap, all);
    return new XpTuning(line, multiplier, Map.copyOf(sources), protections);
  }

  /** Whether {@code protection} applies to this skill: its own on or off, else {@code xpProtections}. */
  public boolean protects(XpProtection protection) {
    Mode mode = protections[protection.ordinal()];
    return mode == Mode.INHERIT ? AdaptConfig.get().isXpProtections() : mode == Mode.ON;
  }

  /** The factor for a gameplay award from {@code source}: the skill multiplier times the source's own. */
  public double scale(String source) {
    if (sources.isEmpty()) {
      return multiplier;
    }
    Double factor = sources.get(sourceName(source));
    return factor == null ? multiplier : multiplier * factor;
  }

  /**
   * The name {@code xpSources} knows {@code source} by: the key of one of the skill's own sources
   * ({@code adapt:pickaxes:mine:stone} is {@code mine}), an adaptation's id path
   * ({@code adaptation:adapt:hunter-snare-line:use} is {@code hunter-snare-line}) or {@code general} for unlabelled XP.
   * Any other label is matched whole.
   */
  String sourceName(String source) {
    if (source.startsWith(line) && source.length() > line.length() && source.charAt(line.length()) == ':') {
      return segment(source, line.length() + 1);
    }
    if (source.startsWith(ADAPTATION_PREFIX)) {
      int path = source.indexOf(':', ADAPTATION_PREFIX.length());
      return path < 0 ? source : segment(source, path + 1);
    }
    String unlabelled = "skill:" + line + ":";
    return source.startsWith(unlabelled) ? source.substring(unlabelled.length()) : source;
  }

  private static String segment(String source, int start) {
    int end = source.indexOf(':', start);
    return end < 0 ? source.substring(start) : source.substring(start, end);
  }

  private static Mode[] inheritAll() {
    Mode[] modes = new Mode[PROTECTIONS.length];
    Arrays.fill(modes, Mode.INHERIT);
    return modes;
  }

  private enum Mode {
    INHERIT,
    ON,
    OFF;

    private static Mode parse(String line, String key, @Nullable String raw, Mode inherited) {
      String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
      return switch (value) {
        case "on" -> ON;
        case "off" -> OFF;
        case "inherit", "" -> inherited;
        default -> {
          AdaptLog.warn("Unknown xpProtections." + key + " value '" + raw + "' for " + line
              + "; use inherit, on or off. Using inherit.");
          yield inherited;
        }
      };
    }
  }
}
