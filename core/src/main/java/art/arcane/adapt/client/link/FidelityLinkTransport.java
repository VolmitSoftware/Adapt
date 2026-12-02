package art.arcane.adapt.client.link;

import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.FrameRateLimiter;
import art.arcane.adapt.client.protocol.fidelity.FidelityCodec;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.FxFrameCodec;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.client.protocol.fidelity.MotionFrameCodec;
import art.arcane.adapt.client.server.ClientUiService;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The platform-neutral half of a {@link FidelityChannels.Transport}: capability checks against the negotiated
 * session, frame codecs, the fx byte budget and the serverbound motion rate limit. A platform supplies the raw
 * channel through {@link #open} and {@link #deliver}.
 */
public abstract class FidelityLinkTransport implements FidelityChannels.Transport {
  private static final int MOTION_BITS = FidelityProtocol.MOTION | FidelityProtocol.HOLDS | FidelityProtocol.BINDINGS
      | FidelityProtocol.GRAVITY;

  private final int servedMask;
  private final LongSupplier clock;
  private final FidelityBudget budget;
  private final Map<UUID, FrameRateLimiter> limiters = new ConcurrentHashMap<>();
  private final Set<String> warned = ConcurrentHashMap.newKeySet();

  protected FidelityLinkTransport(int servedMask, LongSupplier clock) {
    this.servedMask = servedMask;
    this.clock = Objects.requireNonNull(clock, "clock");
    this.budget = new FidelityBudget(FidelityCodec.FX_BYTES_PER_TICK, clock);
  }

  /** Whether the player's connection carries {@code channel} now. */
  protected abstract boolean open(UUID player, String channel);

  /** Sends one encoded frame on {@code channel}, in order with the frames sent before it. */
  protected abstract void deliver(UUID player, String channel, byte[] frame);

  /** The bits this transport may serve, intersected with what the player negotiated. */
  protected boolean negotiated(UUID player, int capabilityBit) {
    ClientSessions sessions = ClientUiService.activeSessions();
    return sessions != null && sessions.has(player, capabilityBit);
  }

  @Override
  public boolean has(UUID player, int capabilityBit) {
    return player != null && capabilityBit != 0 && (servedMask & capabilityBit) == capabilityBit
        && negotiated(player, capabilityBit) && open(player, channel(capabilityBit));
  }

  @Override
  public void send(UUID player, FxFrame frame, FxPriority priority) {
    if (player == null || frame == null) {
      return;
    }
    byte[] encoded;
    try {
      encoded = FxFrameCodec.encode(frame);
    } catch (IllegalArgumentException exception) {
      warnOnce(frame.getClass().getSimpleName(), exception);
      return;
    }
    if (budget.admit(player, encoded.length, priority)) {
      deliver(player, FidelityProtocol.FX_CHANNEL, encoded);
    }
  }

  @Override
  public void send(UUID player, MotionFrame.ToClient frame) {
    if (player == null || frame == null || (servedMask & MOTION_BITS) == 0) {
      return;
    }
    byte[] encoded;
    try {
      encoded = MotionFrameCodec.encodeServer(frame);
    } catch (IllegalArgumentException exception) {
      warnOnce(frame.getClass().getSimpleName(), exception);
      return;
    }
    deliver(player, FidelityProtocol.MOTION_CHANNEL, encoded);
  }

  /** One serverbound {@code adapt:motion} payload; call on the thread that owns the player. */
  public void receiveMotion(UUID player, byte[] payload) {
    if (player == null || payload == null || (servedMask & MOTION_BITS) == 0 || !negotiated(player, FidelityProtocol.MOTION)) {
      return;
    }
    FrameRateLimiter limiter = limiters.computeIfAbsent(player, (UUID ignored) -> new FrameRateLimiter(
        FidelityCodec.MAX_MOTION_FRAMES_PER_SECOND, FrameLimits.VIOLATION_LIMIT, FrameLimits.VIOLATION_WINDOW_MILLIS));
    long now = clock.getAsLong();
    if (limiter.admit(now, payload.length) != FrameRateLimiter.Verdict.ACCEPT) {
      return;
    }
    MotionFrame.ToServer frame;
    try {
      frame = MotionFrameCodec.decodeClient(payload);
    } catch (ClientProtocolException exception) {
      limiter.violation(now, exception.getMessage());
      return;
    }
    FidelityChannels.dispatch(player, frame);
  }

  /** Forgets the player's budget and limiter; call when they leave. */
  public void quit(UUID player) {
    budget.forget(player);
    limiters.remove(player);
  }

  private static String channel(int capabilityBit) {
    return (capabilityBit & MOTION_BITS) != 0 ? FidelityProtocol.MOTION_CHANNEL : FidelityProtocol.FX_CHANNEL;
  }

  private void warnOnce(String frame, IllegalArgumentException exception) {
    if (warned.add(frame)) {
      AdaptLog.warn("Dropped a " + frame + " fidelity frame: " + exception.getMessage());
    }
  }
}
