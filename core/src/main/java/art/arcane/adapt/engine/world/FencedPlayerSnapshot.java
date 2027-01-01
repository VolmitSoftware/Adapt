package art.arcane.adapt.engine.world;

import java.util.Objects;
import java.util.UUID;

public record FencedPlayerSnapshot(UUID playerId, UUID ownerToken, long epoch, long sequence,
                                   ProfileSnapshot profile) {
  public FencedPlayerSnapshot {
    Objects.requireNonNull(playerId);
    Objects.requireNonNull(ownerToken);
    Objects.requireNonNull(profile);
    if (epoch < 1L) {
      throw new IllegalArgumentException("Fence epoch must be positive");
    }
    if (sequence < 1L) {
      throw new IllegalArgumentException("Snapshot sequence must be positive");
    }
  }

  public FencedPlayerSnapshot(UUID playerId, UUID ownerToken, long epoch, long sequence, String json) {
    this(playerId, ownerToken, epoch, sequence, ProfileSnapshot.of(json));
  }

  public String json() {
    return profile.json();
  }

  public boolean belongsTo(UUID candidateOwnerToken, long candidateEpoch) {
    return ownerToken.equals(candidateOwnerToken) && epoch == candidateEpoch;
  }
}
