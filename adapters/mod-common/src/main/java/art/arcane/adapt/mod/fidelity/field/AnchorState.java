package art.arcane.adapt.mod.fidelity.field;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Id;

import java.util.Base64;
import java.util.Objects;

/**
 * What an effect anchor holds and saves: its channel and key, the cue, when it was placed and when it ends, both in
 * game ticks, with {@link #FOREVER} for no end, and the carried item as Base64 of its serialized form, empty for none.
 */
public record AnchorState(Id channel, String key, FxCue cue, long placedAt, long expiresAt, boolean persistent,
                          String item) {
    public static final long FOREVER = Long.MAX_VALUE;
    private static final char ITEM_SEPARATOR = '#';

    public AnchorState {
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(cue, "cue");
        item = item == null ? "" : item;
    }

    public AnchorState withArgs(FxArgs args) {
        return new AnchorState(channel, key, new FxCue(cue.id(), args), placedAt, expiresAt, persistent, item);
    }

    /** The item bytes as stored, or null when the anchor carries none. */
    public byte[] itemData() {
        if (item.isEmpty()) {
            return null;
        }
        try {
            return Base64.getDecoder().decode(item);
        } catch (IllegalArgumentException broken) {
            return null;
        }
    }

    public static String encodeItem(byte[] data) {
        return data == null || data.length == 0 ? "" : Base64.getEncoder().encodeToString(data);
    }

    public boolean expired(long now) {
        return now >= expiresAt;
    }

    /** The cue alone, as clients see it. */
    public String encodeCue() {
        return cue.id() + "|" + Base64.getEncoder().encodeToString(cue.args().encode());
    }

    public static FxCue decodeCue(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return null;
        }
        int split = encoded.indexOf('|');
        if (split < 0) {
            return null;
        }
        try {
            Id id = Id.tryParse(encoded.substring(0, split));
            String args = encoded.substring(split + 1);
            return id == null ? null
                : new FxCue(id, args.isEmpty() ? FxArgs.EMPTY : FxArgs.decode(Base64.getDecoder().decode(args)));
        } catch (IllegalArgumentException broken) {
            return null;
        }
    }

    public String encode() {
        String encoded = channel + "|" + key.length() + ":" + key + "|" + placedAt + "|" + expiresAt + "|" + persistent
            + "|" + encodeCue();
        return item.isEmpty() ? encoded : encoded + ITEM_SEPARATOR + item;
    }

    /** The decoded state, or null for a broken string. */
    public static AnchorState decode(String encoded) {
        if (encoded == null) {
            return null;
        }
        try {
            int first = encoded.indexOf('|');
            Id channel = Id.tryParse(encoded.substring(0, first));
            int colon = encoded.indexOf(':', first + 1);
            int length = Integer.parseInt(encoded.substring(first + 1, colon));
            String key = encoded.substring(colon + 1, colon + 1 + length);
            String tail = encoded.substring(colon + 2 + length);
            int itemAt = tail.indexOf(ITEM_SEPARATOR);
            String item = itemAt < 0 ? "" : tail.substring(itemAt + 1);
            String[] rest = (itemAt < 0 ? tail : tail.substring(0, itemAt)).split("\\|", 4);
            FxCue cue = decodeCue(rest[3]);
            if (channel == null || cue == null) {
                return null;
            }
            return new AnchorState(channel, key, cue, Long.parseLong(rest[0]), Long.parseLong(rest[1]),
                Boolean.parseBoolean(rest[2]), item);
        } catch (RuntimeException broken) {
            return null;
        }
    }
}
