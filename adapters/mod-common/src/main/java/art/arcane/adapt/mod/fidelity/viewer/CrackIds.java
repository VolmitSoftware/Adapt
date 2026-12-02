package art.arcane.adapt.mod.fidelity.viewer;

/** Stable fake breaker ids for crack marks, kept below every real entity id so they never collide with one. */
public final class CrackIds {
    private CrackIds() {
    }

    public static int id(String channel, String key) {
        int hash = 31 * channel.hashCode() + key.hashCode();
        return Integer.MIN_VALUE + (hash & 0x3FFFFFFF);
    }
}
