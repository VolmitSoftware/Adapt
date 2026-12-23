package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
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
import java.util.function.Consumer;

/**
 * Shared looks for effects that used to draw a shape out of particles: a ground wave, a gathering swirl, a shell and a
 * tether. A client that draws cues gets the {@code adapt:look/*} cue; every other viewer gets the same look built from
 * display parts. Each {@code *Rig} method builds only the display form, for an effect whose own cue already draws it.
 */
public final class Looks {
  public static final Id WAVE = Id.adapt("look/wave");
  public static final Id GATHER = Id.adapt("look/gather");
  public static final Id SHELL = Id.adapt("look/shell");
  public static final Id TETHER = Id.adapt("look/tether");
  public static final List<Id> CUES = List.of(WAVE, GATHER, SHELL, TETHER);

  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 FLOOR_PIVOT = new Vec3(0.5D, 0D, 0.5D);
  private static final double REACH = 40D;
  private static final double WAVE_DEPTH = 0.5D;
  private static final double WAVE_LIFT = 0.04D;
  private static final double SHELL_DEPTH = 0.97D;
  private static final double SQUARE_DEPTH = (1D + Math.sqrt(2D)) / 2D;
  private static final String[] DYES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime",
      "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"};
  private static final int[] DYE_RGB = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D,
      0x80C71F, 0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};

  private Looks() {
  }

  /**
   * Whether a look of {@code kind} is drawn as itself; false while the server's effects mode replaces it with a small
   * stand-in. A look played beside a cue checks it, since the cue has drawn that stand-in already.
   */
  public static boolean drawn(FxKind kind) {
    return Engine.bridge().fx().displaysAllowed(kind);
  }

  /**
   * A band of light running along the ground from {@code fromRadius} to {@code toRadius} round {@code center} over
   * {@code ticks}, fading as it goes; a smaller {@code toRadius} draws it in. Null {@code color} takes the skill's.
   */
  public static void wave(ContentComponent owner, Loc center, double fromRadius, double toRadius, int ticks,
                          @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("from", fromRadius).number("radius", toRadius).build();
    play(owner, center, WAVE, args, kind, cause, (FxEmitter fx) -> waveRig(owner, center, fromRadius, toRadius, ticks,
        pick(color, fx), kind, cause));
  }

  /** Ribbons of light rising round {@code base} to {@code height} that close in from {@code radius} over {@code ticks}. */
  public static void gather(ContentComponent owner, Loc base, double radius, double height, int ticks,
                            @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("radius", radius).number("height", height).build();
    play(owner, base, GATHER, args, kind, cause, (FxEmitter fx) -> gatherRig(owner, base, radius, height, ticks,
        pick(color, fx), kind, cause));
  }

  /**
   * {@link #gather} for a look that no cue round it draws. On a mod server, and while the server's effects mode leaves
   * displays out, it is {@link #gatherRig} alone.
   */
  public static void gatherUncued(ContentComponent owner, Loc base, double radius, double height, int ticks, Rgb color,
                                  FxKind kind, @Nullable PlayerRef cause) {
    if (uncued(kind)) {
      gather(owner, base, radius, height, ticks, color, kind, cause);
    } else {
      gatherRig(owner, base, radius, height, ticks, color, kind, cause);
    }
  }

  /** A glassy skin of {@code radius} round {@code center} for {@code ticks}; with {@code dome} the upper half only. */
  public static void shell(ContentComponent owner, Loc center, double radius, boolean dome, int ticks,
                           @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("radius", radius).flag("dome", dome).build();
    play(owner, center, SHELL, args, kind, cause, (FxEmitter fx) -> shellRig(owner, center, radius, dome, ticks,
        pick(color, fx), kind, cause));
  }

  /** {@link #shell} as {@link #gatherUncued} plays {@link #gather}. */
  public static void shellUncued(ContentComponent owner, Loc center, double radius, boolean dome, int ticks, Rgb color,
                                 FxKind kind, @Nullable PlayerRef cause) {
    if (uncued(kind)) {
      shell(owner, center, radius, dome, ticks, color, kind, cause);
    } else {
      shellRig(owner, center, radius, dome, ticks, color, kind, cause);
    }
  }

  /** A cord of light from {@code from} to {@code to} held for {@code ticks}. */
  public static void tether(ContentComponent owner, Loc from, Loc to, int ticks, @Nullable Rgb color, FxKind kind,
                            @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).vector("to", to.position()).build();
    play(owner, from, TETHER, args, kind, cause, (FxEmitter fx) -> tetherRig(owner, from, to, ticks, pick(color, fx),
        kind, cause));
  }

  /** As {@link #tether(ContentComponent, Loc, Loc, int, Rgb, FxKind, PlayerRef)} between two entities' chests. */
  public static void tether(ContentComponent owner, EntityRef from, EntityRef to, int ticks, @Nullable Rgb color,
                            FxKind kind, @Nullable PlayerRef cause) {
    Loc start = chest(from);
    Loc end = chest(to);
    if (start == null || end == null) {
      return;
    }
    FxArgs args = args(ticks, color).vector("to", end.position()).entity("source", from.uuid())
        .number("source_lift", start.y() - from.location().y()).entity("target", to.uuid())
        .number("target_lift", end.y() - to.location().y()).build();
    play(owner, start, TETHER, args, kind, cause, (FxEmitter fx) -> tetherRig(owner, start, end, ticks,
        pick(color, fx), kind, cause));
  }

  /** The display form of {@link #wave}: flat glass slabs round the centre that run out and thin away. */
  public static void waveRig(ContentComponent owner, Loc center, double fromRadius, double toRadius, int ticks,
                             Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null) {
      return;
    }
    double from = Math.max(0.1D, fromRadius);
    double to = Math.max(0.1D, toRadius);
    int life = Math.max(4, ticks);
    DisplayRig rig = DisplayRig.open(owner, center, REACH + Math.max(from, to), life + 10, kind, cause,
        DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int count = Math.max(10, Math.min(32, (int) Math.round(Math.PI * 2D * Math.max(from, to) / 0.7D)));
    Id glass = glass(color);
    List<BlockDisplayRef> slabs = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      BlockDisplayRef slab = rig.block(glass, waveSlab(index, count, from, 1D), LIT);
      if (slab != null) {
        slabs.add(slab);
      }
    }
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < slabs.size(); index++) {
        rig.pose(slabs.get(index), waveSlab(index, count, to, 0.05D), life);
      }
    });
    rig.later(life + 3, rig::close);
  }

  /** The display form of {@link #gather}: two leaning glass hoops turning against each other as they close in. */
  public static void gatherRig(ContentComponent owner, Loc base, double radius, double height, int ticks, Rgb color,
                               FxKind kind, @Nullable PlayerRef cause) {
    if (Declarations.registered() || base == null) {
      return;
    }
    int life = Math.max(6, ticks);
    Loc middle = base.add(0D, height * 0.5D, 0D);
    DisplayRig rig = DisplayRig.open(owner, middle, REACH + radius, life + 10, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    ShellRig hoops = new ShellRig(rig, Math.max(0.3D, radius), 1D);
    Quat leanA = Quat.axisAngle(1F, 0F, 0F, (float) Math.toRadians(18D));
    Quat leanB = Quat.axisAngle(0F, 0F, 1F, (float) Math.toRadians(-18D));
    int turnA = hoops.group(DisplayRig.rotate(leanA, Vec3.UP), Math.toRadians(24D));
    int turnB = hoops.group(DisplayRig.rotate(leanB, Vec3.UP), -Math.toRadians(30D));
    Id glass = glass(color);
    hoops.band(glass, 10, 0.12D, 0.04D, leanA, turnA, LIT);
    hoops.band(glass, 10, 0.12D, 0.04D, leanB, turnB, LIT);
    hoops.start(1, 2);
    rig.later(Math.max(2, life / 4), () -> hoops.collapse(Math.max(3, life - (life / 4))));
  }

  /** The display form of {@link #shell}: glass panels on the faces of a rounded solid that swell out and fold away. */
  public static void shellRig(ContentComponent owner, Loc center, double radius, boolean dome, int ticks, Rgb color,
                              FxKind kind, @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null) {
      return;
    }
    int life = Math.max(10, ticks);
    double r = Math.max(0.4D, radius);
    DisplayRig rig = DisplayRig.open(owner, center, REACH + r, life + 12, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    ShellRig skin = new ShellRig(rig, r, 0.3D);
    int turn = skin.group(Vec3.UP, Math.toRadians(4D));
    double edge = (r * SHELL_DEPTH) / SQUARE_DEPTH;
    Vec3 slab = new Vec3(edge * 0.94D, edge * 0.94D, 0.05D);
    Id glass = glass(color);
    for (Vec3[] face : ShellRig.squareFaces()) {
      Vec3 normal = face[0];
      if (dome && normal.y() < -0.01D) {
        continue;
      }
      Vec3 across = face[1];
      skin.block(glass, normal.multiply(SHELL_DEPTH), DisplayRig.basis(across, normal.cross(across), normal), slab,
          new Vec3(0.5D, 0.5D, 0.5D), turn, LIT);
    }
    int fade = Math.min(8, life / 3);
    skin.start(4, 4);
    rig.later(Math.max(5, life - fade), () -> skin.collapse(fade));
  }

  /** The display form of {@link #tether}: a thin glass beam that shoots from one end to the other, holds and thins. */
  public static void tetherRig(ContentComponent owner, Loc from, Loc to, int ticks, Rgb color, FxKind kind,
                               @Nullable PlayerRef cause) {
    if (Declarations.registered() || from == null || to == null || from.world() == null) {
      return;
    }
    Vec3 span = to.position().subtract(from.position());
    double length = span.length();
    if (length < 0.1D || length > 64D) {
      return;
    }
    int life = Math.max(6, ticks);
    DisplayRig rig = DisplayRig.open(owner, from, REACH + length, life + 10, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Vec3 along = span.multiply(1D / length);
    BlockDisplayRef beam = rig.block(glass(color), beam(along, 0.02D, 0.09D), LIT);
    if (beam == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(2, () -> rig.pose(beam, beam(along, length, 0.09D), 3));
    rig.later(Math.max(6, life - 4), () -> rig.pose(beam, beam(along, length, 0.005D), 4));
    rig.later(life + 3, rig::close);
  }

  /** The stained glass whose dye is closest to {@code color}. */
  public static Id glass(@Nullable Rgb color) {
    if (color == null) {
      return Id.minecraft("white_stained_glass");
    }
    int best = 0;
    long bestDistance = Long.MAX_VALUE;
    for (int index = 0; index < DYE_RGB.length; index++) {
      Rgb dye = Rgb.of(DYE_RGB[index]);
      long dr = color.red() - dye.red();
      long dg = color.green() - dye.green();
      long db = color.blue() - dye.blue();
      long distance = (dr * dr * 3L) + (dg * dg * 4L) + (db * db * 2L);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = index;
      }
    }
    return Id.minecraft(DYES[best] + "_stained_glass");
  }

  /** Whether a look without a cue round it sends its own; its display form alone does elsewhere. */
  static boolean uncued(FxKind kind) {
    return !Declarations.registered() && drawn(kind);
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

  private static @Nullable Loc chest(EntityRef entity) {
    Loc at = entity == null || entity.world() == null ? null : entity.location();
    return at == null ? null : at.add(0D, Math.min(1.2D, entity.height() * 0.6D), 0D);
  }

  /** Slab {@code index} of {@code count} lying flat with its outer edge at {@code radius}, {@code size} of full depth. */
  private static Transform waveSlab(int index, int count, double radius, double size) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    double depth = WAVE_DEPTH * size;
    double arc = (Math.PI * 2D * radius) / count;
    Vec3 at = out.multiply(Math.max(0.05D, radius - (depth * 0.5D))).add(0D, WAVE_LIFT, 0D);
    Quat rotation = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
    return DisplayRig.pinned(at, rotation, new Vec3(arc * 1.04D, 0.03D + (0.05D * size), depth), FLOOR_PIVOT);
  }

  /** A square beam standing out of the anchor along {@code along}, {@code length} long and {@code width} wide. */
  private static Transform beam(Vec3 along, double length, double width) {
    Vec3 side = Math.abs(along.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : along.cross(Vec3.UP).normalize();
    Vec3 third = side.cross(along).normalize();
    Quat rotation = DisplayRig.basis(side, along, third);
    return DisplayRig.pinned(Vec3.ZERO, rotation, new Vec3(width, length, width), FLOOR_PIVOT);
  }
}
