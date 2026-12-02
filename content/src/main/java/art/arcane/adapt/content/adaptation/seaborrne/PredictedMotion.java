package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps a player's grant of a Nether or Seaborne movement kernel in step with their level, tuning and charges, sending
 * only what changed.
 */
public final class PredictedMotion {
  private static final Map<String, MotionTuning> GRANTED = new ConcurrentHashMap<>();
  private static final Map<String, Integer> CHARGED = new ConcurrentHashMap<>();

  static {
    MotionLedger.onReset(PredictedMotion.class, (Class<PredictedMotion> type, PlayerRef player) -> forget(player.uuid()));
  }

  private PredictedMotion() {
  }

  /** Whether movement kernels run on the client here. */
  public static boolean available() {
    return MotionLedger.port().available();
  }

  /** Grants {@code kernel} with {@code tuning}, or revokes it when {@code tuning} is null. */
  public static void sync(PlayerRef player, Id kernel, @Nullable MotionTuning tuning) {
    String key = key(player.uuid(), kernel);
    if (tuning == null) {
      if (GRANTED.remove(key) != null) {
        CHARGED.remove(key);
        MotionLedger.port().revoke(player, kernel);
      }
      return;
    }
    if (!Objects.equals(GRANTED.put(key, tuning), tuning)) {
      MotionLedger.port().grant(player, kernel, tuning);
    }
  }

  /** Sets the charges the client may spend on {@code kernel} when they changed. */
  public static void charges(PlayerRef player, Id kernel, int charges) {
    String key = key(player.uuid(), kernel);
    if (GRANTED.containsKey(key) && !Objects.equals(CHARGED.put(key, charges), charges)) {
      MotionLedger.port().charge(player, kernel, charges, 0);
    }
  }

  /** Arms one charge of a server-triggered kernel, granting it first when needed. */
  public static void arm(PlayerRef player, Id kernel, MotionTuning tuning) {
    sync(player, kernel, tuning);
    CHARGED.remove(key(player.uuid(), kernel));
    MotionLedger.port().charge(player, kernel, 1, 0);
  }

  public static void forget(UUID player) {
    String prefix = player + "|";
    GRANTED.keySet().removeIf((String key) -> key.startsWith(prefix));
    CHARGED.keySet().removeIf((String key) -> key.startsWith(prefix));
  }

  private static String key(UUID player, Id kernel) {
    return player + "|" + kernel;
  }
}
