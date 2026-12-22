package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Borrowed Makings' open debt: the bound piece's id, when it falls due, what is still owed and what was already
 * repaid, stored as one line in the player's data.
 */
record BorrowedDebt(String id, long deadline, List<BorrowedDebt.Owed> owed, Map<Id, Integer> repaid) {
  /** An ingredient still owed: any of {@code types}, {@code count} more. */
  record Owed(List<Id> types, int count) {
  }

  boolean paid() {
    return owed.stream().allMatch((Owed one) -> one.count() <= 0);
  }

  String encode() {
    return id + ';' + deadline + ';'
        + owed.stream().map((Owed one) -> one.types().stream().map(Id::toString).collect(Collectors.joining("|")) + '=' + one.count())
        .collect(Collectors.joining(",")) + ';'
        + repaid.entrySet().stream().map((Map.Entry<Id, Integer> one) -> one.getKey() + "=" + one.getValue())
        .collect(Collectors.joining(","));
  }

  static @Nullable BorrowedDebt decode(@Nullable String text) {
    String[] parts = text == null ? new String[0] : text.split(";", -1);
    if (parts.length != 4) {
      return null;
    }
    try {
      List<Owed> owed = new ArrayList<>();
      for (String entry : parts[2].isEmpty() ? new String[0] : parts[2].split(",")) {
        String[] pair = entry.split("=");
        List<Id> types = new ArrayList<>();
        for (String type : pair[0].split("\\|")) {
          types.add(Id.parse(type));
        }
        owed.add(new Owed(types, Integer.parseInt(pair[1])));
      }
      Map<Id, Integer> repaid = new LinkedHashMap<>();
      for (String entry : parts[3].isEmpty() ? new String[0] : parts[3].split(",")) {
        String[] pair = entry.split("=");
        repaid.put(Id.parse(pair[0]), Integer.parseInt(pair[1]));
      }
      return new BorrowedDebt(parts[0], Long.parseLong(parts[1]), owed, repaid);
    } catch (RuntimeException unreadable) {
      return null;
    }
  }
}
