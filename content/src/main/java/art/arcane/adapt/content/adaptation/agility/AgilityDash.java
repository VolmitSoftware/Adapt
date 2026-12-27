package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** The dash: a flat horizontal throw along the look direction with a little lift. */
public final class AgilityDash {
  private static final double AIR_KEEP = 0.91D;
  private static final double GROUND_KEEP = 0.6D * AIR_KEEP;
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;
  private static final Map<Id, Predicate<PlayerRef>> YIELDS = new ConcurrentHashMap<>();
  private static final Map<Id, Consumer<DashStart>> LISTENERS = new ConcurrentHashMap<>();
  private static final Map<UUID, Homing> HOMING = new ConcurrentHashMap<>();

  private AgilityDash() {
  }

  /** Airborne on foot in survival or adventure, not flying, gliding, swimming or climbing. */
  public static boolean eligible(PlayerRef p) {
    GameMode mode = p.gameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      return false;
    }

    return !p.isOnGround()
        && !p.isFlying()
        && !p.isGliding()
        && !p.isSwimming()
        && !p.isClimbing()
        && p.vehicle() == null;
  }

  /** The horizontal look direction, or null when looking straight up or down. */
  public static Vec3 direction(PlayerRef p) {
    Vec3 direction = p.location().direction().withY(0);
    return direction.lengthSquared() <= 1.0E-4D ? null : direction.normalize();
  }

  /**
   * Throws the player along {@code direction}. {@code force} is the airborne throw, which coasts about {@code force}
   * divided by 0.09 blocks; from the ground the player leaves with {@code upwardLift} and a throw scaled so friction
   * leaves the same distance.
   */
  public static void launch(Adaptation<?> owner, PlayerRef p, Vec3 direction, double force, double upwardLift) {
    if (p.isOnGround()) {
      double grounded = force * (1D / (1D - AIR_KEEP)) / groundCarry(upwardLift);
      p.setVelocity(new Vec3(direction.x() * grounded, upwardLift, direction.z() * grounded));
    } else {
      double liftedY = Math.max(p.velocity().y(), -0.15D) + upwardLift;
      p.setVelocity(new Vec3(direction.x() * force, liftedY, direction.z() * force));
    }
    p.setFallDistance(0F);

    AgilityAirDash.dashFx(owner, p, direction);
  }

  /**
   * Has Air Dash and Skyrunner's air dash give way to {@code owner} while {@code when} holds, before any charge or food
   * is spent; a null {@code when} ends it. Server path only: a predicted dash reads the kernel's yieldSneak tuning.
   */
  public static void yieldTo(Id owner, @Nullable Predicate<PlayerRef> when) {
    if (when == null) {
      YIELDS.remove(owner);
    } else {
      YIELDS.put(owner, when);
    }
  }

  /** Whether a dash about to start gives way to a {@link #yieldTo} owner. */
  public static boolean yielded(PlayerRef p) {
    if (YIELDS.isEmpty()) {
      return false;
    }
    for (Predicate<PlayerRef> when : YIELDS.values()) {
      if (when.test(p)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Calls {@code listener} on the player's thread as an Air Dash or Skyrunner air dash starts, from the server path and
   * the kernel act alike; replaces {@code owner}'s earlier listener.
   */
  public static void onDash(Id owner, Consumer<DashStart> listener) {
    LISTENERS.put(owner, listener);
  }

  /** Retire this instance's callback without removing a replacement under the same id. */
  public static void removeDashListener(Id owner, Consumer<DashStart> listener) {
    LISTENERS.remove(owner, listener);
  }

  /** Reports a dash that started along {@code direction}; Air Dash and Skyrunner call it. */
  public static void dashed(PlayerRef p, Vec3 direction, boolean skyrunner) {
    if (LISTENERS.isEmpty()) {
      return;
    }
    DashStart start = new DashStart(p, direction, skyrunner, AdaptApi.clock().tick());
    for (Consumer<DashStart> listener : LISTENERS.values()) {
      AdaptApi.scheduler().runEntity(p, () -> listener.accept(start));
    }
  }

  /**
   * Spends one mid-air charge: Skyrunner's when the player holds it, else one Air Dash charge; false when none is left.
   */
  public static boolean spendAirCharge(PlayerRef player) {
    Skyrunner sky = skyrunner(player);
    if (sky != null) {
      int left = sky.charges.getOrDefault(player.uuid(), 0);
      if (left <= 0) {
        return false;
      }
      sky.setCharges(player, left - 1, sky.getMidAirCharges(sky.getActiveLevel(player)));
      return true;
    }
    AgilityAirDash dash = airDash(player);
    return dash != null && dash.spendCharge(player);
  }

  /** Gives back one mid-air charge up to full: Skyrunner's when held, else Air Dash's; wall regains are untouched. */
  public static boolean refundAirCharge(PlayerRef player) {
    Skyrunner sky = skyrunner(player);
    if (sky != null) {
      return sky.refundCharge(player);
    }
    AgilityAirDash dash = airDash(player);
    return dash != null && dash.giveBackCharge(player);
  }

  /** Adjusts the player's held Skyrunner charges after a {@link Skyrunner#chargeSource} changed what it gives them. */
  public static void extraChargesChanged(PlayerRef player) {
    Skyrunner sky = skyrunner(player);
    if (sky != null) {
      sky.recountSources(player);
    }
  }

  private static @Nullable Skyrunner skyrunner(PlayerRef player) {
    Skyrunner sky = AdaptApi.content().adaptation(Skyrunner.ID).filter(Skyrunner.class::isInstance)
        .map(Skyrunner.class::cast).orElse(null);
    return sky != null && sky.getActiveLevel(player) > 0 ? sky : null;
  }

  private static @Nullable AgilityAirDash airDash(PlayerRef player) {
    AgilityAirDash dash = AdaptApi.content().adaptation(AgilityAirDash.ID).filter(AgilityAirDash.class::isInstance)
        .map(AgilityAirDash.class::cast).orElse(null);
    return dash != null && dash.getActiveLevel(player) > 0 ? dash : null;
  }

  /**
   * Curves the player's next predicted Air Dash or Skyrunner dash onto {@code homing}'s target; null ends it. Both dash
   * kernels are granted again at once, so call it again as the target moves. The server dash is not steered.
   */
  public static void homeOn(PlayerRef player, @Nullable Homing homing) {
    if (homing == null) {
      if (HOMING.remove(player.uuid()) == null) {
        return;
      }
    } else {
      HOMING.put(player.uuid(), homing);
    }
    AgilityAirDash dash = airDash(player);
    if (dash != null) {
      dash.regrant(player);
    }
    Skyrunner sky = skyrunner(player);
    if (sky != null) {
      sky.regrant(player);
    }
  }

  /** Adds the player's homing tuning to a dash kernel's scalars; nothing when no homing is set. */
  public static void homingScalars(PlayerRef player, Map<String, Double> scalars) {
    Homing homing = HOMING.isEmpty() ? null : HOMING.get(player.uuid());
    if (homing == null) {
      return;
    }
    scalars.put("homeX", homing.target().x());
    scalars.put("homeZ", homing.target().z());
    scalars.put("homeTurn", homing.turnRadians());
    scalars.put("homeReach", homing.reach());
    scalars.put("homeTicks", (double) homing.ticks());
  }

  static void forget(UUID player) {
    HOMING.remove(player);
  }

  /**
   * A dash's homing: {@code target} is steered toward on the flat, at most {@code turnRadians} a tick, until the body is
   * within {@code reach} of it, hits a solid block, lands or {@code ticks} pass.
   */
  public record Homing(Vec3 target, double turnRadians, double reach, int ticks) {
  }

  /** A dash that just started; {@code tick} is the server tick. */
  public record DashStart(PlayerRef player, Vec3 direction, boolean skyrunner, long tick) {
  }

  /** Blocks a one block per tick throw from flat ground covers with no key held, stepped like the client moves it. */
  static double groundCarry(double lift) {
    double speed = 1D;
    double vertical = Math.max(0D, lift);
    double height = 0D;
    boolean grounded = true;
    double carry = 0D;
    while (speed > 1.0E-4D) {
      carry += speed;
      speed *= grounded ? GROUND_KEEP : AIR_KEEP;
      height += vertical;
      grounded = height <= 0D;
      vertical = grounded ? 0D : (vertical - GRAVITY) * DRAG;
      height = Math.max(0D, height);
    }
    return carry;
  }
}
