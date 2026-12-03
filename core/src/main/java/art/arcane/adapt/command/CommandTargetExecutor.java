package art.arcane.adapt.command;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.command.FConst;
import art.arcane.adapt.util.command.Feedback;
import art.arcane.adapt.util.common.scheduling.Tasks;

import java.util.Objects;
import java.util.Optional;

import static art.arcane.volmlib.util.localization.MessageArgument.untrusted;

public final class CommandTargetExecutor {
  private CommandTargetExecutor() {
  }

  public static boolean run(PlayerRef target, Runnable task) {
    Objects.requireNonNull(target, "target");
    Objects.requireNonNull(task, "task");
    if (!Tasks.isFoliaThreading() && Tasks.isPrimaryThread()) {
      task.run();
      return true;
    }
    return Tasks.runEntity(target, task);
  }

  /**
   * Runs {@code task} on the target's thread. {@code failureRecipient} hears once when it cannot be scheduled or when
   * it throws, wherever it ran; the exception is logged.
   */
  public static boolean run(PlayerRef target, Runnable task, CommandSource failureRecipient) {
    Objects.requireNonNull(failureRecipient, "failureRecipient");
    Runnable guarded = () -> {
      try {
        task.run();
      } catch (RuntimeException e) {
        AdaptLog.error("An Adapt command failed for " + target.name(), e);
        send(failureRecipient, failed(e));
      }
    };
    if (run(target, guarded)) {
      return true;
    }
    send(failureRecipient, FConst.error(AdaptLanguage.text(CommandRuntimeMessages.TARGET_DISPATCH_FAILED)));
    return false;
  }

  public static boolean send(CommandSource sender, Feedback feedback) {
    Objects.requireNonNull(sender, "sender");
    Objects.requireNonNull(feedback, "feedback");
    Optional<PlayerRef> player = sender.player();
    if (player.isPresent()) {
      return run(player.get(), () -> feedback.send(sender));
    }
    feedback.send(sender);
    return true;
  }

  /** The one line a command that threw sends its sender. */
  static Feedback failed(Throwable failure) {
    String reason = failure.getMessage() == null || failure.getMessage().isBlank()
        ? failure.getClass().getSimpleName() : failure.getMessage();
    return FConst.error(AdaptLanguage.text(CommandRuntimeMessages.COMMAND_FAILED, untrusted("reason", reason)));
  }
}
