package art.arcane.adapt.client.view;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What differs between an adaptation's stat lines at two levels. A line the higher level words as the lower one does
 * but for its numbers shows each number that moved as {@code old » new}; a line the lower level lacks is shown whole;
 * a line that reads the same at both is left out. A count written "5 x Speed" reads "5x Speed". Section-sign colour codes are kept and never read as numbers.
 */
public final class StatChange {
  private static final String ARROW = " » ";
  private static final Pattern NUMBER = Pattern.compile("(?<!§)\\d+(?:[.,]\\d+)*");
  private static final Pattern CODE = Pattern.compile("§.");
  private static final Pattern BULLET = Pattern.compile("^((?:§.)*)\\* ");
  private static final Pattern TIMES = Pattern.compile("(\\d) ((?:§.)*)x (?=\\S)");

  private StatChange() {
  }

  /** The lines of {@code after} that changed from {@code before}, in {@code after}'s order. */
  public static List<String> between(List<String> before, List<String> after) {
    List<String> left = new ArrayList<>(before);
    List<String> changed = new ArrayList<>(after.size());
    for (String line : after) {
      String old = take(left, line);
      if (old == null) {
        changed.add(unmarked(line));
      } else if (!plain(old).equals(plain(line))) {
        changed.add(unmarked(moved(old, line)));
      }
    }
    return changed;
  }

  /** Removes and returns the first of {@code lines} worded as {@code line} is apart from its numbers; null for none. */
  private static String take(List<String> lines, String line) {
    String shape = shape(line);
    for (int index = 0; index < lines.size(); index++) {
      if (shape(lines.get(index)).equals(shape)) {
        return lines.remove(index);
      }
    }
    return null;
  }

  /** {@code line} with every number that differs from the one {@code old} holds in its place written as old » new. */
  private static String moved(String old, String line) {
    List<String> numbers = new ArrayList<>();
    Matcher was = NUMBER.matcher(old);
    while (was.find()) {
      numbers.add(was.group());
    }
    StringBuilder out = new StringBuilder(line.length() + 8);
    Matcher now = NUMBER.matcher(line);
    int index = 0;
    while (now.find()) {
      String before = index < numbers.size() ? numbers.get(index) : now.group();
      now.appendReplacement(out, Matcher.quoteReplacement(before.equals(now.group()) ? now.group() : before + ARROW + now.group()));
      index++;
    }
    now.appendTail(out);
    return out.toString();
  }

  /** {@code line} without the bullet some stat lines lead with, a lone "x" after a number closed up to it. */
  private static String unmarked(String line) {
    return TIMES.matcher(BULLET.matcher(line).replaceFirst("$1")).replaceAll("$1$2x ");
  }

  private static String shape(String line) {
    return NUMBER.matcher(line).replaceAll("#").replaceAll("§.", "");
  }

  private static String plain(String line) {
    return CODE.matcher(line).replaceAll("");
  }
}
