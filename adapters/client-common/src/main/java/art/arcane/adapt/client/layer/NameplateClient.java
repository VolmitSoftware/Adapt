package art.arcane.adapt.client.layer;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.mod.platform.ModText;
import net.minecraft.network.chat.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Nameplates the server shows this client only, by entity id, until hidden or expired. */
public final class NameplateClient {
    private static final Map<Integer, Plate> PLATES = new ConcurrentHashMap<>();
    private static long ticks;

    private NameplateClient() {
    }

    public static void accept(FxFrame.Nameplate frame) {
        if (frame.text() == null || frame.text().isEmpty()) {
            PLATES.remove(frame.entityId());
            return;
        }
        long expires = frame.ticks() > 0 ? ticks + frame.ticks() : Long.MAX_VALUE;
        PLATES.put(frame.entityId(), new Plate(ModText.component(frame.text()), expires));
    }

    public static void tick() {
        ticks++;
        if (!PLATES.isEmpty()) {
            PLATES.values().removeIf((Plate plate) -> plate.expires <= ticks);
        }
    }

    /** The plate over {@code entityId}, or null. */
    public static Component text(int entityId) {
        if (PLATES.isEmpty()) {
            return null;
        }
        Plate plate = PLATES.get(entityId);
        return plate == null ? null : plate.text;
    }

    public static void reset() {
        PLATES.clear();
    }

    private record Plate(Component text, long expires) {
    }
}
