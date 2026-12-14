package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The core flying from the binder's hand into the golem's chest on an item display, sinking into it as it lands. When
 * the ritual breaks it turns back to the hand and shrinks away there.
 */
final class BindFlight {
  static final int ABSORB_TICKS = 4;
  static final int RETURN_TICKS = 8;
  static final double SIZE = 0.3D;
  private static final double ARC = 0.4D;
  private static final double CHEST = 0.55D;
  private static final double TURN = 0.3D;

  private final RigTimeline timeline;
  private final ItemDisplayRef core;
  private final Path path;

  private BindFlight(RigTimeline timeline, ItemDisplayRef core, Path path) {
    this.timeline = timeline;
    this.core = core;
    this.path = path;
  }

  /**
   * The core {@code item} leaving {@code hand} for the chest of a golem standing at {@code feet}, whose height eases
   * from {@code startHeight} to {@code endHeight} over the {@code ritualTicks} ritual; null when it cannot be shown.
   */
  static @Nullable BindFlight launch(ContentComponent owner, ItemRef item, Loc hand, Loc feet, double startHeight,
                                     double endHeight, int ritualTicks, int travelTicks, @Nullable PlayerRef cause) {
    Path path = new Path(feet.position().subtract(hand.position()), startHeight, endHeight, ritualTicks, travelTicks);
    DisplayRig rig = GolemRigs.open(owner, hand.withRotation(0F, 0F), path.length() + RETURN_TICKS + 10,
        FxKind.AESTHETIC, cause, GolemRigs::everyone);
    if (rig == null) {
      return null;
    }
    ItemDisplayRef core = rig.item(item.copyWithAmount(1), path.at(0), Billboard.FIXED, GolemRigs.LIT);
    if (core == null) {
      rig.close();
      return null;
    }
    RigTimeline timeline = RigTimeline.on(rig).length(path.length());
    timeline.motion(core, path::at);
    timeline.start();
    return new BindFlight(timeline, core, path);
  }

  /** The ritual broke: a core still in the air turns back to the hand, shrinking away as it goes. */
  void recall() {
    if (!timeline.running()) {
      return;
    }
    Transform from = path.at(timeline.tick());
    RigTimeline back = RigTimeline.on(timeline.rig()).length(RETURN_TICKS);
    back.motion(core, (int tick) -> Path.back(from, tick));
    timeline.cancelInto(back);
  }

  /** Where the core stands at each tick of its flight, from the anchor at the hand. */
  record Path(Vec3 toFeet, double startHeight, double endHeight, int ritualTicks, int travelTicks) {
    int length() {
      return travelTicks + ABSORB_TICKS;
    }

    Transform at(int tick) {
      double flown = Ease.IN_OUT_SINE.apply(tick / (double) Math.max(1, travelTicks));
      double shrunk = Ease.IN_OUT_SINE.apply(tick / (double) Math.max(1, ritualTicks));
      double chest = (startHeight + ((endHeight - startHeight) * shrunk)) * CHEST;
      Vec3 to = toFeet.add(new Vec3(0D, chest, 0D));
      Vec3 at = to.multiply(flown).add(new Vec3(0D, ARC * Math.sin(Math.PI * flown), 0D));
      double sink = tick <= travelTicks ? 0D : Ease.IN_QUAD.apply((tick - travelTicks) / (double) ABSORB_TICKS);
      return held(at, tick * TURN, SIZE * (1D - sink));
    }

    static Transform back(Transform from, int tick) {
      double left = 1D - Ease.IN_OUT_SINE.apply(tick / (double) RETURN_TICKS);
      return new Transform(from.translation().multiply(left), from.leftRotation(), from.scale().multiply(Math.max(0.0025D, left)),
          from.rightRotation());
    }

    private static Transform held(Vec3 at, double turn, double size) {
      double side = Math.max(0.001D, size);
      return new Transform(at, Quat.axisAngle(0F, 1F, 0F, (float) turn), new Vec3(side, side, side), Quat.IDENTITY);
    }
  }
}
