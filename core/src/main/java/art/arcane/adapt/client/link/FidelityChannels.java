package art.arcane.adapt.client.link;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Where server code sends fidelity frames and hears the client's. The platform installs a {@link Transport}; without
 * one no player has any fidelity capability and every send is dropped.
 */
public final class FidelityChannels {
  /** The platform's side of the two channels. */
  public interface Transport {
    Transport NONE = new Transport() {
    };

    /** Whether the player's client negotiated this {@code FidelityProtocol} capability bit. */
    default boolean has(UUID player, int capabilityBit) {
      return false;
    }

    /** Queues a frame under the player's byte budget; a lower priority is dropped first. */
    default void send(UUID player, FxFrame frame, FxPriority priority) {
    }

    default void send(UUID player, MotionFrame.ToClient frame) {
    }
  }

  private static final Map<Class<?>, List<BiConsumer<UUID, ? extends MotionFrame.ToServer>>> HANDLERS =
      new ConcurrentHashMap<>();

  private FidelityChannels() {
  }

  public static boolean has(UUID player, int capabilityBit) {
    return transport().has(player, capabilityBit);
  }

  public static void send(UUID player, FxFrame frame, FxPriority priority) {
    transport().send(player, frame, priority);
  }

  public static void send(UUID player, MotionFrame.ToClient frame) {
    transport().send(player, frame);
  }

  /** Hears every frame of {@code type} a client sends, on the thread that owns the player. */
  public static <T extends MotionFrame.ToServer> void receive(Class<T> type, BiConsumer<UUID, T> handler) {
    HANDLERS.computeIfAbsent(Objects.requireNonNull(type, "type"),
        (Class<?> added) -> new CopyOnWriteArrayList<>()).add(Objects.requireNonNull(handler, "handler"));
  }

  /** Called by the transport for each decoded client frame. */
  @SuppressWarnings("unchecked")
  public static <T extends MotionFrame.ToServer> void dispatch(UUID player, T frame) {
    List<BiConsumer<UUID, ? extends MotionFrame.ToServer>> handlers = HANDLERS.get(frame.getClass());
    if (handlers == null) {
      return;
    }
    for (BiConsumer<UUID, ? extends MotionFrame.ToServer> handler : handlers) {
      ((BiConsumer<UUID, T>) handler).accept(player, frame);
    }
  }

  /** Drops every handler; a stopping core calls it. */
  public static void clear() {
    HANDLERS.clear();
  }

  private static Transport transport() {
    return AdaptPorts.get(Transport.class, Transport.NONE);
  }
}
