package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Grants the Axes and Pickaxes movement kernels on the modded path, sending a tuning only when it changed. */
public final class AxeMotion {
  private static final Map<String, MotionTuning> GRANTED = new ConcurrentHashMap<>();
  private static final Map<String, Integer> CHARGES = new ConcurrentHashMap<>();

  static {
    MotionLedger.onReset(AxeMotion.class, (Class<AxeMotion> type, PlayerRef player) -> forget(player.uuid()));
  }

  private AxeMotion() {
  }

  /** Whether movement kernels run on this platform; when false the caller keeps its velocity code. */
  public static boolean available() {
    return MotionLedger.port().available();
  }

  /** Lets the player use {@code kernel} with {@code tuning}; false where kernels do not run. */
  public static boolean grant(PlayerRef player, Id kernel, MotionTuning tuning) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return false;
    }
    String key = key(player.uuid(), kernel);
    if (!tuning.equals(GRANTED.put(key, tuning))) {
      port.grant(player, kernel, tuning);
    }
    return true;
  }

  /** Sets the kernel's charges, sending only a change. */
  public static void charge(PlayerRef player, Id kernel, int charges) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return;
    }
    Integer previous = CHARGES.put(key(player.uuid(), kernel), charges);
    if (previous == null || previous != charges) {
      port.charge(player, kernel, charges, 0);
    }
  }

  public static void revoke(PlayerRef player, Id kernel) {
    String key = key(player.uuid(), kernel);
    CHARGES.remove(key);
    if (GRANTED.remove(key) != null) {
      MotionLedger.port().revoke(player, kernel);
    }
  }

  /** Forgets every grant of a player who left. */
  public static void forget(UUID player) {
    String prefix = player + "|";
    GRANTED.keySet().removeIf((String key) -> key.startsWith(prefix));
    CHARGES.keySet().removeIf((String key) -> key.startsWith(prefix));
  }

  private static String key(UUID player, Id kernel) {
    return player + "|" + kernel;
  }
}
