package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;

import java.util.Objects;

/** A Lumber golem made the first chop of a tree; posted on the golem's thread with its felling task. Read-only. */
public class GolemFirstChopEvent extends AdaptEvent {
  private final PlayerRef owner;
  private final GolemHandle golem;
  private final GolemTask task;

  public GolemFirstChopEvent(PlayerRef owner, GolemHandle golem, GolemTask task) {
    this.owner = Objects.requireNonNull(owner, "owner");
    this.golem = Objects.requireNonNull(golem, "golem");
    this.task = Objects.requireNonNull(task, "task");
  }

  public PlayerRef owner() {
    return owner;
  }

  public GolemHandle golem() {
    return golem;
  }

  public GolemTask task() {
    return task;
  }
}
