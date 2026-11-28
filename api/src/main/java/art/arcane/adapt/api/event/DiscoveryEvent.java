package art.arcane.adapt.api.event;

import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.player.DiscoverySubject;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/** A newly recorded discovery. Read the optional live subject during this dispatch. */
@ApiStatus.Experimental
public final class DiscoveryEvent extends AdaptEvent {
  private final PlayerRef player;
  private final DiscoveryKind kind;
  private final String key;
  private final @Nullable DiscoverySubject subject;

  @ApiStatus.Internal
  public DiscoveryEvent(PlayerRef player, DiscoveryKind kind, String key, @Nullable DiscoverySubject subject) {
    this.player = player;
    this.kind = kind;
    this.key = key;
    this.subject = subject;
  }

  public PlayerRef player() {
    return player;
  }

  public DiscoveryKind kind() {
    return kind;
  }

  public String key() {
    return key;
  }

  public @Nullable DiscoverySubject subject() {
    return subject;
  }
}
