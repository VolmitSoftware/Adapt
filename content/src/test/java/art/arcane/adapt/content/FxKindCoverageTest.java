package art.arcane.adapt.content;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every effect the built-in content emits states its {@link art.arcane.adapt.api.fx.FxKind}: each {@code fx},
 * {@code timeline}, {@code sfx}, {@code Fx.now}, {@code Fx.sound} and {@code FxTimeline.at/follow} call passes one
 * (a constant, or a value the file declares as an {@code FxKind}). The overloads without a kind exist for addons and
 * are not used here. Effects sent straight to the platform bypass the emitter, so each file that does so is listed
 * below with its reason: a functional effect that must always reach its viewers, or an aesthetic one the file gates
 * itself with {@code Fx.particlesAllowed} or {@code Fx.soundsAllowed}.
 */
class FxKindCoverageTest {
  private static final Path ROOT = Path.of("src/main/java");
  private static final Pattern COMPONENT_CALL = Pattern.compile("(?<![\\w$])(fx|timeline|sfx)\\s*\\(");
  private static final Pattern STATIC_CALL = Pattern.compile("(?<![\\w$])(Fx\\.now|Fx\\.sound|FxTimeline\\.at|FxTimeline\\.follow)\\s*\\(");
  private static final Pattern RAW = Pattern.compile("AdaptApi\\.platform\\(\\)\\.fx\\(\\)|\\.playSound\\(");
  private static final Pattern KIND_DECLARATION = Pattern.compile("\\bFxKind\\s+(\\w+)");
  private static final Pattern WORD_BEFORE = Pattern.compile("(\\w+)\\s*$");
  private static final Set<String> KEYWORDS = Set.of("return", "throw", "yield", "else", "case", "new", "do");
  private static final Map<String, String> RAW_PLATFORM = Map.ofEntries(
      Map.entry("art/arcane/adapt/content/adaptation/architect/ArchitectWirelessRedstone.java",
          "functional: the note a remotely powered note block plays, in the records category, as the block itself would"),
      Map.entry("art/arcane/adapt/content/adaptation/golemancy/GolemAnimusBinding.java",
          "functional: the deny sound when a binding is refused"),
      Map.entry("art/arcane/adapt/content/adaptation/golemancy/HarvestFeedback.java",
          "aesthetic: bone-meal particles, gated by Fx.particlesAllowed"),
      Map.entry("art/arcane/adapt/content/adaptation/ranged/RangedHeartseeker.java",
          "aesthetic: homing trail, gated by Fx.particlesAllowed once per segment"),
      Map.entry("art/arcane/adapt/content/adaptation/ranged/RangedTrajectorySight.java",
          "functional: the aim preview, drawn for the shooter alone"),
      Map.entry("art/arcane/adapt/content/adaptation/sword/effects/DamagingBleedEffect.java",
          "aesthetic: bleed block-break particles, gated by Fx.particlesAllowed"),
      Map.entry("art/arcane/adapt/content/golem/LiveGolemPlatform.java",
          "functional: the marker over a golem whose storage is full"),
      Map.entry("art/arcane/adapt/content/golem/command/GolemReply.java",
          "functional: the tone of a golem command reply, for the player who sent it"),
      Map.entry("art/arcane/adapt/content/golem/plinth/LivePlinthPlatform.java",
          "functional: the deny sound when a plinth action is refused"),
      Map.entry("art/arcane/adapt/content/golem/reveal/RevealService.java",
          "functional: the line to a revealed target, drawn for the player who asked")
  );

  @Test
  void everyEmitStatesItsKind() throws IOException {
    List<String> unclassified = new ArrayList<>();
    for (Path file : sources()) {
      String source = code(Files.readString(file, StandardCharsets.UTF_8));
      Set<String> kindNames = kindNames(source);
      scan(file, source, COMPONENT_CALL, kindNames, unclassified, true);
      scan(file, source, STATIC_CALL, kindNames, unclassified, false);
    }
    assertThat(unclassified).isEmpty();
  }

  @Test
  void rawPlatformEffectsAreListed() throws IOException {
    Set<String> found = new TreeSet<>();
    for (Path file : sources()) {
      String source = code(Files.readString(file, StandardCharsets.UTF_8));
      if (RAW.matcher(source).find()) {
        found.add(relative(file));
      }
    }
    assertThat(found).containsExactlyInAnyOrderElementsOf(RAW_PLATFORM.keySet());
  }

  @Test
  void everyRegisteredAdaptationAndSkillIsScanned(@TempDir Path data) throws IOException {
    Set<String> scanned = new TreeSet<>();
    for (Path file : sources()) {
      scanned.add(relative(file));
    }
    List<String> missing = new ArrayList<>();
    int checked = 0;
    try (TestAdapt adapt = TestAdapt.start(TestPlatform.builder(data).build(), new BuiltinAddon())) {
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      for (Skill<?> skill : registry.getSkills()) {
        checked += check(skill.getClass(), scanned, missing);
        for (Adaptation<?> adaptation : skill.getAdaptations()) {
          checked += check(adaptation.getClass(), scanned, missing);
        }
      }
    }
    assertThat(missing).isEmpty();
    assertThat(checked).isGreaterThan(300);
  }

  private static int check(Class<?> type, Set<String> scanned, List<String> missing) {
    Class<?> outer = type;
    while (outer.getEnclosingClass() != null) {
      outer = outer.getEnclosingClass();
    }
    if (!outer.getName().startsWith("art.arcane.adapt.content.")) {
      return 0;
    }
    String path = outer.getName().replace('.', '/') + ".java";
    if (!scanned.contains(path)) {
      missing.add(path);
    }
    return 1;
  }

  private static void scan(Path file, String source, Pattern pattern, Set<String> kindNames, List<String> unclassified,
                           boolean componentHelper) {
    Matcher matcher = pattern.matcher(source);
    while (matcher.find()) {
      int open = matcher.end() - 1;
      String before = source.substring(Math.max(0, matcher.start() - 64), matcher.start());
      if (componentHelper && !isHelperCall(before)) {
        continue;
      }
      List<String> arguments = arguments(source, open);
      if (arguments.isEmpty()) {
        continue;
      }
      if (!statesKind(arguments, kindNames)) {
        unclassified.add(relative(file) + ":" + line(source, matcher.start()) + " " + matcher.group(1));
      }
    }
  }

  /** A call of the component's own helper: unqualified or through {@code this}, and not a method declaration. */
  private static boolean isHelperCall(String before) {
    String trimmed = before.stripTrailing();
    if (trimmed.endsWith(".")) {
      return trimmed.endsWith("this.");
    }
    Matcher word = WORD_BEFORE.matcher(trimmed);
    return !word.find() || KEYWORDS.contains(word.group(1));
  }

  private static boolean statesKind(List<String> arguments, Set<String> kindNames) {
    for (String argument : arguments) {
      String value = argument.trim();
      if (value.contains("FxKind.")) {
        return true;
      }
      Matcher identifier = Pattern.compile("^(\\w+)").matcher(value);
      if (identifier.find() && kindNames.contains(identifier.group(1))) {
        return true;
      }
    }
    return false;
  }

  private static Set<String> kindNames(String source) {
    Set<String> names = new TreeSet<>();
    Matcher matcher = KIND_DECLARATION.matcher(source);
    while (matcher.find()) {
      names.add(matcher.group(1));
    }
    return names;
  }

  /** The top-level arguments of the call whose opening parenthesis is at {@code open}. */
  private static List<String> arguments(String source, int open) {
    List<String> arguments = new ArrayList<>();
    int depth = 0;
    int start = open + 1;
    for (int index = open; index < source.length(); index++) {
      char c = source.charAt(index);
      if (c == '(' || c == '[' || c == '{') {
        depth++;
      } else if (c == ')' || c == ']' || c == '}') {
        depth--;
        if (depth == 0) {
          String last = source.substring(start, index);
          if (!last.isBlank() || !arguments.isEmpty()) {
            arguments.add(last);
          }
          return arguments;
        }
      } else if (c == ',' && depth == 1) {
        arguments.add(source.substring(start, index));
        start = index + 1;
      }
    }
    return arguments;
  }

  /** {@code source} with comments, strings and character literals blanked, keeping every offset and line. */
  private static String code(String source) {
    StringBuilder out = new StringBuilder(source.length());
    int index = 0;
    while (index < source.length()) {
      char c = source.charAt(index);
      if (c == '/' && index + 1 < source.length() && source.charAt(index + 1) == '/') {
        while (index < source.length() && source.charAt(index) != '\n') {
          out.append(' ');
          index++;
        }
      } else if (c == '/' && index + 1 < source.length() && source.charAt(index + 1) == '*') {
        int end = source.indexOf("*/", index + 2);
        end = end < 0 ? source.length() : end + 2;
        for (; index < end; index++) {
          out.append(source.charAt(index) == '\n' ? '\n' : ' ');
        }
      } else if (c == '"' || c == '\'') {
        char quote = c;
        boolean block = c == '"' && source.startsWith("\"\"\"", index);
        int end = block ? source.indexOf("\"\"\"", index + 3) + 3 : index + 1;
        if (!block) {
          while (end < source.length() && source.charAt(end) != quote) {
            end += source.charAt(end) == '\\' ? 2 : 1;
          }
          end = Math.min(source.length(), end + 1);
        }
        out.append(quote);
        for (index++; index < end - 1; index++) {
          out.append(source.charAt(index) == '\n' ? '\n' : ' ');
        }
        out.append(quote);
        index = end;
      } else {
        out.append(c);
        index++;
      }
    }
    return out.toString();
  }

  private static int line(String source, int offset) {
    int line = 1;
    for (int index = 0; index < offset; index++) {
      if (source.charAt(index) == '\n') {
        line++;
      }
    }
    return line;
  }

  private static String relative(Path file) {
    return ROOT.relativize(file).toString().replace('\\', '/');
  }

  private static List<Path> sources() throws IOException {
    try (Stream<Path> walk = Files.walk(ROOT)) {
      return walk.filter((Path path) -> path.toString().endsWith(".java")).sorted().toList();
    }
  }
}
