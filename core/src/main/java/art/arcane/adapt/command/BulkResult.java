package art.arcane.adapt.command;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.util.command.FConst;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

/**
 * One command applied to many items, each in its own failure boundary: an item that throws or refuses fails alone and
 * the rest still apply. The outcome is reported in at most two lines, what was applied and every item that was not.
 */
final class BulkResult {
  private final String command;
  private final Map<String, String> failures = new LinkedHashMap<>();
  private int applied;

  /** {@code command} names the command in the log, such as {@code set skill}. */
  BulkResult(String command) {
    this.command = command;
  }

  /** Applies one item; it counts as applied unless {@code change} returns a reason or throws. */
  void run(String item, Change change) {
    count(item, () -> {
      String refused = change.apply();
      if (refused == null) {
        return 1;
      }
      fail(item, refused);
      return 0;
    });
  }

  /** Applies {@code change} for {@code item} and counts the number it returns as applied items. */
  void count(String item, IntSupplier change) {
    try {
      applied += change.getAsInt();
    } catch (RuntimeException e) {
      AdaptLog.warn("/adapt " + command + " failed for " + item, e);
      fail(item, e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage());
    }
  }

  /** Records {@code item} as not applied; a blank {@code reason} names the item alone. */
  void fail(String item, String reason) {
    failures.putIfAbsent(item, reason == null ? "" : reason);
  }

  int applied() {
    return applied;
  }

  /** Sends {@code success} unless every item failed, then one error line naming each failed item and why. */
  void report(CommandSource sender, String success) {
    if (applied > 0 || failures.isEmpty()) {
      CommandTargetExecutor.send(sender, FConst.success(success));
    }
    if (failures.isEmpty()) {
      return;
    }
    List<String> named = new ArrayList<>();
    for (Map.Entry<String, String> failure : failures.entrySet()) {
      named.add(failure.getValue().isBlank() ? failure.getKey() : failure.getKey() + " (" + failure.getValue() + ")");
    }
    CommandTargetExecutor.send(sender, FConst.error(AdaptLanguage.text(CommandRuntimeMessages.NOT_APPLIED,
        untrusted("items", String.join(", ", named)))));
  }

  /** One item's change. */
  @FunctionalInterface
  interface Change {
    /** Applies the change; returns null when it applied, else why it did not. */
    String apply();
  }
}
