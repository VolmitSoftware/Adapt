package art.arcane.adapt.mod.feature.viewer;

import java.util.UUID;

final class VirtualProfiles {
    private VirtualProfiles() {
    }

    // Vanilla chooses the default skin by UUID.hashCode() when there is no signed texture.
    // Keep a distinct id, adjusting only the last word of the hash so the fallback skin also matches.
    static UUID profileIdFor(UUID owner) {
        UUID id = UUID.randomUUID();
        long mask = Integer.toUnsignedLong(id.hashCode() ^ owner.hashCode());
        return new UUID(id.getMostSignificantBits(), id.getLeastSignificantBits() ^ mask);
    }
}
