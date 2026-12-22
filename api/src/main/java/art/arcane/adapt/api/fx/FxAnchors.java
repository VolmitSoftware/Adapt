package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/**
 * Server anchors for effects that must stay out of the actor's face: the side of a player's hand and the point where
 * a blow lands on a body. Use these instead of {@code eyeLocation()} for anything a player sees of their own action.
 */
@ApiStatus.Experimental
public final class FxAnchors {
  /** Height of the hand point above the feet. */
  public static final double HAND_HEIGHT = 1.0D;
  /** Distance of the hand point from the body's centre line, toward that hand. */
  public static final double HAND_SIDE = 0.35D;
  /** Distance of the hand point ahead of the body, on the level heading. */
  public static final double HAND_FORWARD = 0.5D;
  /** Height of a held shield's centre above the feet. */
  public static final double SHIELD_HEIGHT = 1.15D;
  /** Distance of a held shield from the body's centre line, toward the hand holding it. */
  public static final double SHIELD_SIDE = 0.25D;
  /** Distance of a held shield ahead of the body, on the level heading. */
  public static final double SHIELD_FORWARD = 0.45D;
  /** Share of a body's height where a blow lands. */
  public static final double CONTACT_HEIGHT = 0.6D;

  private FxAnchors() {}

  /** Level unit vector from the body toward {@code hand}, from the player's yaw and main arm. */
  public static Vec3 side(PlayerRef player, Hand hand) {
    double yaw = Math.toRadians(player.location().yaw());
    double sign = hand == Hand.MAIN_HAND != player.leftHanded() ? 1D : -1D;
    return new Vec3(-Math.cos(yaw) * sign, 0D, -Math.sin(yaw) * sign);
  }

  /**
   * Offset of {@code hand}'s point from the player's feet: {@link #HAND_HEIGHT} up, {@link #HAND_SIDE} toward the hand
   * and {@link #HAND_FORWARD} ahead on the level heading. Pitch does not move it. For frames of a timeline that follows
   * the player.
   */
  public static Vec3 handOffset(PlayerRef player, Hand hand) {
    float yaw = player.location().yaw();
    return Vec3.fromRotation(yaw, 0F).multiply(HAND_FORWARD).add(side(player, hand).multiply(HAND_SIDE))
        .add(0D, HAND_HEIGHT, 0D);
  }

  /** The world point of {@link #handOffset}, facing the player's level heading. */
  public static Loc hand(PlayerRef player, Hand hand) {
    Loc feet = player.location();
    return feet.add(handOffset(player, hand)).withRotation(feet.yaw(), 0F);
  }

  /**
   * The centre of a shield held in {@code hand}, usually {@link Hand#OFF_HAND}: {@link #SHIELD_HEIGHT} up,
   * {@link #SHIELD_SIDE} toward that hand and {@link #SHIELD_FORWARD} ahead, facing the player's level heading.
   */
  public static Loc shield(PlayerRef player, Hand hand) {
    Loc feet = player.location();
    Vec3 offset = Vec3.fromRotation(feet.yaw(), 0F).multiply(SHIELD_FORWARD).add(side(player, hand).multiply(SHIELD_SIDE))
        .add(0D, SHIELD_HEIGHT, 0D);
    return feet.add(offset).withRotation(feet.yaw(), 0F);
  }

  /**
   * Where a blow from {@code from} lands on {@code target}: {@link #CONTACT_HEIGHT} of its height above its feet, on the
   * side of its body facing {@code from}. An actor straight above touches the middle of the body, and one standing
   * inside the body's width touches where it stands.
   */
  public static Loc contact(EntityRef target, Loc from) {
    Loc feet = target.location();
    double dx = from.x() - feet.x();
    double dz = from.z() - feet.z();
    double reach = Math.sqrt(dx * dx + dz * dz);
    double step = reach < 1E-6D ? 0D : Math.min(target.width() * 0.5D, reach) / reach;
    return feet.withPosition(new Vec3(feet.x() + dx * step, feet.y() + target.height() * CONTACT_HEIGHT,
        feet.z() + dz * step));
  }
}
