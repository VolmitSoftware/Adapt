package art.arcane.adapt.mod.registry.entity;

import java.util.UUID;

/** The synced owner field of a decoy: the owner's id, then {@code ;m} when it copies the owner's equipment. */
final class DecoyOwner {
    private static final String MIMIC = ";m";

    private DecoyOwner() {
    }

    static String encode(UUID owner, boolean mimicEquipment) {
        return owner == null ? "" : owner + (mimicEquipment ? MIMIC : "");
    }

    static UUID owner(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return null;
        }
        String id = encoded.endsWith(MIMIC) ? encoded.substring(0, encoded.length() - MIMIC.length()) : encoded;
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    static boolean mimics(String encoded) {
        return encoded != null && encoded.endsWith(MIMIC) && owner(encoded) != null;
    }
}
