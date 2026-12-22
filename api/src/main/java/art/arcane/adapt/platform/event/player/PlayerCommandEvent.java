package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/** A player ran a command. Posted after dispatch. Read-only. */
@ApiStatus.AvailableSince("1.0.0")
public final class PlayerCommandEvent extends AdaptEvent {
  private final PlayerRef player;
  private final String command;

  public PlayerCommandEvent(PlayerRef player, String command) {
    this.player = Objects.requireNonNull(player, "player");
    this.command = Objects.requireNonNull(command, "command");
  }

  /** The player. */
  public PlayerRef player() {
    return player;
  }

  /** The command line without the leading slash. */
  public String command() {
    return command;
  }
}
