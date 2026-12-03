package art.arcane.adapt.pack.neighbor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Adds Adapt's HUD corner move to another pack's text vertex shader. The Adapt pack's own shader is vanilla's with one
 * function, {@code adaptHudCorner}, applied to the vertex position; here that function is put before the other
 * shader's {@code main} and its result applied at the end of {@code main}, only to vertices the function moves, so
 * everything the other shader does to other text stays.
 */
final class ShaderJoin {
  private static final String FUNCTION = "vec3 adaptHudCorner(";
  private static final Pattern MAIN = Pattern.compile("void\\s+main\\s*\\(\\s*(void)?\\s*\\)");
  private static final String APPLY = """
          vec3 adaptHudMoved = adaptHudCorner(Position);
          if (adaptHudMoved != Position) {
              gl_Position = ProjMat * ModelViewMat * vec4(adaptHudMoved, 1.0);
          }
      """;

  private ShaderJoin() {
  }

  /** The {@code adaptHudCorner} function in the Adapt pack's shader {@code source}, or null when it has none. */
  static String function(String source) {
    int start = source.indexOf(FUNCTION);
    if (start < 0) {
      return null;
    }
    int open = source.indexOf('{', start);
    int close = open < 0 ? -1 : close(source, open);
    return close < 0 ? null : source.substring(start, close + 1);
  }

  /**
   * {@code source} with {@code function} added and applied, or null when it cannot be: it already is Adapt's shader, it
   * has no {@code main}, or it does not use the vanilla names the function needs.
   */
  static String join(String source, String function) {
    if (source.contains(FUNCTION) || !source.contains("Position") || !source.contains("ProjMat")
        || !source.contains("ModelViewMat")) {
      return null;
    }
    Matcher main = MAIN.matcher(source);
    if (!main.find()) {
      return null;
    }
    int open = source.indexOf('{', main.end());
    int close = open < 0 ? -1 : close(source, open);
    if (close < 0) {
      return null;
    }
    return source.substring(0, main.start()) + function + "\n\n" + source.substring(main.start(), close) + "\n" + APPLY
        + source.substring(close);
  }

  /** The index of the brace closing the one at {@code open}, skipping comments, or -1. */
  private static int close(String source, int open) {
    int depth = 0;
    for (int index = open; index < source.length(); index++) {
      char current = source.charAt(index);
      if (current == '/' && index + 1 < source.length()) {
        char next = source.charAt(index + 1);
        if (next == '/') {
          int line = source.indexOf('\n', index);
          if (line < 0) {
            return -1;
          }
          index = line;
          continue;
        }
        if (next == '*') {
          int end = source.indexOf("*/", index + 2);
          if (end < 0) {
            return -1;
          }
          index = end + 1;
          continue;
        }
      }
      if (current == '{') {
        depth++;
      } else if (current == '}' && --depth == 0) {
        return index;
      }
    }
    return -1;
  }
}
