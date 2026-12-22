package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The look of a Clockwork Double: an iron torso, a clock for a head, display copies of the owner's worn crafted armor
 * and the echo weapon held at its right side. Display parts only, so no item stack exists to take.
 */
final class ClockworkBody {
  private static final Id CLOCK = Id.minecraft("clock");
  private static final Id TORSO = Id.minecraft("iron_block");
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET};
  private static final double[] ARMOR_HEIGHTS = {1.62D, 1.18D, 0.72D, 0.22D};
  private static final Vec3 TORSO_SIZE = new Vec3(0.45D, 0.7D, 0.25D);
  private static final double TORSO_BASE = 0.75D;
  private static final double HEAD_HEIGHT = 1.62D;
  private static final double HEAD_SCALE = 0.45D;
  private static final double ARMOR_SCALE = 0.6D;
  private static final double FORWARD = 0.15D;
  private static final double WEAPON_SCALE = 0.7D;
  private static final double WEAPON_SIDE = 0.4D;
  private static final double WEAPON_HEIGHT = 1.0D;
  private static final double WEAPON_REST_DEGREES = -30D;
  private static final double SWING_DEGREES = 80D;
  private static final int SWING_TICKS = 2;

  private final DisplayRig rig;
  private final @Nullable ItemDisplayRef weapon;
  private final double yaw;
  private final Quat facing;

  private ClockworkBody(DisplayRig rig, @Nullable ItemDisplayRef weapon, double yaw, Quat facing) {
    this.rig = rig;
    this.weapon = weapon;
    this.yaw = yaw;
    this.facing = facing;
  }

  /** The body standing at {@code feet} for {@code ticks}, seen within {@code reach}; null when no rig could open. */
  static @Nullable ClockworkBody open(ContentComponent owner, PlayerRef player, Loc feet, @Nullable ItemRef held,
                                      int ticks, double reach) {
    DisplayRig rig = DisplayRig.open(owner, feet, reach, ticks, FxKind.AESTHETIC, player, (PlayerRef viewer) -> true);
    if (rig == null) {
      return null;
    }
    double yaw = Math.toRadians(feet.yaw());
    Quat facing = Quat.axisAngle(0F, 1F, 0F, (float) -yaw);
    rig.block(TORSO, new Transform(turn(new Vec3(-TORSO_SIZE.x() / 2D, TORSO_BASE, -TORSO_SIZE.z() / 2D), yaw), facing,
        TORSO_SIZE, Quat.IDENTITY), null);
    rig.item(AdaptApi.platform().host().items().create(CLOCK, 1), new Transform(new Vec3(0D, HEAD_HEIGHT, 0D), facing,
        new Vec3(HEAD_SCALE, HEAD_SCALE, HEAD_SCALE), Quat.IDENTITY), Billboard.FIXED, null);
    for (int index = 0; index < ARMOR.length; index++) {
      ItemRef piece = player.inventory().armor(ARMOR[index]);
      if (piece != null && !piece.isEmpty() && Forging.craftedBy(piece, player)) {
        rig.item(piece.copyWithAmount(1), new Transform(turn(new Vec3(0D, ARMOR_HEIGHTS[index], FORWARD), yaw), facing,
            new Vec3(ARMOR_SCALE, ARMOR_SCALE, ARMOR_SCALE), Quat.IDENTITY), Billboard.FIXED, null);
      }
    }
    ItemDisplayRef weapon = held == null ? null
        : rig.item(held.copyWithAmount(1), weaponPose(yaw, facing, 0D), Billboard.FIXED, null);
    rig.reveal();
    return new ClockworkBody(rig, weapon, yaw, facing);
  }

  /** The weapon cuts down and comes back. */
  void swing() {
    if (weapon == null || rig.closed()) {
      return;
    }
    rig.pose(weapon, weaponPose(yaw, facing, SWING_DEGREES), SWING_TICKS);
    rig.later(SWING_TICKS, () -> rig.pose(weapon, weaponPose(yaw, facing, 0D), SWING_TICKS));
  }

  void close() {
    rig.close();
  }

  private static Transform weaponPose(double yaw, Quat facing, double swing) {
    Quat tilt = DisplayRig.multiply(facing, Quat.axisAngle(1F, 0F, 0F,
        (float) Math.toRadians(WEAPON_REST_DEGREES + swing)));
    return new Transform(turn(new Vec3(-WEAPON_SIDE, WEAPON_HEIGHT, FORWARD), yaw), tilt,
        new Vec3(WEAPON_SCALE, WEAPON_SCALE, WEAPON_SCALE), Quat.IDENTITY);
  }

  /** {@code local} (x to the left, z forward) turned to face {@code yaw}. */
  private static Vec3 turn(Vec3 local, double yaw) {
    double cos = Math.cos(-yaw);
    double sin = Math.sin(-yaw);
    return new Vec3(local.x() * cos + local.z() * sin, local.y(), -local.x() * sin + local.z() * cos);
  }
}
