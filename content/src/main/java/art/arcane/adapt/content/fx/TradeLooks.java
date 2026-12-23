package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Random;
import java.util.function.Consumer;

/**
 * Looks for the trade skills: an enchanting glyph circle, a chip trail, an excavation heave, a discovery compass rose
 * and survey ping and a frame (blueprint, strap, planks, gem or band). A client that draws cues gets the
 * {@code adapt:look/*} cue; every other viewer gets the same look built from display parts. Each {@code *Rig} method
 * builds only the display form, for an effect whose own cue already draws it; fractures, chip bursts and gathers and
 * the soul crown exist only in that form.
 */
public final class TradeLooks {
  public static final Id GLYPHS = Id.adapt("look/glyphs");
  public static final Id CHIPS = Id.adapt("look/chips");
  public static final Id HEAVE = Id.adapt("look/heave");
  public static final Id ROSE = Id.adapt("look/rose");
  public static final Id PING = Id.adapt("look/ping");
  public static final Id FRAME = Id.adapt("look/frame");

  /** What a frame is made of. */
  public enum Frame {
    BLUEPRINT("blueprint", 4), STRAP("strap", 10), PLANKS("planks", 4), GEM("gem", 8), BAND("band", 10);

    private final String style;
    private final int sides;

    Frame(String style, int sides) {
      this.style = style;
      this.sides = sides;
    }
  }

  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 MIDDLE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 BASE = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 START = new Vec3(0.5D, 0.5D, 0D);
  private static final double REACH = 40D;
  private static final double GONE = 0.002D;
  private static final double GRAVITY = 0.045D;
  private static final double[][] MARKS = {{0.07D, 0.26D}, {0.2D, 0.2D}, {0.26D, 0.07D}, {0.12D, 0.22D}, {0.22D, 0.1D}};
  private static final Id CRACK = Id.minecraft("black_concrete");
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DIRT = Id.minecraft("dirt");

  private TradeLooks() {
  }

  /**
   * A circle of glyphs round {@code center} running from {@code radius} to {@code to} and rising {@code rise} over
   * {@code ticks}; {@code upright} stands it as a hoop. Null {@code color} takes the skill's.
   */
  public static void glyphs(ContentComponent owner, Loc center, double radius, double to, double rise, boolean upright,
                            int ticks, @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("radius", radius).number("to", to).number("rise", rise)
        .flag("upright", upright).build();
    play(owner, center, GLYPHS, args, kind, cause, (FxEmitter fx) -> glyphsRig(owner, center, radius, to, rise, upright,
        ticks, pick(color, fx), kind, cause));
  }

  /** {@code chips} chips of {@code block} flying from {@code from} to {@code to}. */
  public static void chips(ContentComponent owner, Loc from, Loc to, @Nullable Id block, int chips, int ticks, FxKind kind,
                           @Nullable PlayerRef cause) {
    FxArgs.Builder args = FxArgs.builder().integer("ticks", Math.max(4, ticks)).vector("to", to.position())
        .integer("chips", chips);
    if (block != null) {
      args.id("block", block);
    }
    play(owner, from, CHIPS, args.build(), kind, cause, (FxEmitter fx) -> chipsRig(owner, from, to, block, chips, ticks,
        kind, cause));
  }

  /** The ground round {@code center} heaving up in a ring of {@code block} that runs from {@code from} to {@code to}. */
  public static void heave(ContentComponent owner, Loc center, double from, double to, double height, @Nullable Id block,
                           int ticks, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs.Builder args = FxArgs.builder().integer("ticks", Math.max(2, ticks)).number("from", from)
        .number("radius", to).number("height", height);
    if (block != null) {
      args.id("block", block);
    }
    play(owner, center, HEAVE, args.build(), kind, cause, (FxEmitter fx) -> heaveRig(owner, center, from, to, height,
        block, ticks, kind, cause));
  }

  /** A compass rose on the ground at {@code center} that swings round to point at {@code yaw} radians. */
  public static void rose(ContentComponent owner, Loc center, double radius, double yaw, int ticks, @Nullable Rgb color,
                          FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("radius", radius).number("yaw", yaw).build();
    play(owner, center, ROSE, args, kind, cause, (FxEmitter fx) -> roseRig(owner, center, radius, yaw, ticks,
        pick(color, fx), kind, cause));
  }

  /** {@link #rose} as {@link Looks#gatherUncued} plays {@link Looks#gather}. */
  public static void roseUncued(ContentComponent owner, Loc center, double radius, double yaw, int ticks, Rgb color,
                                FxKind kind, @Nullable PlayerRef cause) {
    if (Looks.uncued(kind)) {
      rose(owner, center, radius, yaw, ticks, color, kind, cause);
    } else {
      roseRig(owner, center, radius, yaw, ticks, color, kind, cause);
    }
  }

  /** A compass bezel running over the ground from {@code from} to {@code to}. */
  public static void ping(ContentComponent owner, Loc center, double from, double to, int ticks, @Nullable Rgb color,
                          FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("from", from).number("radius", to).build();
    play(owner, center, PING, args, kind, cause, (FxEmitter fx) -> pingRig(owner, center, from, to, ticks,
        pick(color, fx), kind, cause));
  }

  /** {@link #ping} as {@link Looks#gatherUncued} plays {@link Looks#gather}. */
  public static void pingUncued(ContentComponent owner, Loc center, double from, double to, int ticks, Rgb color,
                                FxKind kind, @Nullable PlayerRef cause) {
    if (Looks.uncued(kind)) {
      ping(owner, center, from, to, ticks, color, kind, cause);
    } else {
      pingRig(owner, center, from, to, ticks, color, kind, cause);
    }
  }

  /**
   * A frame of {@code frame} facing {@code normal} round {@code center}, its sides closing from {@code from} to
   * {@code to} from the centre while it moves {@code rise} along the normal.
   */
  public static void frame(ContentComponent owner, Loc center, Vec3 normal, Frame frame, double from, double to,
                           double rise, int ticks, @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("from", from).number("radius", to).number("rise", rise)
        .vector("normal", normal).text("style", frame.style).build();
    play(owner, center, FRAME, args, kind, cause, (FxEmitter fx) -> frameRig(owner, center, normal, frame, from, to, rise,
        ticks, pick(color, fx), kind, cause));
  }

  /** {@link #frame} as {@link Looks#gatherUncued} plays {@link Looks#gather}. */
  public static void frameUncued(ContentComponent owner, Loc center, Vec3 normal, Frame frame, double from, double to,
                                 double rise, int ticks, @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    if (Looks.uncued(kind)) {
      frame(owner, center, normal, frame, from, to, rise, ticks, color, kind, cause);
    } else {
      frameRig(owner, center, normal, frame, from, to, rise, ticks, color, kind, cause);
    }
  }

  /** The block under {@code at}, or null over air. */
  public static @Nullable Id ground(Loc at) {
    if (at == null || at.world() == null) {
      return null;
    }
    BlockRef block = at.world().blockAt(at.add(0D, -0.5D, 0D));
    Id type = block == null ? null : block.type();
    return type == null || type.path().endsWith("air") ? null : type;
  }

  /** The display form of {@link #glyphs}: rune marks of glass in a turning circle. */
  public static void glyphsRig(ContentComponent owner, Loc center, double radius, double to, double rise,
                               boolean upright, int ticks, Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    DisplayRig rig = open(owner, center, Math.max(radius, to), life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = clamp((int) Math.round(Math.PI * 2D * Math.max(radius, to) / 0.42D), 8, 20);
    double spin = 0.6D + Math.min(1.2D, life * 0.03D);
    Id glass = Looks.glass(color);
    Pose pose = (int index, double t) -> {
      double share = Ease.SMOOTH.apply(t);
      double r = radius + (to - radius) * share;
      double angle = (Math.PI * 2D * index) / count + spin * t;
      Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
      Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
      double[] mark = MARKS[index % MARKS.length];
      double size = Math.max(GONE, envelope(t, 0.2D, 0.3D));
      Vec3 at = out.multiply(r).add(0D, 0.05D + (rise * share), 0D);
      if (upright) {
        Quat facing = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
        return DisplayRig.pinned(at.add(0D, 0.15D, 0D), facing, new Vec3(mark[0] * size, mark[1] * size, 0.025D * size),
            MIDDLE);
      }
      Quat flat = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
      return DisplayRig.pinned(at, flat, new Vec3(mark[0] * size, 0.025D * size, mark[1] * size), MIDDLE);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    for (int index = 0; index < count; index++) {
      add(timeline, life, glass, index, pose, LIT);
    }
    timeline.start();
  }

  /** Jagged dark cracks spreading over the ground round {@code center} and chips of {@code block} thrown clear. */
  public static void fractureRig(ContentComponent owner, Loc center, double radius, @Nullable Id block, int chips,
                                 int ticks, FxKind kind, @Nullable PlayerRef cause) {
    fractureRig(owner, center, Vec3.UP, radius, block, chips, ticks, kind, cause);
  }

  /** As the ground fracture, on a face looking along {@code normal}. */
  public static void fractureRig(ContentComponent owner, Loc center, Vec3 normal, double radius, @Nullable Id block,
                                 int chips, int ticks, FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(12, ticks);
    double r = Math.max(0.5D, radius);
    DisplayRig rig = open(owner, center, r, life, kind, cause);
    if (rig == null) {
      return;
    }
    Vec3 n = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
    Vec3 u = Math.abs(n.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : Vec3.UP.cross(n).normalize();
    Vec3 v = u.cross(n).normalize();
    Random random = new Random(seed(center));
    int cracks = clamp((int) Math.round(4D + r * 1.5D), 5, 8);
    double[][] legs = new double[cracks * 2][];
    for (int crack = 0; crack < cracks; crack++) {
      double angle = (Math.PI * 2D * (crack + random.nextDouble() * 0.5D)) / cracks;
      double first = r * (0.3D + random.nextDouble() * 0.2D);
      double bend = angle + (random.nextDouble() - 0.5D) * 0.9D;
      double second = r * (0.25D + random.nextDouble() * 0.25D);
      double startX = Math.cos(angle) * 0.12D;
      double startZ = Math.sin(angle) * 0.12D;
      double kneeX = startX + Math.cos(angle) * first;
      double kneeZ = startZ + Math.sin(angle) * first;
      legs[crack * 2] = new double[]{startX, startZ, angle, first, 0D};
      legs[crack * 2 + 1] = new double[]{kneeX, kneeZ, bend, second, 0.12D};
    }
    Pose crackPose = (int index, double t) -> {
      double[] leg = legs[index];
      double grow = Ease.SMOOTH.apply((t - leg[4]) / 0.18D);
      double fade = Math.max(GONE, Ease.SMOOTH.apply((1D - t) / 0.4D));
      Vec3 dir = u.multiply(Math.cos(leg[2])).add(v.multiply(Math.sin(leg[2])));
      Vec3 side = n.cross(dir);
      Quat facing = DisplayRig.basis(side, n, dir);
      Vec3 at = u.multiply(leg[0]).add(v.multiply(leg[1])).add(n.multiply(0.012D));
      return DisplayRig.pinned(at, facing, new Vec3(0.035D * fade, 0.012D, Math.max(GONE, leg[3] * grow)), START);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    for (int index = 0; index < legs.length; index++) {
      add(timeline, life, CRACK, index, crackPose, null);
    }
    timeline.start();
    throwChips(rig, block, Math.min(8, chips), r, life, random, n, u, v);
  }

  /** Chips of {@code block} bursting out of {@code center} and dropping, as display parts. */
  public static void burstRig(ContentComponent owner, Loc center, @Nullable Id block, int chips, int ticks, FxKind kind,
                              @Nullable PlayerRef cause) {
    int life = Math.max(10, ticks);
    DisplayRig rig = open(owner, center, 1D, life, kind, cause);
    if (rig == null) {
      return;
    }
    throwChips(rig, block, clamp(chips, 2, 10), 0.8D, life, new Random(seed(center)), Vec3.UP, new Vec3(1D, 0D, 0D),
        new Vec3(0D, 0D, 1D));
  }

  /** Chips of {@code block} drawn in from a ring {@code radius} round {@code center} that meet in its middle, as display parts. */
  public static void gatherRig(ContentComponent owner, Loc center, @Nullable Id block, int chips, double radius, int ticks,
                               FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    DisplayRig rig = open(owner, center, radius, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = clamp(chips, 3, 10);
    double r = Math.max(0.3D, radius);
    Pose pose = (int index, double t) -> {
      double close = Ease.SMOOTH.apply(t / 0.8D);
      double angle = (Math.PI * 2D * index) / count + close * 1.6D;
      double size = Math.max(GONE, 0.12D * Math.min(Ease.SMOOTH.apply(t / 0.15D), Ease.SMOOTH.apply((1D - t) / 0.2D)));
      Vec3 at = new Vec3(Math.cos(angle) * r * (1D - close), 0.3D * Math.sin(close * Math.PI), Math.sin(angle) * r * (1D - close));
      return DisplayRig.pinned(at, tumble(index, t * 6D), new Vec3(size, size, size), MIDDLE);
    };
    RigTimeline timeline = RigTimeline.on(rig, 1).length(life);
    Id chip = block == null ? STONE : block;
    for (int index = 0; index < count; index++) {
      add(timeline, life, chip, index, pose, null);
    }
    timeline.start();
  }

  /** The display form of {@link #chips}: chips of the block tumbling along the path one after another. */
  public static void chipsRig(ContentComponent owner, Loc from, Loc to, @Nullable Id block, int chips, int ticks,
                              FxKind kind, @Nullable PlayerRef cause) {
    Vec3 span = to.position().subtract(from.position());
    double length = span.length();
    if (length < 0.2D || length > 48D) {
      return;
    }
    int life = Math.max(6, ticks);
    DisplayRig rig = open(owner, from, length, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = clamp(chips, 2, 8);
    double arc = Math.min(0.6D, length * 0.08D);
    Pose pose = (int index, double t) -> {
      double s = (t * 1.25D) - (index * 0.08D);
      double along = Math.max(0D, Math.min(1D, s));
      double size = s <= 0D ? GONE : Math.max(GONE, (0.13D - index * 0.01D) * Math.min(1D, (1.15D - s) / 0.2D));
      Vec3 at = span.multiply(along).add(0D, Math.sin(along * Math.PI) * arc, 0D);
      return DisplayRig.pinned(at, tumble(index, s * 4D), new Vec3(size, size, size), MIDDLE);
    };
    RigTimeline timeline = RigTimeline.on(rig, 1).length(life);
    Id chip = block == null ? STONE : block;
    for (int index = 0; index < count; index++) {
      add(timeline, life, chip, index, pose, null);
    }
    timeline.start();
  }

  /** The display form of {@link #heave}: blocks of the ground rising in a ring that runs outward and sinking behind. */
  public static void heaveRig(ContentComponent owner, Loc center, double from, double to, double height,
                              @Nullable Id block, int ticks, FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    double far = Math.max(from, to);
    DisplayRig rig = open(owner, center, far, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = clamp((int) Math.round(Math.PI * 2D * far / 0.55D), 10, 28);
    Random random = new Random(seed(center));
    double[] tilts = new double[count];
    for (int index = 0; index < count; index++) {
      tilts[index] = (random.nextDouble() - 0.5D) * 0.5D;
    }
    Pose pose = (int index, double t) -> {
      double r = from + (to - from) * Ease.SMOOTH.apply(t);
      double angle = (Math.PI * 2D * index) / count;
      Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
      Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
      double lift = SurfaceProfile.EARTH.height(index) * Math.sin(Math.min(1D, t) * Math.PI);
      Vec3 up = Vec3.UP.add(out.multiply(tilts[index] * lift));
      Quat facing = DisplayRig.basis(along, up.normalize(), along.cross(up).normalize());
      Vec3 at = out.multiply(r).add(0D, -0.25D + ((0.1D + height) * lift), 0D);
      double width = Math.min(0.6D, (Math.PI * 2D * Math.max(0.3D, r)) / count * (1D - SurfaceProfile.EARTH.gap()));
      return DisplayRig.pinned(at, facing, new Vec3(width, 0.25D, 0.35D), BASE);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    Id ground = block == null ? DIRT : block;
    for (int index = 0; index < count; index++) {
      add(timeline, life, ground, index, pose, null);
    }
    timeline.start();
  }

  /** The display form of {@link #rose}: glass rays of a compass rose swinging round to settle, with a red needle. */
  public static void roseRig(ContentComponent owner, Loc center, double radius, double yaw, int ticks, Rgb color,
                             FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(10, ticks);
    double r = Math.max(0.4D, radius);
    DisplayRig rig = open(owner, center, r, life, kind, cause);
    if (rig == null) {
      return;
    }
    Id glass = Looks.glass(color);
    Id needle = Id.minecraft("red_stained_glass");
    Quat diamond = Quat.axisAngle(0F, 1F, 0F, (float) (Math.PI * 0.25D));
    Pose pose = (int index, double t) -> {
      double settle = Ease.SMOOTH.apply(t / 0.45D);
      double heading = yaw + (1D - settle) * Math.PI * 0.75D + (index % 4) * Math.PI * 0.5D + (index >= 4 ? Math.PI * 0.25D : 0D);
      double size = Math.max(GONE, envelope(t, 0.2D, 0.3D));
      double length = (index >= 4 ? r * 0.6D : r) * size;
      double width = (index >= 4 ? 0.2D : 0.26D) * r * size;
      Vec3 dir = new Vec3(-Math.sin(heading), 0D, Math.cos(heading));
      Vec3 side = dir.cross(Vec3.UP).multiply(-1D);
      Quat facing = DisplayRig.basis(side, Vec3.UP, dir);
      Vec3 scale = new Vec3(width / Math.sqrt(2D), 0.03D, Math.max(GONE, length) / Math.sqrt(2D));
      Vec3 middle = DisplayRig.rotate(facing, DisplayRig.rotate(diamond, MIDDLE).multiply(scale));
      Vec3 at = dir.multiply(length * 0.5D).add(0D, 0.04D + (index >= 4 ? 0D : 0.01D), 0D);
      return new Transform(at.subtract(middle), facing, scale, diamond);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    for (int index = 0; index < 8; index++) {
      add(timeline, life, index == 0 ? needle : glass, index, pose, LIT);
    }
    timeline.start();
  }

  /** The display form of {@link #ping}: the tick marks of a compass bezel running out over the ground. */
  public static void pingRig(ContentComponent owner, Loc center, double from, double to, int ticks, Rgb color,
                             FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    double far = Math.max(from, to);
    DisplayRig rig = open(owner, center, far, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = clamp((int) Math.round(Math.PI * 2D * far / 0.55D), 12, 32);
    count -= count % 4;
    int marks = count;
    Id glass = Looks.glass(color);
    Pose pose = (int index, double t) -> {
      double r = from + (to - from) * Ease.SMOOTH.apply(t);
      double angle = (Math.PI * 2D * index) / marks + t * 0.4D;
      Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
      Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
      double size = Math.max(GONE, envelope(t, 0.15D, 0.45D));
      boolean major = index % (marks / 4) == 0;
      Quat facing = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
      return DisplayRig.pinned(out.multiply(r).add(0D, 0.02D, 0D), facing,
          new Vec3(0.06D * size, (major ? 0.34D : 0.16D) * size, 0.06D * size), BASE);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    for (int index = 0; index < marks; index++) {
      add(timeline, life, glass, index, pose, LIT);
    }
    timeline.start();
  }

  /** The display form of {@link #frame}: bars of the frame's material closing round the centre. */
  public static void frameRig(ContentComponent owner, Loc center, Vec3 normal, Frame frame, double from, double to,
                              double rise, int ticks, @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(6, ticks);
    DisplayRig rig = open(owner, center, Math.max(from, to) + Math.abs(rise), life, kind, cause);
    if (rig == null) {
      return;
    }
    Vec3 up = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
    Vec3 u = Math.abs(up.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : up.cross(Vec3.UP).normalize();
    Vec3 v = up.cross(u).normalize();
    int sides = frame.sides;
    Id block = switch (frame) {
      case STRAP -> Id.minecraft("brown_terracotta");
      case PLANKS -> Id.minecraft("oak_planks");
      case BAND -> Id.minecraft("iron_block");
      default -> Looks.glass(color);
    };
    double thickness = frame == Frame.PLANKS ? 0.12D : 0.06D;
    Pose pose = (int index, double t) -> {
      double share = Ease.SMOOTH.apply(t);
      double half = from + (to - from) * share;
      double angle = (Math.PI * 2D * index) / sides;
      Vec3 out = u.multiply(Math.cos(angle)).add(v.multiply(Math.sin(angle)));
      Vec3 along = up.cross(out).normalize();
      double size = Math.max(GONE, envelope(t, 0.2D, 0.3D));
      double length = (2D * half * Math.tan(Math.PI / sides) + thickness) * size;
      Quat facing = DisplayRig.basis(along, up, out);
      return DisplayRig.pinned(out.multiply(half).add(up.multiply(rise * share)), facing,
          new Vec3(Math.max(GONE, length), thickness * size, thickness * size), MIDDLE);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    for (int index = 0; index < sides; index++) {
      add(timeline, life, block, index, pose, frame == Frame.BLUEPRINT || frame == Frame.GEM ? LIT : null);
    }
    timeline.start();
  }

  /** A crown of small soul fires standing on {@code center} in a slowly turning ring, as display parts. */
  public static void crownRig(ContentComponent owner, Loc center, double radius, int ticks, FxKind kind,
                              @Nullable PlayerRef cause) {
    int life = Math.max(10, ticks);
    DisplayRig rig = open(owner, center, radius, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = 6;
    double r = Math.max(0.2D, radius);
    Pose pose = (int index, double t) -> {
      double angle = (Math.PI * 2D * index) / count + t * 1.2D;
      double size = Math.max(GONE, envelope(t, 0.25D, 0.35D)) * (index % 2 == 0 ? 0.34D : 0.26D);
      Vec3 at = new Vec3(Math.cos(angle) * r, 0D, Math.sin(angle) * r);
      return DisplayRig.pinned(at, Quat.axisAngle(0F, 1F, 0F, (float) -angle), new Vec3(size, size * 1.2D, size), BASE);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    for (int index = 0; index < count; index++) {
      add(timeline, life, Id.minecraft("soul_fire"), index, pose, LIT);
    }
    timeline.start();
  }

  private static void throwChips(DisplayRig rig, @Nullable Id block, int count, double radius, int life, Random random,
                                 Vec3 n, Vec3 u, Vec3 v) {
    if (count <= 0) {
      return;
    }
    Vec3[] launches = new Vec3[count];
    double[] sizes = new double[count];
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * (index + random.nextDouble() * 0.6D)) / count;
      double pace = (0.06D + radius * 0.02D) * (0.6D + random.nextDouble() * 0.6D);
      double lift = 0.16D * (0.6D + random.nextDouble() * 0.8D);
      launches[index] = u.multiply(Math.cos(angle) * pace).add(v.multiply(Math.sin(angle) * pace)).add(n.multiply(lift));
      sizes[index] = 0.09D + random.nextDouble() * 0.06D;
    }
    int flight = Math.min(life, 14);
    Vec3 lift = n.multiply(0.1D);
    Pose pose = (int index, double t) -> {
      double tick = t * life;
      Vec3 at = launches[index].multiply(tick).add(lift);
      double fall = Math.max(-0.05D - lift.y(), at.y() - GRAVITY * tick * tick * 0.5D);
      double size = Math.max(GONE, sizes[index] * Math.min(1D, (flight - tick) / 4D));
      return DisplayRig.pinned(at.withY(fall), tumble(index, tick * 0.4D),
          new Vec3(size, size * SurfaceProfile.EARTH.height(index), size * (index % 2 == 0 ? 0.58D : 0.82D)), MIDDLE);
    };
    RigTimeline timeline = RigTimeline.on(rig).length(life);
    Id chip = block == null ? STONE : block;
    for (int index = 0; index < count; index++) {
      add(timeline, life, chip, index, pose, null);
    }
    timeline.start();
  }

  @FunctionalInterface
  private interface Pose {
    Transform at(int index, double t);
  }

  private static void add(RigTimeline timeline, int life, Id block, int index, Pose pose, @Nullable Brightness light) {
    timeline.motion(timeline.rig().block(block, pose.at(index, 0D), light),
        RigTimeline.Pose.share(life, (double t) -> pose.at(index, t)));
  }

  private static @Nullable DisplayRig open(ContentComponent owner, Loc at, double size, int life, FxKind kind,
                                           @Nullable PlayerRef cause) {
    if (Declarations.registered() || at == null || at.world() == null) {
      return null;
    }
    return DisplayRig.open(owner, at, REACH + size, life + 10, kind, cause, DisplayRig::fallbackViewer);
  }

  private static void play(ContentComponent owner, Loc at, Id cue, FxArgs args, FxKind kind, @Nullable PlayerRef cause,
                           Consumer<FxEmitter> fallback) {
    if (owner == null || at == null || at.world() == null) {
      return;
    }
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.TRANSITION, kind, cause, fallback);
  }

  private static FxArgs.Builder args(int ticks, @Nullable Rgb color) {
    FxArgs.Builder args = FxArgs.builder().integer("ticks", Math.max(2, ticks));
    if (color != null) {
      args.color("color", color);
    }
    return args;
  }

  private static Rgb pick(@Nullable Rgb color, FxEmitter fx) {
    return color != null ? color : fx.color();
  }

  private static Quat tumble(int index, double turns) {
    float x = (index % 3) == 0 ? 1F : 0.4F;
    float z = (index % 2) == 0 ? 0.7F : -0.5F;
    float length = (float) Math.sqrt(x * x + 1F + z * z);
    return Quat.axisAngle(x / length, 1F / length, z / length, (float) turns);
  }

  private static long seed(Loc at) {
    return Double.doubleToLongBits(at.x() * 31D + at.y() * 17D + at.z() * 13D);
  }

  /** Rises over the first {@code in} of the life and falls over the last {@code out}. */
  private static double envelope(double t, double in, double out) {
    return Math.min(Ease.SMOOTH.apply(t / in), Ease.SMOOTH.apply((1D - t) / out));
  }

  private static int clamp(int value, int low, int high) {
    return Math.max(low, Math.min(high, value));
  }
}
