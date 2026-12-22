package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * The Discovery skill recorded something the player had never found before: a block, item, creature, biome, world or
 * the like, or with {@code chunk} a chunk they had never entered. Read-only.
 */
public class DiscoveryFindEvent extends AdaptEvent {
  private final PlayerRef player;
  private final Loc at;
  private final @Nullable DiscoveryKind kind;

  /** A find of {@code kind}; null for a chunk entered for the first time. */
  public DiscoveryFindEvent(PlayerRef player, Loc at, @Nullable DiscoveryKind kind) {
    this.player = Objects.requireNonNull(player, "player");
    this.at = Objects.requireNonNull(at, "at");
    this.kind = kind;
  }

  public PlayerRef player() {
    return player;
  }

  public Loc at() {
    return at;
  }

  public boolean chunk() {
    return kind == null;
  }

  /** Which kind of thing was found; null for a chunk. */
  public @Nullable DiscoveryKind kind() {
    return kind;
  }
}
