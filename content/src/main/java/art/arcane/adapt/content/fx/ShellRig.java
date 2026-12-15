package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * A shell of display parts around a {@link DisplayRig}'s anchor that grows out from the centre, turns in groups
 * about their own axes while it holds, and shrinks back into the centre when it ends.
 */
public final class ShellRig {
  private static final double ROOT_TWO = Math.sqrt(2D);
  private static final double ROOT_THREE = Math.sqrt(3D);
  /** Square face distance over edge length of a rhombicuboctahedron. */
  private static final double SQUARE_DEPTH = (1D + ROOT_TWO) / 2D;
  private static final Vec3 PANEL_PIVOT = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 FOOT_PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private static final double GONE = 0.02D;

  private final DisplayRig rig;
  private final double radius;
  private final List<Part> parts = new ArrayList<>();
  private final List<Vec3> axes = new ArrayList<>();
  private final List<Double> rates = new ArrayList<>();
  private double[] spins = new double[0];
  private double size;
  private int stepTicks;
  private boolean ending;
  private @Nullable PackScene twin;
  private double twinEndSize = 1D;
  private int twinStepTicks = 10;

  public ShellRig(DisplayRig rig, double radius, double startSize) {
    this.rig = rig;
    this.radius = Math.max(0.25D, radius);
    this.size = startSize;
  }

  public DisplayRig rig() {
    return rig;
  }

  public double radius() {
    return radius;
  }

  /**
   * Ties {@code scene}, the same effect for pack viewers, to this shell: it starts, ends and closes with it, turning
   * every {@code stepTicks} and ending at {@code endSize} of its size.
   */
  public ShellRig twin(@Nullable PackScene scene, int stepTicks, double endSize) {
    this.twin = scene;
    this.twinStepTicks = stepTicks;
    this.twinEndSize = endSize;
    return this;
  }

  /** A group of parts turning {@code radiansPerStep} about {@code axis} each step; returns its index. */
  public int group(Vec3 axis, double radiansPerStep) {
    axes.add(axis.normalize());
    rates.add(radiansPerStep);
    spins = new double[axes.size()];
    return axes.size() - 1;
  }

  /**
   * A block part whose model point {@code pivot} sits at {@code centre} (in shell radii) turned by {@code orient},
   * {@code dimensions} blocks large at full size.
   */
  public void block(Id block, Vec3 centre, Quat orient, Vec3 dimensions, Vec3 pivot, int group,
                    @Nullable Brightness light) {
    Part part = new Part(centre, orient, dimensions, pivot, group);
    DisplayRef display = rig.block(block, pose(part), light);
    if (display != null) {
      parts.add(part.with(display));
    }
  }

  /** An item part centred on {@code centre} (in shell radii). */
  public void item(ItemRef item, Vec3 centre, Quat orient, Vec3 dimensions, int group, Billboard billboard,
                   @Nullable Brightness light) {
    Part part = new Part(centre, orient, dimensions, Vec3.ZERO, group);
    DisplayRef display = rig.item(item, pose(part), billboard, light);
    if (display != null) {
      parts.add(part.with(display));
    }
  }

  /** Shows the shell, grows it to full size over {@code growTicks}, then turns its groups every {@code stepTicks}. */
  public void start(int growTicks, int stepTicks) {
    this.stepTicks = Math.max(1, stepTicks);
    if (twin != null) {
      twin.start(growTicks, twinStepTicks);
    }
    rig.reveal();
    rig.later(2, () -> {
      if (ending) {
        return;
      }
      size = 1D;
      poseAll(growTicks);
      rig.later(Math.max(1, growTicks), this::step);
    });
  }

  /** Shrinks the shell into its centre over {@code ticks}, then removes it. */
  public void collapse(int ticks) {
    if (twin != null) {
      twin.end(ticks, twinEndSize);
    }
    if (ending || rig.closed()) {
      return;
    }
    ending = true;
    size = GONE;
    poseAll(ticks);
    rig.later(Math.max(1, ticks) + 1, rig::close);
  }

  public void close() {
    if (twin != null) {
      twin.close();
    }
    rig.close();
  }

  public boolean closed() {
    return rig.closed();
  }

  private void step() {
    if (ending) {
      return;
    }
    rig.reveal();
    for (int index = 0; index < spins.length; index++) {
      spins[index] = (spins[index] + rates.get(index)) % (Math.PI * 2D);
    }
    for (Part part : parts) {
      if (part.group() >= 0 && rates.get(part.group()) != 0D) {
        rig.pose(part.display(), pose(part), stepTicks);
      }
    }
    rig.later(stepTicks, this::step);
  }

  private void poseAll(int ticks) {
    for (Part part : parts) {
      rig.pose(part.display(), pose(part), ticks);
    }
  }

  private Transform pose(Part part) {
    Quat turn = part.group() < 0 || part.group() >= axes.size() ? Quat.IDENTITY : axisAngle(axes.get(part.group()),
        spins[part.group()]);
    Vec3 at = DisplayRig.rotate(turn, part.centre().multiply(radius * size));
    Quat rotation = DisplayRig.multiply(turn, part.orient());
    return DisplayRig.pinned(at, rotation, part.dimensions().multiply(size), part.pivot());
  }

  /**
   * The 18 square faces of a rhombicuboctahedron as thin {@code panel} slabs just inside the sphere, and, when
   * {@code accent} is set, a crystal standing out of each of its 8 triangular faces.
   */
  public void facets(Id panel, double thickness, int group, @Nullable Brightness panelLight, @Nullable Id accent,
                     @Nullable Brightness accentLight) {
    facets(panel, thickness, group, panelLight, accent, accentLight, 0.97D);
  }

  /** As {@link #facets(Id, double, int, Brightness, Id, Brightness)}, with the faces {@code depth} radii out. */
  public void facets(Id panel, double thickness, int group, @Nullable Brightness panelLight, @Nullable Id accent,
                     @Nullable Brightness accentLight, double depth) {
    double edge = (radius * depth) / SQUARE_DEPTH;
    Vec3 slab = new Vec3(edge * 0.94D, edge * 0.94D, thickness);
    for (Vec3[] face : squareFaces()) {
      Vec3 normal = face[0];
      Vec3 across = face[1];
      block(panel, normal.multiply(depth), DisplayRig.basis(across, normal.cross(across), normal), slab, PANEL_PIVOT,
          group, panelLight);
    }
    if (accent == null) {
      return;
    }
    double crystal = Math.min(edge * 0.5D, 2.2D);
    Vec3 crystalSize = new Vec3(crystal, crystal, crystal);
    for (int x = -1; x <= 1; x += 2) {
      for (int y = -1; y <= 1; y += 2) {
        for (int z = -1; z <= 1; z += 2) {
          Vec3 normal = new Vec3(x, y, z).multiply(1D / ROOT_THREE);
          Vec3 side = new Vec3(-z, 0D, x).normalize();
          block(accent, normal.multiply(depth), DisplayRig.basis(side, normal, side.cross(normal)), crystalSize,
              FOOT_PIVOT, group, accentLight);
        }
      }
    }
  }

  /**
   * A ring of {@code count} curved-looking slabs {@code height} blocks tall around the shell's equator, tilted by
   * {@code tilt}. Its group should turn about {@code tilt} applied to the up axis.
   */
  public void band(Id panel, int count, double height, double thickness, Quat tilt, int group,
                   @Nullable Brightness light) {
    double arc = (Math.PI * 2D * radius) / Math.max(3, count);
    Vec3 slab = new Vec3(arc * 1.02D, height, thickness);
    Vec3 down = new Vec3(0D, -1D, 0D);
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
      Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
      Quat orient = DisplayRig.multiply(tilt, DisplayRig.basis(along, down, out));
      block(panel, DisplayRig.rotate(tilt, out), orient, slab, PANEL_PIVOT, group, light);
    }
  }

  /** Each square face as its outward normal and one edge direction. */
  static List<Vec3[]> squareFaces() {
    List<Vec3[]> faces = new ArrayList<>(18);
    Vec3 x = new Vec3(1D, 0D, 0D);
    Vec3 y = new Vec3(0D, 1D, 0D);
    Vec3 z = new Vec3(0D, 0D, 1D);
    for (int sign = -1; sign <= 1; sign += 2) {
      faces.add(new Vec3[]{x.multiply(sign), y});
      faces.add(new Vec3[]{y.multiply(sign), z});
      faces.add(new Vec3[]{z.multiply(sign), y});
    }
    for (int a = -1; a <= 1; a += 2) {
      for (int b = -1; b <= 1; b += 2) {
        faces.add(new Vec3[]{new Vec3(a, b, 0D).multiply(1D / ROOT_TWO), z});
        faces.add(new Vec3[]{new Vec3(a, 0D, b).multiply(1D / ROOT_TWO), y});
        faces.add(new Vec3[]{new Vec3(0D, a, b).multiply(1D / ROOT_TWO), x});
      }
    }
    return faces;
  }

  private static Quat axisAngle(Vec3 axis, double radians) {
    return Quat.axisAngle((float) axis.x(), (float) axis.y(), (float) axis.z(), (float) radians);
  }

  private record Part(Vec3 centre, Quat orient, Vec3 dimensions, Vec3 pivot, int group, DisplayRef display) {
    private Part(Vec3 centre, Quat orient, Vec3 dimensions, Vec3 pivot, int group) {
      this(centre, orient, dimensions, pivot, group, null);
    }

    private Part with(DisplayRef shown) {
      return new Part(centre, orient, dimensions, pivot, group, shown);
    }
  }
}
