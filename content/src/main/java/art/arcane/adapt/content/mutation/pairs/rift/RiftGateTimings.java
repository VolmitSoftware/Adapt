package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.content.adaptation.rift.RiftDoorway;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shortens a Rift Gate channel for Quick Gate, Gate Sprint and Shortcut Through Hell. Each cut keeps a share of the
 * channel; cuts on one channel multiply, and the trip leaves early with the gate's own Blindness trimmed to the part
 * that follows arrival.
 */
public final class RiftGateTimings {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int BLINDNESS_AMPLIFIER = 10;
  private static final int BLINDNESS_TICKS = 100;
  private static final int SHORTEST_CHANNEL_TICKS = 10;
  private static final Map<UUID, Plan> PLANS = new ConcurrentHashMap<>();

  private RiftGateTimings() {
  }

  /** The gate channel the player is in, or null. */
  public static RiftGate.@Nullable GateChannel channel(PlayerRef player) {
    RiftGate gate = gate();
    return gate == null ? null : gate.pendingChannels.get(player.uuid());
  }

  /**
   * Keeps {@code share} of the channel the player started this tick; {@code clearBlindness} takes away the Blindness that
   * follows arrival. False when the player is in no channel.
   */
  public static boolean cut(PlayerRef player, double share, boolean clearBlindness) {
    return cut(player, share, clearBlindness, null);
  }

  /**
   * As {@link #cut(PlayerRef, double, boolean)}; where the gate is a standing doorway its ends form on the shorter
   * clock instead, and {@code rim}, when set, burns their rims in that colour.
   */
  public static boolean cut(PlayerRef player, double share, boolean clearBlindness, @Nullable Rgb rim) {
    RiftGate gate = gate();
    RiftGate.GateChannel channel = gate == null ? null : gate.pendingChannels.get(player.uuid());
    if (channel == null) {
      return false;
    }
    Plan plan = PLANS.compute(player.uuid(), (UUID id, Plan old) -> old != null && old.channel == channel ? old : new Plan(channel));
    int ticks;
    long token;
    synchronized (plan) {
      plan.share *= Math.max(0D, Math.min(1D, share));
      plan.clearBlindness |= clearBlindness;
      ticks = channelTicks(plan.share);
      token = ++plan.token;
    }
    channel.shorten(ticks);
    gate.refreshCountdown(player, channel);
    RiftDoorway doorway = RiftDoorway.of(player).orElse(null);
    if (doorway != null) {
      if (rim != null) {
        doorway.decorate(FxArgs.builder().color("rim", rim).build());
      }
      int elapsed = (int) ((System.currentTimeMillis() - channel.startedAtMillis()) / 50L);
      return RiftDoorway.shorten(player, Math.max(1, ticks - elapsed)) || doorway.standing();
    }
    AdaptApi.scheduler().runEntity(player, () -> finish(player, gate, plan, token), ticks);
    return true;
  }

  /** Channel ticks left after keeping {@code share} of a Rift Gate channel. */
  public static int channelTicks(double share) {
    return Math.max(SHORTEST_CHANNEL_TICKS, (int) Math.round(RiftGate.CHANNEL_TICKS * share));
  }

  private static void finish(PlayerRef player, RiftGate gate, Plan plan, long token) {
    if (plan.token != token || gate.pendingChannels.get(player.uuid()) != plan.channel) {
      PLANS.remove(player.uuid(), plan);
      return;
    }
    PLANS.remove(player.uuid(), plan);
    EffectInstance blindness = player.effect(BLINDNESS);
    if (RiftGate.isOwnedChannelEffect(blindness, BLINDNESS_AMPLIFIER, BLINDNESS_TICKS)) {
      player.removeEffect(BLINDNESS);
      if (!plan.clearBlindness) {
        player.addEffect(EffectInstance.of(BLINDNESS, BLINDNESS_TICKS - RiftGate.CHANNEL_TICKS, BLINDNESS_AMPLIFIER)
            .withAmbient(true).withParticles(false).withIcon(false));
      }
    }
    if (RiftGate.isOwnedChannelEffect(player.effect(LEVITATION), 0, RiftGate.CHANNEL_TICKS)) {
      player.removeEffect(LEVITATION);
    }
    gate.authorizeAndTeleport(player, plan.channel);
  }

  static void forget(UUID player) {
    PLANS.remove(player);
  }

  static void clear() {
    PLANS.clear();
  }

  private static @Nullable RiftGate gate() {
    RiftGate gate = PairAbility.owned(RiftGate.ID, RiftGate.class);
    return gate != null && gate.isEnabled() ? gate : null;
  }

  /** Tells whether a click started a new gate channel: call {@link #before} ahead of the gate and {@link #started} after it. */
  public static final class Watch {
    private final Map<UUID, RiftGate.GateChannel> before = new ConcurrentHashMap<>();

    public void before(PlayerRef player) {
      RiftGate.GateChannel channel = channel(player);
      if (channel == null) {
        before.remove(player.uuid());
      } else {
        before.put(player.uuid(), channel);
      }
    }

    public boolean started(PlayerRef player) {
      RiftGate.GateChannel was = before.remove(player.uuid());
      RiftGate.GateChannel now = channel(player);
      return now != null && now != was;
    }
  }

  private static final class Plan {
    private final RiftGate.GateChannel channel;
    private double share = 1D;
    private boolean clearBlindness;
    private long token;

    private Plan(RiftGate.GateChannel channel) {
      this.channel = channel;
    }
  }
}
