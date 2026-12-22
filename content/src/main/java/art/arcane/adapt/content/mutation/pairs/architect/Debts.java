package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Blocks a player is owed back, kept in the player file as {@code type=count} lines. */
final class Debts {
  private Debts() {
  }

  static Map<Id, Integer> read(@Nullable List<String> lines) {
    Map<Id, Integer> debts = new HashMap<>();
    if (lines == null) {
      return debts;
    }
    for (String line : lines) {
      int split = line.lastIndexOf('=');
      Id type = split <= 0 ? null : Id.tryParse(line.substring(0, split));
      if (type == null) {
        continue;
      }
      try {
        debts.merge(type, Integer.parseInt(line.substring(split + 1)), Integer::sum);
      } catch (NumberFormatException ignored) {
        AdaptApi.log().verbose("Skipped an unreadable owed block line " + line);
      }
    }
    return debts;
  }

  /** The lines after {@code change} more of {@code type} are owed; null when nothing is left. */
  static @Nullable List<String> adjust(@Nullable List<String> lines, Id type, int change) {
    Map<Id, Integer> debts = read(lines);
    int left = debts.getOrDefault(type, 0) + change;
    if (left > 0) {
      debts.put(type, left);
    } else {
      debts.remove(type);
    }
    List<String> written = new ArrayList<>(debts.size());
    for (Map.Entry<Id, Integer> debt : debts.entrySet()) {
      written.add(debt.getKey() + "=" + debt.getValue());
    }
    return written.isEmpty() ? null : written;
  }
}
