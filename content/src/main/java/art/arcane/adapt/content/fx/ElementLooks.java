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
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Elemental looks: lightning, rings of flame, water crowns, spikes of bone, ice or iron, slash crescents and scorched
 * ground. A client that draws cues gets the {@code adapt:look/*} cue; every other viewer gets the same look built from
 * display parts. Each {@code *Rig} method builds only the display form, for an effect whose own cue already draws it.
 */
public final class ElementLooks {
  public static final Id BOLT = Id.adapt("look/bolt");
  public static final Id FLAMES = Id.adapt("look/flames");
  public static final Id SPLASH = Id.adapt("look/splash");
  public static final Id SPIKES = Id.adapt("look/spikes");
  public static final Id SLASH = Id.adapt("look/slash");
  public static final Id SCORCH = Id.adapt("look/scorch");
  public static final Rgb STORM = new Rgb(191, 216, 255);
  public static final Rgb EMBER = new Rgb(240, 120, 30);
  public static final Rgb WATER = new Rgb(120, 200, 240);

  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 FOOT = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 MIDDLE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final double REACH = 40D;

  /** What a ring of spikes is made of. */
  public enum Spike {
    BONE(0, Id.minecraft("bone_block"), 0.16D),
    ICE(1, Id.minecraft("packed_ice"), 0.18D),
    TEETH(2, Id.minecraft("iron_block"), 0.1D);

    private final int kind;
    private final Id block;
    private final double thickness;

    Spike(int kind, Id block, double thickness) {
      this.kind = kind;
      this.block = block;
      this.thickness = thickness;
    }
  }

  private ElementLooks() {
  }

  /** A seeded lightning bolt from {@code from} to {@code to} held for {@code ticks}, one shape for its whole life. */
  public static void bolt(ContentComponent owner, Loc from, Loc to, int ticks, @Nullable Rgb color, FxKind kind,
                          @Nullable PlayerRef cause) {
    if (to == null) {
      return;
    }
    FxArgs.Builder args = args(ticks, color).vector("to", to.position());
    play(owner, from, BOLT, args.build(), kind, cause, (FxEmitter fx) -> boltRig(owner, from, to, ticks,
        color == null ? STORM : color, kind, cause));
  }

  /** A ring of flame tongues of {@code radius} and {@code height} round {@code center}; {@code soul} burns blue. */
  public static void flames(ContentComponent owner, Loc center, double radius, double height, boolean soul, int ticks,
                            FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, null).number("radius", radius).number("height", height).flag("soul", soul).build();
    play(owner, center, FLAMES, args, kind, cause, (FxEmitter fx) -> flamesRig(owner, center, radius, height, soul, ticks,
        kind, cause));
  }

  /** A crown of water thrown up round {@code center} to {@code height} that falls back over {@code ticks}. */
  public static void splash(ContentComponent owner, Loc center, double radius, double height, int ticks, FxKind kind,
                            @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, null).number("radius", radius).number("height", height).build();
    play(owner, center, SPLASH, args, kind, cause, (FxEmitter fx) -> splashRig(owner, center, radius, height, ticks, kind,
        cause));
  }

  /**
   * A ring of {@code spike} rising out of the ground round {@code center} to {@code height} and sinking back; with
   * {@code close} the points snap inward like jaws.
   */
  public static void spikes(ContentComponent owner, Loc center, Spike spike, double radius, double height, boolean close,
                            int ticks, @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).integer("kind", spike.kind).number("radius", radius).number("height", height)
        .flag("close", close).build();
    play(owner, center, SPIKES, args, kind, cause, (FxEmitter fx) -> spikesRig(owner, center, spike, radius, height,
        close, ticks, kind, cause));
  }

  /**
   * A crescent of light {@code radius} out from {@code center} that sweeps {@code sweepDegrees} round {@code normal},
   * centred on {@code facing}.
   */
  public static void slash(ContentComponent owner, Loc center, Vec3 facing, Vec3 normal, double radius,
                           double sweepDegrees, int ticks, @Nullable Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).vector("facing", facing).vector("normal", normal).number("radius", radius)
        .number("sweep", sweepDegrees).build();
    play(owner, center, SLASH, args, kind, cause, (FxEmitter fx) -> slashRig(owner, center, facing, normal, radius,
        sweepDegrees, ticks, color == null ? fx.color() : color, kind, cause));
  }

  /** Scorched ground running out from {@code fromRadius} to {@code toRadius} round {@code center}. */
  public static void scorch(ContentComponent owner, Loc center, double fromRadius, double toRadius, int ticks,
                            FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, null).number("from", fromRadius).number("radius", toRadius).build();
    play(owner, center, SCORCH, args, kind, cause, (FxEmitter fx) -> Looks.waveRig(owner, center, fromRadius, toRadius,
        ticks, EMBER, kind, cause));
  }

  /** The display form of {@link #bolt}: a white core in a tinted glass sheath along a jagged, forked path. */
  public static void boltRig(ContentComponent owner, Loc from, Loc to, int ticks, Rgb color, FxKind kind,
                             @Nullable PlayerRef cause) {
    if (Declarations.registered() || from == null || to == null || from.world() == null) {
      return;
    }
    Vec3 span = to.position().subtract(from.position());
    double length = span.length();
    if (length < 0.2D || length > 48D) {
      return;
    }
    int life = Math.max(5, ticks);
    DisplayRig rig = DisplayRig.open(owner, from, REACH + length, life + 8, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    List<Vec3> points = boltPath(Vec3.ZERO, span, new Random(ThreadLocalRandom.current().nextLong()));
    Id sheath = Looks.glass(color);
    List<BlockDisplayRef> cores = new ArrayList<>();
    List<BlockDisplayRef> sheaths = new ArrayList<>();
    List<Transform[]> thin = new ArrayList<>();
    boolean fork = false;
    for (int index = 0; index + 1 < points.size(); index++) {
      Vec3 a = points.get(index);
      Vec3 b = points.get(index + 1);
      if (b == null || a == null) {
        fork = true;
        continue;
      }
      double width = fork ? 0.6D : 1D;
      BlockDisplayRef core = rig.block(Id.minecraft("white_concrete"), beam(a, b, 0.05D * width), LIT);
      BlockDisplayRef glow = rig.block(sheath, beam(a, b, 0.15D * width), LIT);
      if (core != null && glow != null) {
        cores.add(core);
        sheaths.add(glow);
        thin.add(new Transform[]{beam(a, b, 0.004D), beam(a, b, 0.01D)});
      }
    }
    rig.reveal();
    int hold = Math.min(4, life / 2);
    rig.later(hold, () -> {
      for (int index = 0; index < cores.size(); index++) {
        rig.pose(cores.get(index), thin.get(index)[0], life - hold);
        rig.pose(sheaths.get(index), thin.get(index)[1], Math.max(2, (life - hold) * 2 / 3));
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** A thin glass guide from {@code from} to {@code to} held for {@code ticks}, seen by {@code viewer} alone. */
  public static void guideRig(ContentComponent owner, Loc from, Loc to, int ticks, Rgb color, PlayerRef viewer) {
    if (Declarations.registered() || from == null || to == null || viewer == null || from.world() == null) {
      return;
    }
    Vec3 span = to.position().subtract(from.position());
    double length = span.length();
    if (length < 0.2D || length > 64D) {
      return;
    }
    int life = Math.max(6, ticks);
    DisplayRig rig = DisplayRig.open(owner, from, REACH + length, life + 6, FxKind.FUNCTIONAL, viewer,
        (PlayerRef seen) -> seen.uuid().equals(viewer.uuid()) && DisplayRig.fallbackViewer(seen));
    if (rig == null) {
      return;
    }
    BlockDisplayRef line = rig.block(Looks.glass(color), beam(Vec3.ZERO, span, 0.04D), LIT);
    if (line == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(Math.max(2, life - 4), () -> rig.pose(line, beam(Vec3.ZERO, span, 0.004D), 4));
    rig.later(life + 2, rig::close);
  }

  /** The display form of {@link #flames}: burning fire blocks standing in a ring that rise, hold and sink. */
  public static void flamesRig(ContentComponent owner, Loc center, double radius, double height, boolean soul, int ticks,
                               FxKind kind, @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null) {
      return;
    }
    int life = Math.max(8, ticks);
    double r = Math.max(0.2D, radius);
    DisplayRig rig = DisplayRig.open(owner, center, REACH + r, life + 8, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int count = Math.max(5, Math.min(22, (int) Math.round(Math.PI * 2D * r / 0.55D)));
    double size = Math.min(0.75D, Math.max(0.35D, Math.PI * 2D * r / count * 1.1D));
    Id fire = Id.minecraft(soul ? "soul_fire" : "fire");
    List<BlockDisplayRef> tongues = new ArrayList<>(count);
    List<Vec3> spots = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      Vec3 at = new Vec3(Math.cos(angle) * r, 0.02D, Math.sin(angle) * r);
      BlockDisplayRef tongue = rig.block(fire, standing(at, size, 0.02D), LIT);
      if (tongue != null) {
        tongues.add(tongue);
        spots.add(at);
      }
    }
    rig.reveal();
    int fade = Math.min(8, life / 3);
    rig.later(1, () -> {
      for (int index = 0; index < tongues.size(); index++) {
        double tall = height * SurfaceProfile.FLAME.height(index);
        rig.pose(tongues.get(index), standing(spots.get(index), size, Math.max(0.2D, tall)), 4);
      }
    });
    rig.later(life - fade, () -> {
      for (int index = 0; index < tongues.size(); index++) {
        rig.pose(tongues.get(index), standing(spots.get(index), size * 0.6D, 0.01D), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** The display form of {@link #splash}: pale glass panes thrown up in a flaring crown that fall back, over surf. */
  public static void splashRig(ContentComponent owner, Loc center, double radius, double height, int ticks, FxKind kind,
                               @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null) {
      return;
    }
    int life = Math.max(8, ticks);
    double r = Math.max(0.3D, radius);
    DisplayRig rig = DisplayRig.open(owner, center, REACH + r, life + 8, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int count = Math.max(8, Math.min(22, (int) Math.round(Math.PI * 2D * r / 0.45D)));
    double arc = (Math.PI * 2D * r) / count;
    List<BlockDisplayRef> panes = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      Id glass = Id.minecraft(index % 3 == 0 ? "white_stained_glass" : "light_blue_stained_glass");
      BlockDisplayRef pane = rig.block(glass, crownPane(index, count, r, arc, 0.02D), LIT);
      if (pane != null) {
        panes.add(pane);
      }
    }
    rig.reveal();
    int rise = Math.max(2, life / 3);
    rig.later(1, () -> {
      for (int index = 0; index < panes.size(); index++) {
        double tall = height * SurfaceProfile.SURF.height(index);
        rig.pose(panes.get(index), crownPane(index, count, r * 1.1D, arc, tall), rise);
      }
    });
    rig.later(1 + rise, () -> {
      for (int index = 0; index < panes.size(); index++) {
        rig.pose(panes.get(index), crownPane(index, count, r * 1.35D, arc * 0.5D, 0.01D), life - rise - 1);
      }
    });
    rig.later(life + 2, rig::close);
    Looks.waveRig(owner, center, r * 0.8D, r + 0.9D, life, WATER, kind, cause);
  }

  /** The display form of {@link #spikes}: slim blocks of the spike's material rising from the ground in a ring. */
  public static void spikesRig(ContentComponent owner, Loc center, Spike spike, double radius, double height,
                               boolean close, int ticks, FxKind kind, @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null) {
      return;
    }
    int life = Math.max(8, ticks);
    double r = Math.max(0.2D, radius);
    DisplayRig rig = DisplayRig.open(owner, center, REACH + r, life + 8, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int count = Math.max(6, Math.min(24, (int) Math.round(Math.PI * 2D * r / (spike == Spike.TEETH ? 0.3D : 0.45D))));
    double open = close ? -0.35D : 0.25D;
    List<BlockDisplayRef> points = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      BlockDisplayRef point = rig.block(spike.block, spikePose(index, count, r, spike.thickness, 0.02D, open), LIT);
      if (point != null) {
        points.add(point);
      }
    }
    rig.reveal();
    int rise = 3;
    rig.later(1, () -> {
      for (int index = 0; index < points.size(); index++) {
        double tall = height * (0.7D + 0.6D * ((index * 3) % 4) / 3D);
        rig.pose(points.get(index), spikePose(index, count, r, spike.thickness, tall, open), rise);
      }
    });
    if (close) {
      rig.later(1 + rise, () -> {
        for (int index = 0; index < points.size(); index++) {
          double tall = height * (0.7D + 0.6D * ((index * 3) % 4) / 3D);
          rig.pose(points.get(index), spikePose(index, count, r, spike.thickness, tall, 0.75D), 2);
        }
      });
    }
    int fade = Math.min(6, life / 3);
    rig.later(life - fade, () -> {
      for (int index = 0; index < points.size(); index++) {
        rig.pose(points.get(index), spikePose(index, count, r, spike.thickness * 0.5D, 0.01D, close ? 0.75D : open), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** The display form of {@link #slash}: thin glass blades along an arc that sweep round and thin away. */
  public static void slashRig(ContentComponent owner, Loc center, Vec3 facing, Vec3 normal, double radius,
                              double sweepDegrees, int ticks, Rgb color, FxKind kind, @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null || facing == null || normal == null) {
      return;
    }
    Vec3 up = unit(normal, Vec3.UP);
    Vec3 middle = unit(facing.subtract(up.multiply(facing.dot(up))), Math.abs(up.y()) > 0.9D ? new Vec3(1D, 0D, 0D) : Vec3.UP);
    Vec3 across = up.cross(middle);
    int life = Math.max(6, ticks);
    double r = Math.max(0.4D, radius);
    DisplayRig rig = DisplayRig.open(owner, center, REACH + r, life + 8, kind, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int count = 9;
    double span = Math.toRadians(110D);
    double sweep = Math.toRadians(sweepDegrees);
    double arc = (span / count) * r * 1.08D;
    Id glass = Looks.glass(color);
    List<BlockDisplayRef> blades = new ArrayList<>(count);
    List<Double> angles = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      double angle = -span / 2D + span * (index + 0.5D) / count;
      double taper = Math.sin(Math.PI * (index + 0.5D) / count);
      BlockDisplayRef blade = rig.block(glass, blade(middle, across, up, r, angle - sweep / 2D, arc, 0.35D * taper + 0.05D), LIT);
      if (blade != null) {
        blades.add(blade);
        angles.add(angle);
      }
    }
    rig.reveal();
    int swing = Math.max(2, life / 2);
    rig.later(1, () -> {
      for (int index = 0; index < blades.size(); index++) {
        double taper = Math.sin(Math.PI * (index + 0.5D) / count);
        rig.pose(blades.get(index), blade(middle, across, up, r, angles.get(index) + sweep / 2D, arc, 0.35D * taper + 0.05D), swing);
      }
    });
    rig.later(1 + swing, () -> {
      for (int index = 0; index < blades.size(); index++) {
        rig.pose(blades.get(index), blade(middle, across, up, r, angles.get(index) + sweep / 2D, arc * 0.3D, 0.01D), life - swing);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** The jagged points of a bolt along {@code span} from {@code start}, with three fork points appended after a null. */
  static List<Vec3> boltPath(Vec3 start, Vec3 span, Random shape) {
    double length = span.length();
    Vec3 along = span.multiply(1D / length);
    Vec3 side = Math.abs(along.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : along.cross(Vec3.UP).normalize();
    Vec3 lift = side.cross(along).normalize();
    int steps = Math.max(3, Math.min(10, (int) Math.round(length / 0.7D)));
    double jag = Math.min(0.7D, 0.16D + length * 0.06D);
    List<Vec3> points = new ArrayList<>(steps + 5);
    points.add(start);
    for (int index = 1; index < steps; index++) {
      double pin = Math.sin(Math.PI * index / steps);
      points.add(start.add(span.multiply((double) index / steps)).add(side.multiply(shape.nextGaussian() * jag * pin))
          .add(lift.multiply(shape.nextGaussian() * jag * 0.6D * pin)));
    }
    points.add(start.add(span));
    if (steps >= 5) {
      int at = 1 + shape.nextInt(steps - 3);
      Vec3 fork = points.get(at);
      Vec3 ahead = points.get(Math.min(steps, at + 2)).subtract(fork);
      Vec3 out = side.multiply(shape.nextBoolean() ? 1D : -1D).multiply(ahead.length() * 0.6D);
      points.add(null);
      points.add(fork);
      for (int index = 1; index <= 2; index++) {
        double t = index / 2D;
        points.add(fork.add(ahead.multiply(t * 0.8D)).add(out.multiply(t)));
      }
    }
    return points;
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

  private static Vec3 unit(Vec3 vector, Vec3 fallback) {
    return vector == null || vector.lengthSquared() < 1.0E-8D ? fallback : vector.normalize();
  }

  /** A square beam from {@code a} to {@code b}, {@code width} across. */
  private static Transform beam(Vec3 a, Vec3 b, double width) {
    Vec3 span = b.subtract(a);
    double length = Math.max(0.01D, span.length());
    Vec3 along = span.multiply(1D / length);
    Vec3 side = Math.abs(along.y()) > 0.99D ? new Vec3(1D, 0D, 0D) : along.cross(Vec3.UP).normalize();
    Vec3 third = side.cross(along).normalize();
    return DisplayRig.pinned(a, DisplayRig.basis(side, along, third), new Vec3(width, length + width * 0.5D, width), FOOT);
  }

  /** A block standing at {@code at}, {@code size} across and {@code tall} high. */
  private static Transform standing(Vec3 at, double size, double tall) {
    return DisplayRig.pinned(at, Quat.IDENTITY, new Vec3(size, tall, size), FOOT);
  }

  /** Crown pane {@code index} of {@code count}: a thin sheet at {@code radius} leaning outward, {@code tall} high. */
  private static Transform crownPane(int index, int count, double radius, double arc, double tall) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    Vec3 rise = Vec3.UP.multiply(Math.cos(0.45D)).add(out.multiply(Math.sin(0.45D))).normalize();
    Vec3 face = along.cross(rise).normalize();
    return DisplayRig.pinned(out.multiply(radius), DisplayRig.basis(along, rise, face), new Vec3(arc * 1.05D, tall, 0.05D), FOOT);
  }

  /** Spike {@code index} of {@code count} at {@code radius}, {@code tall} high, leaning in by {@code lean} radians. */
  private static Transform spikePose(int index, int count, double radius, double thick, double tall, double lean) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    Vec3 rise = Vec3.UP.multiply(Math.cos(lean)).subtract(out.multiply(Math.sin(lean))).normalize();
    Vec3 face = along.cross(rise).normalize();
    return DisplayRig.pinned(out.multiply(radius), DisplayRig.basis(along, rise, face), new Vec3(thick, tall, thick), FOOT);
  }

  /** One slash blade on the arc of {@code radius} at {@code angle} from {@code middle}, {@code arc} long and {@code depth} deep. */
  private static Transform blade(Vec3 middle, Vec3 across, Vec3 up, double radius, double angle, double arc, double depth) {
    Vec3 out = middle.multiply(Math.cos(angle)).add(across.multiply(Math.sin(angle)));
    Vec3 tangent = across.multiply(Math.cos(angle)).subtract(middle.multiply(Math.sin(angle)));
    return DisplayRig.pinned(out.multiply(radius - depth * 0.5D), DisplayRig.basis(tangent, out, up.multiply(-1D)), new Vec3(arc, depth, 0.04D),
        MIDDLE);
  }
}
