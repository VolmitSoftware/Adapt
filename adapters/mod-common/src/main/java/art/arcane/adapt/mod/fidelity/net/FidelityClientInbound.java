package art.arcane.adapt.mod.fidelity.net;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Where the loaders hand clientbound fidelity frames. The client runtime sets the handler; on a dedicated server it
 * stays a no-op, so loader code reaches the client without naming a client class.
 */
public final class FidelityClientInbound {
    /** One clientbound frame and the channel it arrived on. */
    public interface Handler {
        void accept(String channel, byte[] frame, Consumer<Runnable> orderedHeaders);
    }

    private static volatile Handler handler = (String channel, byte[] frame, Consumer<Runnable> orderedHeaders) -> {
    };

    private FidelityClientInbound() {
    }

    public static void handler(Handler receiver) {
        handler = Objects.requireNonNull(receiver, "receiver");
    }

    public static void accept(String channel, byte[] frame) {
        accept(channel, frame, null);
    }

    public static void accept(String channel, byte[] frame, Consumer<Runnable> orderedHeaders) {
        handler.accept(channel, frame, orderedHeaders);
    }
}
