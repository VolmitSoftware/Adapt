package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

/**
 * One cooldown funnel for the Agility moves: every server cooldown and every predicted kernel's cooldown tuning passes
 * through {@link #scale}, which shortens it by the highest contribution. Kernels pick a changed contribution up on their
 * next tuning pulse, within a second.
 */
public final class AgilityRecharge {
  /** The most a contribution takes off, so no cooldown reaches zero. */
  private static final double MOST = 0.9D;
  private static final Map<Id, ToDoubleFunction<PlayerRef>> CONTRIBUTIONS = new ConcurrentHashMap<>();
  private static final Set<Id> MOVES = Set.of(AgilityAirDash.ID, AgilityWallJump.ID, AgilitySlipstreamSlide.ID,
      AgilityRollLanding.ID, AgilityVault.ID, AgilitySuperJump.ID, AgilityKipUp.ID, Skyrunner.ID, Slipstream.ID);
  private static final List<Id> KERNELS = List.of(AgilityMotionIds.KERNEL_AIR_DASH, AgilityMotionIds.KERNEL_WALL_JUMP,
      AgilityMotionIds.KERNEL_SLIDE, AgilityMotionIds.KERNEL_ROLL, AgilityMotionIds.KERNEL_VAULT,
      AgilityMotionIds.KERNEL_KIP_UP, AgilityMotionIds.KERNEL_SKYRUNNER);

  private AgilityRecharge() {
  }

  /** Makes the player's Agility cooldowns shorter by the share {@code faster} returns, 0 to 0.9; the highest wins. */
  public static void contribute(Id source, ToDoubleFunction<PlayerRef> faster) {
    CONTRIBUTIONS.put(source, faster);
  }

  /** {@code cooldownMillis} of an Agility move shortened by the player's highest contribution, never to zero. */
  public static long scale(Adaptation<?> move, PlayerRef player, long cooldownMillis) {
    if (cooldownMillis <= 0L || CONTRIBUTIONS.isEmpty() || !MOVES.contains(move.getId())) {
      return cooldownMillis;
    }
    double best = 0D;
    for (ToDoubleFunction<PlayerRef> faster : CONTRIBUTIONS.values()) {
      double share = faster.applyAsDouble(player);
      if (Double.isFinite(share) && share > best) {
        best = share;
      }
    }
    return Math.max(1L, Math.round(cooldownMillis * (1D - Math.min(MOST, best))));
  }

  /** Ends every running Agility move cooldown at once, on the server and in each predicted kernel. */
  public static void finishAll(PlayerRef player) {
    move(AgilityAirDash.ID, AgilityAirDash.class).ifPresent((AgilityAirDash dash) -> dash.finishCooldown(player));
    move(AgilityKipUp.ID, AgilityKipUp.class).ifPresent((AgilityKipUp kip) -> kip.finishCooldown(player));
    move(AgilityRollLanding.ID, AgilityRollLanding.class).ifPresent((AgilityRollLanding roll) -> roll.finishCooldown(player));
    move(AgilitySlipstreamSlide.ID, AgilitySlipstreamSlide.class)
        .ifPresent((AgilitySlipstreamSlide slide) -> slide.resetCooldown(player));
    move(AgilitySuperJump.ID, AgilitySuperJump.class).ifPresent((AgilitySuperJump jump) -> jump.clearCooldown(player.uuid()));
    move(Slipstream.ID, Slipstream.class).ifPresent((Slipstream stream) -> stream.resetSlide(player.uuid()));
    for (Id kernel : KERNELS) {
      MotionGrant grant = MotionGrant.of(kernel);
      if (grant.granted(player.uuid())) {
        grant.charge(player, grant.state(player).charges(), 0);
      }
    }
  }

  private static <T> Optional<T> move(Id id, Class<T> type) {
    return AdaptApi.content().adaptation(id).filter(type::isInstance).map(type::cast);
  }
}
