package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** A slab of smooth basalt laid on lava for players who are sent no crust cue. */
final class NetherCrustRig {
  static final Id BASALT = Id.minecraft("smooth_basalt");
  static final double THICK = 0.06D;
  static final int SINK_TICKS = 6;
  private static final Vec3 PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private static final int HELD_TICKS = 20 * 60 * 10;

  private final DisplayRig rig;
  private final @Nullable DisplayRef plate;
  private final Transform shown;

  private NetherCrustRig(DisplayRig rig, @Nullable DisplayRef plate, Transform shown) {
    this.rig = rig;
    this.plate = plate;
    this.shown = shown;
  }

  /** A footprint {@code size} wide at the feet, turned to their yaw, held {@code crustTicks} and then sunk. */
  static void step(ContentComponent owner, PlayerRef p, double size, int crustTicks) {
    NetherCrustRig crust = open(owner, p, p.location(), size, crustTicks + SINK_TICKS + 2, GearRigs.FALLBACK);
    if (crust != null) {
      crust.rig.later(crustTicks, crust::sink);
    }
  }

  /**
   * A plate {@code size} wide at {@code at} that holds until {@link #sink()}, for a footing whose cue is not attached;
   * null when it cannot be shown.
   */
  static @Nullable NetherCrustRig plate(ContentComponent owner, PlayerRef p, Loc at, double size) {
    return open(owner, p, at, size, HELD_TICKS, GearRigs.audience(false));
  }

  private static @Nullable NetherCrustRig open(ContentComponent owner, PlayerRef p, Loc at, double size, int lifetime,
                                               Predicate<PlayerRef> audience) {
    DisplayRig rig = DisplayRig.open(owner, at, 32D, lifetime, FxKind.AESTHETIC, p, audience);
    if (rig == null) {
      return null;
    }
    Transform pose = pose(at.yaw(), size);
    NetherCrustRig crust = new NetherCrustRig(rig, rig.block(BASALT, pose, null), pose);
    rig.reveal();
    return crust;
  }

  Loc anchor() {
    return rig.anchor();
  }

  /** Shrinks the slab away over {@link #SINK_TICKS} and closes the rig. */
  void sink() {
    if (rig.closed()) {
      return;
    }
    rig.pose(plate, new Transform(shown.translation().add(0D, -THICK, 0D), shown.leftRotation(), Vec3.ZERO, Quat.IDENTITY), SINK_TICKS);
    rig.later(SINK_TICKS + 1, rig::close);
  }

  /** A slab {@code size} wide and {@link #THICK} tall centred on the anchor's floor, turned to {@code yaw}. */
  static Transform pose(float yaw, double size) {
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) Math.toRadians(-yaw));
    return DisplayRig.pinned(new Vec3(0D, 0.005D, 0D), turn, new Vec3(size, THICK, size), PIVOT);
  }
}
