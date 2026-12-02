package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Display-entity looks shared by golem effects: rings of glass panels, bars between two points and ground waves. */
public final class GolemRigs {
  public static final Id ANIMUS_GLASS = Id.minecraft("cyan_stained_glass");
  public static final Brightness LIT = new Brightness(15, 15);
  private static final double REACH = 48D;
  private static final Vec3 MIDDLE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 DOWN = new Vec3(0D, -1D, 0D);
  private static final Quat LEVEL = Quat.IDENTITY;
  private static final double GONE = 0.001D;

  private GolemRigs() {
  }

  /** Every viewer: for a look whose cue was never sent, so no client draws it itself. */
  public static boolean everyone(PlayerRef viewer) {
    return true;
  }

  /** A rig at {@code at} for {@code audience}, or null when it cannot be shown. */
  public static @Nullable DisplayRig open(ContentComponent owner, Loc at, int lifetimeTicks, FxKind kind,
                                          @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    return DisplayRig.open(owner, at, REACH, lifetimeTicks, kind, cause, audience);
  }

  /** A tilt that leans a level ring by {@code degrees} about the horizontal axis at {@code yawDegrees}. */
  public static Quat lean(double degrees, double yawDegrees) {
    double yaw = Math.toRadians(yawDegrees);
    return Quat.axisAngle((float) Math.cos(yaw), 0F, (float) Math.sin(yaw), (float) Math.toRadians(degrees));
  }

  /** A ring of {@code count} thin {@code block} panels in {@code rig}, posed by the caller step by step. */
  public static final class Hoop {
    private final DisplayRig rig;
    private final List<DisplayRef> panels;

    private Hoop(DisplayRig rig, List<DisplayRef> panels) {
      this.rig = rig;
      this.panels = panels;
    }

    /** A hoop of {@code count} panels shown at nothing; null when the rig has no room for any. */
    public static @Nullable Hoop of(DisplayRig rig, Id block, int count, @Nullable Brightness light) {
      List<DisplayRef> panels = new ArrayList<>(count);
      for (int index = 0; index < count; index++) {
        DisplayRef panel = rig.block(block, DisplayRig.pinned(Vec3.ZERO, LEVEL, new Vec3(GONE, GONE, GONE), MIDDLE), light);
        if (panel != null) {
          panels.add(panel);
        }
      }
      return panels.isEmpty() ? null : new Hoop(rig, panels);
    }

    /**
     * Sets the ring round {@code centre} (from the rig's anchor) at {@code radius}, its panels {@code tall} blocks high
     * and {@code thickness} thick, leaned by {@code tilt} and turned {@code spin} radians, eased over {@code ticks}.
     */
    public void pose(Vec3 centre, double radius, double tall, double thickness, Quat tilt, double spin, int ticks) {
      int count = panels.size();
      double width = 2D * Math.max(0D, radius) * Math.sin(Math.PI / Math.max(3, count)) * 1.04D;
      Vec3 size = width < GONE || tall < GONE ? new Vec3(GONE, GONE, GONE) : new Vec3(width, tall, Math.max(GONE, thickness));
      for (int index = 0; index < count; index++) {
        double angle = spin + (Math.PI * 2D * index) / count;
        Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
        Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
        Quat orient = DisplayRig.multiply(tilt, DisplayRig.basis(along, DOWN, out));
        Vec3 at = centre.add(DisplayRig.rotate(tilt, out.multiply(radius)));
        rig.pose(panels.get(index), DisplayRig.pinned(at, orient, size, MIDDLE), ticks);
      }
    }

    /** As {@link #pose}, lying flat: panels {@code wide} blocks across the ring and {@code thickness} high. */
    public void lay(Vec3 centre, double radius, double wide, double thickness, double spin, int ticks) {
      int count = panels.size();
      double width = 2D * Math.max(0D, radius) * Math.sin(Math.PI / Math.max(3, count)) * 1.04D;
      Vec3 size = width < GONE || wide < GONE ? new Vec3(GONE, GONE, GONE) : new Vec3(width, Math.max(GONE, thickness), wide);
      for (int index = 0; index < count; index++) {
        double angle = spin + (Math.PI * 2D * index) / count;
        Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
        Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
        Quat orient = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
        Vec3 at = centre.add(out.multiply(radius));
        rig.pose(panels.get(index), DisplayRig.pinned(at, orient, size, MIDDLE), ticks);
      }
    }
  }

  /** One small cube of {@code block} the caller moves about, turned on its corner like a gem. */
  public static final class Gem {
    private static final Quat CORNER = DisplayRig.multiply(Quat.axisAngle(0F, 1F, 0F, (float) (Math.PI / 4D)),
        Quat.axisAngle(1F, 0F, 0F, (float) Math.atan(1D / Math.sqrt(2D))));
    private final DisplayRig rig;
    private final DisplayRef part;

    private Gem(DisplayRig rig, DisplayRef part) {
      this.rig = rig;
      this.part = part;
    }

    public static @Nullable Gem of(DisplayRig rig, Id block, @Nullable Brightness light) {
      DisplayRef part = rig.block(block, DisplayRig.pinned(Vec3.ZERO, CORNER, new Vec3(GONE, GONE, GONE), MIDDLE), light);
      return part == null ? null : new Gem(rig, part);
    }

    /** Sets the gem at {@code at}, {@code size} blocks across and turned {@code spin} radians about the vertical. */
    public void pose(Vec3 at, double size, double spin, int ticks) {
      double side = Math.max(GONE, size);
      Quat turn = DisplayRig.multiply(Quat.axisAngle(0F, 1F, 0F, (float) spin), CORNER);
      rig.pose(part, DisplayRig.pinned(at, turn, new Vec3(side, side, side), MIDDLE), ticks);
    }
  }

  /**
   * A thin bar of {@code block} along {@code path} from {@code from} that snaps out and thins away over {@code ticks}:
   * the read of a throw, shot or hand-off between two points.
   */
  public static void beam(ContentComponent owner, Loc from, Vec3 path, Id block, double thickness, int ticks, FxKind kind,
                          @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    double length = path.length();
    if (length < 0.2D) {
      return;
    }
    DisplayRig rig = open(owner, from, ticks + 10, kind, cause, audience);
    if (rig == null) {
      return;
    }
    Vec3 along = path.multiply(1D / length);
    Vec3 side = Math.abs(along.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : along.cross(Vec3.UP).normalize();
    Vec3 up = side.cross(along);
    Quat orient = DisplayRig.basis(side, up, along);
    Vec3 middle = path.multiply(0.5D);
    DisplayRef bar = rig.block(block, DisplayRig.pinned(middle, orient, new Vec3(thickness, thickness, length * 0.2D), MIDDLE), LIT);
    if (bar == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(1, () -> rig.pose(bar, DisplayRig.pinned(middle, orient, new Vec3(thickness, thickness, length), MIDDLE), 2));
    rig.later(3, () -> rig.pose(bar, DisplayRig.pinned(path, orient, new Vec3(GONE, GONE, length * 0.1D), MIDDLE),
        Math.max(1, ticks - 3)));
    rig.later(ticks + 1, rig::close);
  }

  /**
   * A flat ring of {@code block} panels lying {@code lift} above {@code centre} that runs out from {@code from} to
   * {@code to} blocks and thins away as it goes.
   */
  public static void wave(ContentComponent owner, Loc centre, double lift, Id block, int count, double from, double to,
                          int ticks, FxKind kind, @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    DisplayRig rig = open(owner, centre, ticks + 10, kind, cause, audience);
    Hoop ring = rig == null ? null : Hoop.of(rig, block, count, LIT);
    if (ring == null) {
      if (rig != null) {
        rig.close();
      }
      return;
    }
    Vec3 at = new Vec3(0D, lift, 0D);
    ring.lay(at, from, 0.3D, 0.04D, 0D, 0);
    rig.reveal();
    int half = Math.max(1, ticks / 2);
    double middle = from + ((to - from) * 0.7D);
    rig.later(1, () -> ring.lay(at, middle, 0.24D, 0.03D, 0D, half));
    rig.later(1 + half, () -> ring.lay(at, to, 0D, 0D, 0D, ticks - half));
    rig.later(ticks + 2, rig::close);
  }
}
