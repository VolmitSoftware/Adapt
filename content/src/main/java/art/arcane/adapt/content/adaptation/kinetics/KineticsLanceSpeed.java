package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The speed a spear hit is scored at on a platform that runs kernels: the speed the client reported with the attack,
 * held to an envelope around the speed the server tracked.
 */
public final class KineticsLanceSpeed {
  private static final Id LISTENER = Id.adapt("kinetics/lance_speed");
  private static final long FRESH_TICKS = 10L;
  private static final double ENVELOPE_SCALE = 1.5D;
  private static final double ENVELOPE_SLACK = 0.15D;
  private static final Map<UUID, Report> REPORTS = new ConcurrentHashMap<>();
  private static final MotionGrant KERNEL = MotionGrant.of(KineticsMotionIds.KERNEL_CHARGE_REPORT);

  static {
    MotionLedger.onReset(REPORTS, (Map<UUID, Report> reports, PlayerRef player) -> reports.remove(player.uuid()));
    KERNEL.onAct(LISTENER, (PlayerRef player, MotionResult result) -> {
      if (result.velocity() != null) {
        REPORTS.put(player.uuid(), new Report(KineticsChargeLance.horizontalSpeed(result.velocity().x(),
            result.velocity().z()), AdaptApi.clock().tick()));
      }
    });
  }

  private KineticsLanceSpeed() {
  }

  private record Report(double speed, long tick) {
  }

  /** Grants the report kernel to {@code owner}'s holder at {@code level}, armed while a spear is in hand. */
  public static void grant(PlayerRef player, Id owner, int level) {
    KERNEL.sync(player, owner, MotionTuning.ofLevel(level));
    KERNEL.arm(player, ItemKinds.isSpear(player.inventory().mainHand()));
  }

  public static void withdraw(Id owner) {
    KERNEL.clear(owner);
  }

  public static boolean hasGrants() {
    return KERNEL.hasGrants();
  }

  /** The speed to score; {@code tracked} when no fresh report exists or kernels do not run. */
  public static double speed(PlayerRef player, double tracked) {
    if (!MotionGrant.live()) {
      return tracked;
    }
    Report report = REPORTS.remove(player.uuid());
    if (report == null || AdaptApi.clock().tick() - report.tick() > FRESH_TICKS) {
      return tracked;
    }
    return Math.min(report.speed(), (tracked * ENVELOPE_SCALE) + ENVELOPE_SLACK);
  }
}
