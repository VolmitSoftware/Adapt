package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The plain and pack tiers of the axe's thrown pieces: bark splinters, armour flakes and planks as block displays for
 * players without the pack, or pack parts for players with it, flung out from a point and dropped to the ground.
 */
public final class AxeShards {
  /** Ticks a piece takes to fly out and land. */
  public static final int FLY_TICKS = 6;
  private static final double REACH = 32D;
  private static final double SPREAD_DEGREES = 40D;

  private AxeShards() {
  }

  /**
   * {@code count} block displays of {@code block} at {@code scale} for plain viewers, leaving {@code at} along level
   * {@code away} within 40 degrees either side, each travelling {@code distance} out and {@code drop} down over
   * {@link #FLY_TICKS} with a turn; the rig closes at {@code closeTicks}.
   */
  public static void blocks(ContentComponent owner, @Nullable PlayerRef cause, Loc at, Vec3 away, Id block, int count,
                            Vec3 scale, double distance, double drop, int closeTicks) {
    if (count <= 0) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, at, REACH, closeTicks, FxKind.AESTHETIC, cause, PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    Vec3 pivot = new Vec3(0.5D, 0.5D, 0.5D);
    for (int index = 0; index < count; index++) {
      Vec3 out = direction(away, index, count);
      double spin = index * 1.3D;
      BlockDisplayRef part = rig.block(block, DisplayRig.pinned(Vec3.ZERO, turn(spin, 0D), scale, pivot), null);
      if (part == null) {
        continue;
      }
      Vec3 landed = out.multiply(distance).add(0D, -drop + scale.y() * 0.5D, 0D);
      rig.later(1, () -> rig.pose(part, DisplayRig.pinned(landed, turn(spin + 2.4D, Math.PI / 2D), scale, pivot), FLY_TICKS));
    }
    rig.reveal();
  }

  /**
   * {@code count} pack parts of {@code look} tinted {@code tint} at {@code size} for pack viewers, leaving {@code at}
   * along {@code away} as {@link #blocks} does, holding {@code holdTicks} on the ground and fading over
   * {@code fadeTicks}.
   */
  public static void pack(ContentComponent owner, @Nullable PlayerRef cause, Loc at, Vec3 away, PackLook look, Rgb tint,
                          int count, Vec3 size, double distance, double drop, int holdTicks, int fadeTicks) {
    if (count <= 0) {
      return;
    }
    PackScene scene = PackScene.open(owner, at, REACH, FLY_TICKS + holdTicks + fadeTicks + 4, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    int[] parts = new int[count];
    for (int index = 0; index < count; index++) {
      parts[index] = scene.part(look, tint, Vec3.ZERO, size, turn(index * 1.3D, 0D), 0D);
    }
    scene.show();
    scene.later(1, () -> {
      for (int index = 0; index < count; index++) {
        Vec3 out = direction(away, index, count);
        scene.move(parts[index], out.multiply(distance).add(0D, -drop + size.y() * 0.5D, 0D), size, FLY_TICKS);
      }
    });
    scene.later(FLY_TICKS + holdTicks, () -> scene.end(fadeTicks, 1D));
  }

  /** The level direction for piece {@code index} of {@code count}, fanned 40 degrees either side of {@code away}. */
  static Vec3 direction(Vec3 away, int index, int count) {
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    Vec3 base = flat.lengthSquared() < 1.0E-6D ? new Vec3(1D, 0D, 0D) : flat.normalize();
    double share = count <= 1 ? 0D : index / (count - 1D) * 2D - 1D;
    double angle = Math.toRadians(SPREAD_DEGREES * share);
    double cos = Math.cos(angle);
    double sin = Math.sin(angle);
    return new Vec3(base.x() * cos - base.z() * sin, 0D, base.x() * sin + base.z() * cos);
  }

  private static Quat turn(double yaw, double tip) {
    Quat spin = Quat.axisAngle(0F, 1F, 0F, (float) yaw);
    Quat lean = Quat.axisAngle(1F, 0F, 0F, (float) tip);
    return DisplayRig.multiply(spin, lean);
  }
}
