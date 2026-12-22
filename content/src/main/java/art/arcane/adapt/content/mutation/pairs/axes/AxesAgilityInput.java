package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptStoppingEvent;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The click rule the Axes and Agility abilities share, for a player who holds any of them with an axe in the main hand:
 * in the air a plain left click dashes and keeps the axe, a sneaking left click throws and never dashes, and a plain
 * click that cannot dash throws. On the ground the click throws as before.
 */
public final class AxesAgilityInput {
  static final Id OWNER = Id.adapt("axes/pair/axes_agility_input");
  private static final Set<PairAbility<?>> HOLDERS = ConcurrentHashMap.newKeySet();

  /** Puts {@code ability} under the rule; the first one in installs the throw and dash yields. */
  static void join(PairAbility<?> ability) {
    if (HOLDERS.add(ability) && HOLDERS.size() == 1) {
      AxeThrow.yieldTo(OWNER, AxesAgilityInput::throwYields);
      AgilityDash.yieldTo(OWNER, AxesAgilityInput::dashYields);
    }
  }

  /** Takes {@code ability} out; the last one out removes both yields. */
  static void leave(PairAbility<?> ability) {
    if (HOLDERS.remove(ability) && HOLDERS.isEmpty()) {
      AxeThrow.yieldTo(OWNER, null);
      AgilityDash.yieldTo(OWNER, null);
    }
  }

  /** Whether the player works any ability under the rule. */
  static boolean active(PlayerRef player) {
    for (PairAbility<?> ability : HOLDERS) {
      if (ability.getActiveLevel(player) > 0) {
        return true;
      }
    }
    return false;
  }

  static boolean holdsAxe(PlayerRef player) {
    return AxesKit.countsAsAxe(player, player.inventory().mainHand());
  }

  /**
   * The dash gives way to a sneaking click. Where the dash is a predicted kernel the predicate holds whenever an axe is
   * out, so the kernel's yieldSneak tuning is set and the client refuses the sneaking press itself. The throw runs first
   * and takes the axe out of the hand, so an axe that left it this moment still counts as held.
   */
  static boolean dashYields(PlayerRef player) {
    if (!active(player)) {
      return false;
    }
    if (player.isSneaking()) {
      return holdsAxe(player) || AxesKit.justThrown(player) != null;
    }
    return MotionGrant.live() && holdsAxe(player);
  }

  /** The throw gives way to a plain click in the air that will dash. */
  static boolean throwYields(PlayerRef player) {
    return !player.isOnGround() && !player.isSneaking() && active(player) && dashReady(player);
  }

  /**
   * Whether a plain click now starts a dash: Skyrunner's when held (a charge left, not latched to a wall), else Air
   * Dash's (a charge left this airtime, its trigger left at any click), with food to spend.
   */
  static boolean dashReady(PlayerRef player) {
    if (!AgilityDash.eligible(player) || player.foodLevel() <= 0 || AgilityDash.direction(player) == null) {
      return false;
    }
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky != null && sky.getActiveLevel(player) > 0) {
      return sky.charges.getOrDefault(player.uuid(), 0) > 0 && !sky.latch.latched(player.uuid());
    }
    AgilityAirDash dash = PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class);
    int level = dash == null ? 0 : dash.getActiveLevel(player);
    if (level <= 0 || dash.preference(player, AgilityAirDash.TRIGGER) != AgilityAirDash.Trigger.ANY) {
      return false;
    }
    if (MotionGrant.live()) {
      return MotionGrant.of(AgilityMotionIds.KERNEL_AIR_DASH).state(player).charges() > 0;
    }
    Integer used = dash.chargesUsed.get(player.uuid());
    return used != null && used < dash.getMaxCharges(level);
  }

  /** A new main-hand item changes the predicted dash's yieldSneak, so both dash kernels are granted again. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    if (!MotionGrant.live() || !active(player)) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      AgilityAirDash dash = PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class);
      if (dash != null) {
        dash.regrant(player);
      }
      Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
      if (sky != null) {
        sky.regrant(player);
      }
    }, 1);
  }

  @Handle
  public void on(AdaptStoppingEvent e) {
    HOLDERS.clear();
    AxeThrow.yieldTo(OWNER, null);
    AgilityDash.yieldTo(OWNER, null);
  }
}
