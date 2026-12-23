package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

/**
 * Display forms of the movement and fist looks for players whose client does not draw cues: a wind burst of glass
 * petals, a glass afterimage, ground cracks, a struck-hit star, a swept arc and armour plates. Each builds nothing on a
 * server whose clients all draw cues.
 */
public final class MotionRigs {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 FLOOR = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 START = new Vec3(0D, 0.5D, 0.5D);
  private static final Id CRACK = Id.minecraft("black_concrete");
  private static final Id GHOST = Id.minecraft("ice");
  private static final double REACH = 40D;
  private static final double PETAL_DEPTH = 0.4D;
  /** The afterimage's parts: centre right, up and forward of the feet, then width, height and depth. */
  private static final double[][] BODY = {
      {0D, 1.73D, 0D, 0.44D, 0.44D, 0.44D},
      {0D, 1.13D, 0D, 0.46D, 0.72D, 0.23D},
      {0.34D, 1.12D, 0D, 0.2D, 0.7D, 0.2D},
      {-0.34D, 1.12D, 0D, 0.2D, 0.7D, 0.2D},
      {0.115D, 0.38D, 0D, 0.22D, 0.74D, 0.22D},
      {-0.115D, 0.38D, 0D, 0.22D, 0.74D, 0.22D}};

  private MotionRigs() {
  }

  /** A ring of glass petals leaning out of {@code center} that blows out from {@code from} to {@code to} and lies flat. */
  public static void gust(ContentComponent owner, Loc center, double from, double to, int ticks, Rgb color, FxKind kind,
                          @Nullable PlayerRef cause) {
    gust(owner, center, from, to, ticks, color, kind, cause, DisplayRig::fallbackViewer);
  }

  /** As {@link #gust(ContentComponent, Loc, double, double, int, Rgb, FxKind, PlayerRef)}, for {@code audience}. */
  public static void gust(ContentComponent owner, Loc center, double from, double to, int ticks, Rgb color, FxKind kind,
                          @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    DisplayRig rig = open(owner, center, Math.max(from, to), ticks, kind, cause, audience);
    if (rig == null) {
      return;
    }
    int life = Math.max(4, ticks);
    double wide = Math.max(Math.max(from, to), 0.3D);
    int count = Math.max(8, Math.min(24, (int) Math.round(Math.PI * 2D * wide / 0.6D)));
    Id glass = Looks.glass(color);
    List<BlockDisplayRef> petals = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      BlockDisplayRef petal = rig.block(glass, petal(index, count, Math.max(0.15D, from), 35D, 1D), LIT);
      if (petal != null) {
        petals.add(petal);
      }
    }
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < petals.size(); index++) {
        rig.pose(petals.get(index), petal(index, count, Math.max(0.15D, to), 5D, 0.08D), life);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** A glass body standing at {@code feet} facing {@code yaw}, drifting by {@code drift} as it thins away. */
  public static void afterimage(ContentComponent owner, Loc feet, float yaw, Vec3 drift, Rgb color, int ticks, FxKind kind,
                                @Nullable PlayerRef cause) {
    DisplayRig rig = open(owner, feet, 2D, ticks, kind, cause);
    if (rig == null) {
      return;
    }
    int life = Math.max(4, ticks);
    double radians = Math.toRadians(yaw);
    Vec3 forward = new Vec3(-Math.sin(radians), 0D, Math.cos(radians));
    Vec3 right = new Vec3(Math.cos(radians), 0D, Math.sin(radians));
    Quat facing = DisplayRig.basis(right, Vec3.UP, forward);
    Id glass = Looks.glass(color);
    Id body = glass.path().startsWith("white") || glass.path().startsWith("light_gray") ? GHOST : glass;
    List<BlockDisplayRef> parts = new ArrayList<>(BODY.length);
    for (double[] part : BODY) {
      BlockDisplayRef block = rig.block(body, limb(part, right, forward, facing, Vec3.ZERO, 1D), LIT);
      if (block != null) {
        parts.add(block);
      }
    }
    rig.reveal();
    rig.later(3, () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), limb(BODY[index], right, forward, facing, drift, 0.12D), life - 2);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** Dark fissures that split out from {@code ground} to {@code radius}, hold, then close up; fixed per place. */
  public static void crack(ContentComponent owner, Loc ground, double radius, int ticks, FxKind kind, @Nullable PlayerRef cause) {
    DisplayRig rig = open(owner, ground, radius, ticks, kind, cause);
    if (rig == null) {
      return;
    }
    int life = Math.max(8, ticks);
    Random random = new Random(ground.blockX() * 341873128712L + ground.blockZ() * 132897987541L + ground.blockY());
    int spokes = radius > 1.2D ? 8 : 6;
    double turn = random.nextDouble() * Math.PI * 2D;
    List<BlockDisplayRef> cuts = new ArrayList<>();
    List<Transform> open = new ArrayList<>();
    List<Transform> shut = new ArrayList<>();
    for (int spoke = 0; spoke < spokes; spoke++) {
      double angle = turn + (Math.PI * 2D * spoke / spokes) + (random.nextDouble() - 0.5D) * 0.5D;
      double reach = radius * (0.6D + 0.4D * random.nextDouble());
      int joints = reach > 1D ? 3 : 2;
      Vec3 at = Vec3.ZERO;
      for (int joint = 0; joint < joints; joint++) {
        double bend = angle + (random.nextDouble() - 0.5D) * 0.7D;
        Vec3 along = new Vec3(Math.cos(bend), 0D, Math.sin(bend));
        double length = reach / joints;
        double width = 0.07D * (1D - 0.25D * joint);
        BlockDisplayRef cut = rig.block(CRACK, cut(at, along, 0.02D, width), null);
        if (cut != null) {
          cuts.add(cut);
          open.add(cut(at, along, length, width));
          shut.add(cut(at, along, length, 0.002D));
        }
        at = at.add(along.multiply(length));
      }
    }
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < cuts.size(); index++) {
        rig.pose(cuts.get(index), open.get(index), 2);
      }
    });
    int fade = Math.min(8, life / 3);
    rig.later(life - fade, () -> {
      for (int index = 0; index < cuts.size(); index++) {
        rig.pose(cuts.get(index), shut.get(index), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** A star of glass bars that bursts out of {@code at} to {@code size} and shrinks away. */
  public static void impact(ContentComponent owner, Loc at, double size, Rgb color, int ticks, FxKind kind,
                            @Nullable PlayerRef cause) {
    DisplayRig rig = open(owner, at, size, ticks, kind, cause);
    if (rig == null) {
      return;
    }
    int life = Math.max(4, ticks);
    double tilt = (at.blockX() * 31 + at.blockZ() * 17) % 90;
    Quat spin = Quat.axisAngle(0F, 1F, 0F, (float) Math.toRadians(tilt));
    Vec3[] rays = {new Vec3(1D, 0D, 0D), new Vec3(0D, 1D, 0D), new Vec3(0D, 0D, 1D), new Vec3(1D, 1D, 1D).normalize(),
        new Vec3(1D, -1D, 1D).normalize(), new Vec3(-1D, 1D, 1D).normalize()};
    Id glass = Looks.glass(color);
    List<BlockDisplayRef> bars = new ArrayList<>(rays.length);
    List<Vec3> axes = new ArrayList<>(rays.length);
    for (Vec3 ray : rays) {
      Vec3 axis = DisplayRig.rotate(spin, ray);
      BlockDisplayRef bar = rig.block(glass, bar(axis, 0.1D, 0.08D), LIT);
      if (bar != null) {
        bars.add(bar);
        axes.add(axis);
      }
    }
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < bars.size(); index++) {
        rig.pose(bars.get(index), bar(axes.get(index), size * (index < 3 ? 1D : 0.65D), 0.08D), 1);
      }
    });
    rig.later(4, () -> {
      for (int index = 0; index < bars.size(); index++) {
        rig.pose(bars.get(index), bar(axes.get(index), size * 1.15D, 0.005D), life - 3);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** A level crescent of glass swung round {@code center} across {@code span} degrees centred on {@code facing}. */
  public static void sweep(ContentComponent owner, Loc center, Vec3 facing, double radius, double span, Rgb color, int ticks,
                           FxKind kind, @Nullable PlayerRef cause) {
    DisplayRig rig = open(owner, center, radius, ticks, kind, cause);
    if (rig == null) {
      return;
    }
    int life = Math.max(5, ticks);
    double total = Math.toRadians(Math.max(20D, Math.min(360D, span)));
    double middle = Math.atan2(facing.z(), facing.x());
    double r = Math.max(0.4D, radius);
    int count = Math.max(4, Math.min(20, (int) Math.round(total * r / 0.35D)));
    double depth = Math.min(0.6D, Math.max(0.25D, r * 0.3D));
    Id glass = Looks.glass(color);
    List<BlockDisplayRef> slabs = new ArrayList<>(count);
    List<Double> angles = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      double angle = middle - total * 0.5D + total * (index + 0.5D) / count;
      BlockDisplayRef slab = rig.block(glass, arcSlab(angle, total / count, r, depth, 0.02D), LIT);
      if (slab != null) {
        slabs.add(slab);
        angles.add(angle);
      }
    }
    rig.reveal();
    for (int index = 0; index < slabs.size(); index++) {
      BlockDisplayRef slab = slabs.get(index);
      double angle = angles.get(index);
      int delay = 2 + (index * 3) / Math.max(1, slabs.size());
      rig.later(delay, () -> rig.pose(slab, arcSlab(angle, total / count, r, depth, 1D), 1));
    }
    int fade = Math.max(3, life / 2);
    rig.later(life - fade, () -> {
      for (int index = 0; index < slabs.size(); index++) {
        rig.pose(slabs.get(index), arcSlab(angles.get(index), total / count, r + 0.3D, depth * 0.3D, 0.02D), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** Four plates of {@code block} round the body: closing onto it, or with {@code shed} flying off it. */
  public static void plating(ContentComponent owner, Loc feet, Id block, boolean shed, int ticks, FxKind kind,
                             @Nullable PlayerRef cause) {
    DisplayRig rig = open(owner, feet, 2D, ticks, kind, cause);
    if (rig == null) {
      return;
    }
    int life = Math.max(8, ticks);
    double near = 0.36D;
    double far = 1.0D;
    List<BlockDisplayRef> plates = new ArrayList<>(4);
    for (int index = 0; index < 4; index++) {
      BlockDisplayRef plate = rig.block(block, plate(index, shed ? near : far, 0D, shed ? 1D : 0.3D), null);
      if (plate != null) {
        plates.add(plate);
      }
    }
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < plates.size(); index++) {
        rig.pose(plates.get(index), shed ? plate(index, far + 0.2D, -0.4D, 0.5D) : plate(index, near, 0D, 1D), shed ? life - 2 : 4);
      }
    });
    if (!shed) {
      rig.later(life - 5, () -> {
        for (int index = 0; index < plates.size(); index++) {
          rig.pose(plates.get(index), plate(index, near - 0.05D, 0D, 0.02D), 5);
        }
      });
    }
    rig.later(life + 2, rig::close);
  }

  private static @Nullable DisplayRig open(ContentComponent owner, Loc at, double size, int ticks, FxKind kind,
                                           @Nullable PlayerRef cause) {
    return open(owner, at, size, ticks, kind, cause, DisplayRig::fallbackViewer);
  }

  private static @Nullable DisplayRig open(ContentComponent owner, Loc at, double size, int ticks, FxKind kind,
                                           @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    if (Declarations.registered() || at == null || at.world() == null) {
      return null;
    }
    return DisplayRig.open(owner, at, REACH + size, Math.max(4, ticks) + 8, kind, cause, audience);
  }

  /** Petal {@code index} of {@code count}, its outer edge at {@code radius}, leaning out {@code lean} degrees. */
  private static Transform petal(int index, int count, double radius, double lean, double size) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    double tilt = Math.toRadians(lean);
    Vec3 up = Vec3.UP.multiply(Math.cos(tilt)).subtract(out.multiply(Math.sin(tilt)));
    double depth = PETAL_DEPTH * Math.max(0.3D, size) * SurfaceProfile.GUST.height(index);
    double arc = (Math.PI * 2D * radius) / count;
    Vec3 at = out.multiply(Math.max(0.05D, radius - depth * 0.5D)).add(0D, 0.06D, 0D);
    Quat rotation = DisplayRig.basis(along, up, along.cross(up));
    return DisplayRig.pinned(at, rotation, new Vec3(arc * (1 - SurfaceProfile.GUST.gap()), 0.02D + 0.03D * size, depth), FLOOR);
  }

  /** One part of the afterimage, moved by {@code drift} and pinched to {@code share} of its width and depth. */
  private static Transform limb(double[] part, Vec3 right, Vec3 forward, Quat facing, Vec3 drift, double share) {
    Vec3 at = right.multiply(part[0]).add(0D, part[1], 0D).add(forward.multiply(part[2])).add(drift);
    return DisplayRig.pinned(at, facing, new Vec3(part[3] * share, part[4] * (0.6D + 0.4D * share), part[5] * share), CENTRE);
  }

  /** A flat cut lying on the ground from {@code at} along {@code along}. */
  private static Transform cut(Vec3 at, Vec3 along, double length, double width) {
    Quat rotation = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
    return DisplayRig.pinned(at.add(0D, 0.012D, 0D), rotation, new Vec3(length, 0.008D, width), START);
  }

  /** A bar through the centre along {@code axis}. */
  private static Transform bar(Vec3 axis, double length, double width) {
    Vec3 side = Math.abs(axis.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : axis.cross(Vec3.UP).normalize();
    Vec3 third = side.cross(axis).normalize();
    Quat rotation = DisplayRig.basis(side, axis, third);
    return DisplayRig.pinned(Vec3.ZERO, rotation, new Vec3(width, length, width), CENTRE);
  }

  /** A flat slab of the crescent at {@code angle}, {@code width} radians wide, at {@code size} of full thickness. */
  private static Transform arcSlab(double angle, double width, double radius, double depth, double size) {
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    Quat rotation = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
    Vec3 at = out.multiply(Math.max(0.05D, radius - depth * 0.5D));
    return DisplayRig.pinned(at, rotation, new Vec3(radius * width * 1.02D, 0.02D + 0.05D * size, depth * Math.max(0.05D, size)),
        CENTRE);
  }

  /** Plate {@code index} of four standing round the body at {@code radius}, lifted {@code lift}, at {@code size}. */
  private static Transform plate(int index, double radius, double lift, double size) {
    double angle = Math.PI * 0.25D + Math.PI * 0.5D * index;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    Quat rotation = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
    Vec3 at = out.multiply(radius).add(0D, 0.95D + lift, 0D);
    return DisplayRig.pinned(at, rotation, new Vec3(0.5D * size, 1.1D * size, 0.07D), CENTRE);
  }
}
