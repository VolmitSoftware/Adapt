package art.arcane.adapt.content;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every adaptation, mutation ability and signature that declares a cooldown reports it to the one HUD cooldown
 * tracker, so a native client shows it: a {@code Cooldowns} gate marked with its length, an {@code ItemCooldowns} gate
 * owned by the adaptation, {@code HudStatus.cooldown} or {@code HudStatus.charges}, in the declaring file or a content
 * class it names or that names it. A signature's {@code cooldownMillis(int)} is reported by the mutation engine. The
 * rest are not cooldowns a player waits on, each listed below with its reason.
 */
class CooldownReportingTest {
  private static final Path ROOT = Path.of("src/main/java/art/arcane/adapt/content");
  private static final List<String> SCANNED = List.of("adaptation", "mutation");
  private static final Pattern FIELD = Pattern.compile(
      "(?m)^\\s*(?:(?:public|protected|private|static|final)\\s+)*(?:long|int|double|float)(?:\\[])?\\s+(\\w*[Cc]ooldown\\w*)\\s*[=;]");
  private static final Pattern REPORT = Pattern.compile(
      "\\.mark\\([^;]*,[^;]*\\)\\s*;|markAfterVanillaUse\\(|\\.tryUse\\(|HudStatus\\.(?:cooldown|charges)\\(");
  private static final Pattern ENGINE_METHOD = Pattern.compile("long cooldownMillis\\(int \\w+\\)\\s*\\{");
  private static final Pattern COOLDOWN_WORD = Pattern.compile("\\b(\\w*[Cc]ooldown\\w*)\\b");
  private static final Pattern TYPE_WORD = Pattern.compile("\\b[A-Z]\\w+\\b");
  private static final String ENGINE_FIELD = "cooldownMillisByLevel";
  private static final String DEBOUNCE = "debounce or fx throttle under a second, never waited on";
  private static final String TARGET = "keyed by the target, not the player";
  private static final String MINION = "a golem's or pet's own timer, not the player's ability";
  private static final String OTHER = "a cooldown on another entity's or a vanilla item's use, not this ability";
  private static final String PER_PET = "kept per pet and shown as a marker over that pet, not a player-wide wait";
  private static final Map<String, String> EXEMPT = new LinkedHashMap<>();

  static {
    exempt("adaptation/blocking/BlockingShieldbearersResolve.java#cooldown", OTHER);
    exempt("adaptation/blocking/BlockingShieldbearersResolve.java#minCooldownTicks", OTHER);
    exempt("adaptation/chronos/ChronosAberrantTouch.java#cooldownMillis", DEBOUNCE);
    exempt("adaptation/chronos/ChronosDejaVu.java#fxCooldownMillis", DEBOUNCE);
    exempt("adaptation/chronos/ChronosSnapKernel.java#cooldown",
        "a client motion kernel's re-arm guard; the ability that starts the snap reports its cooldown");
    exempt("adaptation/crafting/CraftingXP.java#cooldownMillis", "an xp award throttle");
    exempt("adaptation/discovery/DiscoveryInsight.java#xpCooldownMs", "an xp award throttle");
    exempt("adaptation/golemancy/FrostFrameRules.java#cooldownUntil", TARGET);
    exempt("adaptation/nether/NetherStriderBond.java#rescueXpCooldownMillis", "an xp award throttle");
    exempt("adaptation/golemancy/GolemCopperFrame.java#overdriveCooldownSeconds", MINION);
    exempt("adaptation/golemancy/GolemFrostFrame.java#frostbitePerTargetCooldownMillis", TARGET);
    exempt("adaptation/golemancy/GolemRancherCore.java#husbandryCooldownMultiplier", MINION);
    exempt("adaptation/kinetics/KineticsBreachwright.java#targetCooldownMs", TARGET);
    exempt("adaptation/kinetics/KineticsImpalePin.java#targetCooldownMs", TARGET);
    exempt("adaptation/nether/NetherCrimsonFeast.java#eatCooldownMillis", DEBOUNCE);
    exempt("adaptation/seaborrne/SeaborneDeepSalvager.java#shimmerScanCooldownMillis", "a passive scan rate");
    exempt("adaptation/stealth/StealthSpeed.java#activationSoundCooldownMs", DEBOUNCE);
    exempt("adaptation/stealth/StealthSpeed.java#autoStepCooldownMs", DEBOUNCE);
    exempt("adaptation/stealth/StealthSpeed.java#cooldown", DEBOUNCE);
    exempt("adaptation/taming/TamingHealthBoost.java#masterworkResistanceCooldownMillis", MINION);
    exempt("adaptation/taming/TamingHealthRegeneration.java#nextCooldownPrune", "map housekeeping");
    exempt("adaptation/taming/TamingLastBreath.java#cooldownMillisBase", PER_PET);
    exempt("adaptation/taming/TamingLastBreath.java#cooldownMillisFactor", PER_PET);
    exempt("adaptation/taming/TamingLastBreath.java#minCooldownMillis", PER_PET);
    exempt("adaptation/unarmed/UnarmedDisarm.java#targetCooldownMillis", TARGET);
    exempt("mutation/pairs/axes/BoardCatch.java#cooldownCutByLevel", OTHER);
    exempt("mutation/pairs/axes/FlaskAxe.java#extraCooldownMillisByLevel", OTHER);
    exempt("mutation/pairs/chronos/GolemHourglass.java#golemCooldownMillisByLevel", MINION);
    exempt("mutation/pairs/crafting/SteepedLining.java#cooldowns", "a per-armor-piece proc rate");
    exempt("mutation/pairs/crafting/SteepedLining.java#pieceCooldownMillis", "a per-armor-piece proc rate");
    exempt("mutation/pairs/discovery/UnseenStudy.java#targetCooldownMillisByLevel", TARGET);
    exempt("mutation/pairs/enchanting/FateGlimpse.java#tableCooldownTicks", DEBOUNCE);
    exempt("mutation/pairs/golemancy/GhastGuard.java#golemCooldownMillisByLevel", MINION);
    exempt("mutation/pairs/golemancy/GolemStomp.java#golemCooldownMillisByLevel", MINION);
    exempt("mutation/pairs/golemancy/GolemWhetstone.java#golemCooldownMillis", MINION);
    exempt("mutation/pairs/golemancy/GroundPound.java#golemCooldownMillisByLevel", MINION);
    exempt("mutation/pairs/golemancy/SidestepFrames.java#golemCooldownMillisByLevel", MINION);
    exempt("mutation/pairs/golemancy/SinkholeRetreat.java#golemCooldownMillis", MINION);
    exempt("mutation/pairs/golemancy/SmokingFrame.java#golemCooldownMillisByLevel", MINION);
    exempt("mutation/pairs/seaborne/RamJet.java#shieldCooldownTicks", OTHER);
    exempt("mutation/pairs/swords/CrescentMend.java#cooldownCutMillisByLevel", OTHER);
    exempt("mutation/pairs/swords/StolenRunes.java#targetCooldownMillisByLevel", TARGET);
    exempt("mutation/signature/RewoundCompanion.java#petCooldownMinutesAtFirstLevel", MINION);
    exempt("mutation/signature/RewoundCompanion.java#petCooldownMinutesAtTopLevel", MINION);
  }

  private static void exempt(String field, String reason) {
    EXEMPT.put(field, reason);
  }

  @Test
  void everyDeclaredCooldownReportsToTheHud() throws IOException {
    Map<Path, String> sources = sources();
    Map<String, List<Path>> byName = new HashMap<>();
    for (Path file : sources.keySet()) {
      byName.computeIfAbsent(simpleName(file), (String ignored) -> new ArrayList<>()).add(file);
    }
    Set<String> unreported = new TreeSet<>();
    Set<String> declared = new TreeSet<>();
    for (Map.Entry<Path, String> entry : sources.entrySet()) {
      Path file = entry.getKey();
      String source = entry.getValue();
      String relative = ROOT.relativize(file).toString().replace('\\', '/');
      int slash = relative.indexOf('/');
      if (slash < 0 || !SCANNED.contains(relative.substring(0, slash))) {
        continue;
      }
      Set<String> fields = new TreeSet<>();
      Matcher matcher = FIELD.matcher(source);
      while (matcher.find()) {
        fields.add(matcher.group(1));
      }
      if (fields.isEmpty()) {
        continue;
      }
      Set<String> engine = engineFields(source);
      boolean reports = reports(file, sources, byName);
      for (String field : fields) {
        String key = relative + "#" + field;
        declared.add(key);
        if (!reports && !engine.contains(field) && !EXEMPT.containsKey(key)) {
          unreported.add(key);
        }
      }
    }

    assertThat(declared).hasSizeGreaterThan(200);
    assertThat(unreported).as("cooldowns that never reach the HUD tracker").isEmpty();
    assertThat(declared).as("exemptions for fields that no longer exist").containsAll(EXEMPT.keySet());
  }

  private static boolean reports(Path file, Map<Path, String> sources, Map<String, List<Path>> byName) {
    String source = sources.get(file);
    if (REPORT.matcher(source).find()) {
      return true;
    }
    Matcher words = TYPE_WORD.matcher(source);
    Set<String> named = new TreeSet<>();
    while (words.find()) {
      named.add(words.group());
    }
    for (String name : named) {
      for (Path other : byName.getOrDefault(name, List.of())) {
        if (!other.equals(file) && REPORT.matcher(sources.get(other)).find()) {
          return true;
        }
      }
    }
    Pattern self = Pattern.compile("\\b" + simpleName(file) + "\\b");
    for (Map.Entry<Path, String> other : sources.entrySet()) {
      if (!other.getKey().equals(file) && other.getKey().getParent().equals(file.getParent())
          && self.matcher(other.getValue()).find() && REPORT.matcher(other.getValue()).find()) {
        return true;
      }
    }
    return false;
  }

  /** The default per-level field and every cooldown field the signature's {@code cooldownMillis(int)} reads. */
  private static Set<String> engineFields(String source) {
    Set<String> fields = new TreeSet<>();
    fields.add(ENGINE_FIELD);
    Matcher method = ENGINE_METHOD.matcher(source);
    if (!method.find()) {
      return fields;
    }
    int depth = 1;
    int end = method.end();
    while (depth > 0 && end < source.length()) {
      char next = source.charAt(end++);
      if (next == '{') {
        depth++;
      } else if (next == '}') {
        depth--;
      }
    }
    Matcher words = COOLDOWN_WORD.matcher(source.substring(method.end(), end));
    while (words.find()) {
      fields.add(words.group(1));
    }
    return fields;
  }

  private static String simpleName(Path file) {
    String name = file.getFileName().toString();
    return name.substring(0, name.length() - ".java".length());
  }

  private static Map<Path, String> sources() throws IOException {
    Map<Path, String> sources = new LinkedHashMap<>();
    try (Stream<Path> walk = Files.walk(ROOT)) {
      for (Path file : walk.filter((Path path) -> path.toString().endsWith(".java")).sorted().toList()) {
        sources.put(file, Files.readString(file, StandardCharsets.UTF_8));
      }
    }
    return sources;
  }
}
