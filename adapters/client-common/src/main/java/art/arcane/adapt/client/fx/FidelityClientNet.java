package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.FxFrameCodec;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.client.protocol.fidelity.MotionFrameCodec;
import art.arcane.adapt.mod.fidelity.net.FidelityClientInbound;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * The client end of {@code adapt:fx} and {@code adapt:motion}: decodes each frame and hands it, on the client thread,
 * to the systems that registered for its type. Client systems send motion frames through {@link #send}.
 */
public final class FidelityClientNet {
    /** The loader's serverbound half of {@code adapt:motion}. */
    public interface Sender {
        Sender NONE = (byte[] frame) -> false;

        /** Sends one frame; false when the server does not listen on the channel. */
        boolean send(byte[] frame);
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("Adapt");
    private static final Map<Class<?>, List<Consumer<?>>> HANDLERS = new ConcurrentHashMap<>();
    private static volatile Sender sender = Sender.NONE;
    private static volatile boolean warned;

    private FidelityClientNet() {
    }

    static void install() {
        FidelityClientInbound.handler(FidelityClientNet::receive);
    }

    /** Called once by the loader's client wiring. */
    public static void sender(Sender loaderSender) {
        sender = Objects.requireNonNull(loaderSender, "loaderSender");
    }

    /** Hears every clientbound {@code adapt:fx} frame of {@code type}, on the client thread. */
    public static <T extends FxFrame> void onFx(Class<T> type, Consumer<T> handler) {
        listen(type, handler);
    }

    /** Hears every clientbound {@code adapt:motion} frame of {@code type}, on the client thread. */
    public static <T extends MotionFrame.ToClient> void onMotion(Class<T> type, Consumer<T> handler) {
        listen(type, handler);
    }

    /** Sends a motion frame to the server; false when it was not sent. */
    public static boolean send(MotionFrame.ToServer frame) {
        byte[] encoded;
        try {
            encoded = MotionFrameCodec.encodeClient(frame);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
        return sender.send(encoded);
    }

    static void receive(String channel, byte[] payload, Consumer<Runnable> orderedHeaders) {
        Object frame;
        try {
            frame = FidelityProtocol.MOTION_CHANNEL.equals(channel) ? MotionFrameCodec.decodeServer(payload)
                    : FxFrameCodec.decode(payload);
        } catch (ClientProtocolException malformed) {
            if (!warned) {
                warned = true;
                LOGGER.warn("Dropped a malformed {} frame: {}", channel, malformed.getMessage());
            }
            return;
        }
        clientDispatcher(frame, ClientFx::runOnClient, orderedHeaders).accept(() -> dispatch(frame));
    }

    static Consumer<Runnable> clientDispatcher(Object frame, Consumer<Runnable> ordinary, Consumer<Runnable> orderedHeaders) {
        if (orderedHeaders != null && (frame instanceof FxFrame.Hud hud && hud.widget().equals(HudWidgets.MENU_HEADER)
                || frame instanceof FxFrame.HudClear clear && clear.widget().equals(HudWidgets.MENU_HEADER))) {
            return orderedHeaders;
        }
        return ordinary;
    }

    @SuppressWarnings("unchecked")
    static void dispatch(Object frame) {
        List<Consumer<?>> handlers = HANDLERS.get(frame.getClass());
        if (handlers == null) {
            return;
        }
        for (Consumer<?> handler : handlers) {
            ((Consumer<Object>) handler).accept(frame);
        }
    }

    private static <T> void listen(Class<T> type, Consumer<T> handler) {
        HANDLERS.computeIfAbsent(Objects.requireNonNull(type, "type"), (Class<?> added) -> new CopyOnWriteArrayList<>())
                .add(Objects.requireNonNull(handler, "handler"));
    }
}
