package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

import static art.arcane.adapt.content.fx.ceremony.Stage.GONE;
import static art.arcane.adapt.content.fx.ceremony.Stage.LENGTH;
import static art.arcane.adapt.content.fx.ceremony.Stage.STRIKE;
import static art.arcane.adapt.content.fx.ceremony.Stage.ease;
import static art.arcane.adapt.content.fx.ceremony.Stage.round;
import static art.arcane.adapt.content.fx.ceremony.Stage.span;
import static art.arcane.adapt.content.fx.ceremony.Stage.yaw;

/**
 * The figures ceremonies are built from. Each is a record of plain values; a skill's ceremony picks a few and gives
 * them its own blocks, items, sizes and finishes.
 */
public final class Motifs {
  /** The tick the bloom starts to fade. */
  static final int FADE_FROM = LENGTH - 16;
  /** The tick everything has faded. */
  static final int FADED = LENGTH - 2;
  private static final double TAU = Math.PI * 2D;
  private static final double GOLDEN = 2.399963229728653D;
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 FOOT = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 BASE_END = new Vec3(0.5D, 0D, 0D);
  private static final Vec3 NOTHING = new Vec3(GONE, GONE, GONE);

  private Motifs() {
  }

  /** How a {@link Ring} spends the strike. */
  public enum Finish {
    /** Keeps turning slowly through the bloom. */
    HOLD,
    /** Draws into the centre at the strike and is gone. */
    GATHER,
    /** Flies outward at the strike, arcing to the ground. */
    BURST,
    /** Slams to the ground at the strike, then sinks. */
    SLAM,
    /** Rises out of the ground through the gather and sinks back through the bloom. */
    SINK,
    /** Tips outward at the strike, falling away from the player. */
    TOPPLE,
    /** Hangs above the ground and drives down into it at the strike. */
    PLUNGE
  }

  /** The bloom's fade: 1 until {@link #FADE_FROM}, nothing from {@link #FADED}. */
  static double fade(int tick) {
    return 1D - ease(span(tick, FADE_FROM, FADED));
  }

  static Vec3 scaled(Vec3 size, double factor) {
    double k = Math.max(0D, factor);
    return new Vec3(Math.max(GONE, size.x() * k), Math.max(GONE, size.y() * k), Math.max(GONE, size.z() * k));
  }

  /** A block standing with its foot at {@code foot}. */
  static Transform standing(Vec3 foot, Vec3 size, Quat turn) {
    return DisplayRig.pinned(foot, turn, size, FOOT);
  }

  /** A block centred at {@code centre}. */
  static Transform centred(Vec3 centre, Vec3 size, Quat turn) {
    return DisplayRig.pinned(centre, turn, size, CENTRE);
  }

  /** The turn that points a part's +z from the centre toward {@code angle} on a level circle. */
  static Quat outward(double angle) {
    return yaw((Math.PI / 2D) - angle);
  }

  private static Transform part(boolean item, Vec3 at, Vec3 size, Quat turn) {
    return item ? Stage.held(at, Math.max(GONE, size.x()), turn) : standing(at, size, turn);
  }

  /**
   * {@code count} parts on a level circle that grow in, rise from {@code base} to {@code height} and turn
   * {@code turns} times round the player through the gather, then spend the strike as {@code finish} says.
   */
  public record Ring(List<Id> looks, boolean items, int count, Vec3 size, double radius, double base, double height,
                     double turns, Finish finish, Quat tilt) implements Motif {
    public Ring {
      looks = List.copyOf(looks);
    }

    /** Blocks of {@code looks}, taken in turn, held at chest height. */
    public static Ring of(int count, double radius, Id... looks) {
      return new Ring(List.of(looks), false, count, new Vec3(0.4D, 0.4D, 0.4D), radius, 0D, 1.2D, 0.25D, Finish.HOLD,
          Quat.IDENTITY);
    }

    /** This ring as item displays. */
    public Ring held() {
      return new Ring(looks, true, count, size, radius, base, height, turns, finish, tilt);
    }

    public Ring size(double side) {
      return size(new Vec3(side, side, side));
    }

    public Ring size(Vec3 dimensions) {
      return new Ring(looks, items, count, dimensions, radius, base, height, turns, finish, tilt);
    }

    public Ring rise(double from, double to) {
      return new Ring(looks, items, count, size, radius, from, to, turns, finish, tilt);
    }

    public Ring turns(double laps) {
      return new Ring(looks, items, count, size, radius, base, height, laps, finish, tilt);
    }

    public Ring finish(Finish how) {
      return new Ring(looks, items, count, size, radius, base, height, turns, how, tilt);
    }

    /** Leans every part by {@code turn} in its own frame, +z pointing outward. */
    public Ring tilt(Quat turn) {
      return new Ring(looks, items, count, size, radius, base, height, turns, finish, turn);
    }

    @Override
    public int parts() {
      return count;
    }

    @Override
    public Id look(int part) {
      return looks.get(part % looks.size());
    }

    @Override
    public boolean item(int part) {
      return items;
    }

    @Override
    public Transform pose(int part, int tick) {
      double gathered = ease(span(tick, 0, STRIKE));
      double angle = (TAU * part / count) + (turns * TAU * gathered);
      double r = radius;
      double y = base + ((height - base) * gathered);
      double k = ease(span(tick, 0, 8)) * fade(tick);
      Quat lean = tilt;
      switch (finish) {
        case HOLD -> angle += turns * TAU * 0.4D * span(tick, STRIKE, LENGTH);
        case GATHER -> {
          r = radius * (1D - (0.9D * ease(span(tick, STRIKE - 4, STRIKE + 1))));
          k *= 1D - ease(span(tick, STRIKE + 1, STRIKE + 9));
        }
        case BURST -> {
          double flight = span(tick, STRIKE, STRIKE + 14);
          r = radius + (radius * 1.5D * ease(span(tick, STRIKE, STRIKE + 10)));
          y = Math.max(0D, height + (1.2D * flight) - (2.4D * flight * flight));
          k *= 1D - ease(span(tick, STRIKE + 6, STRIKE + 16));
        }
        case SLAM -> {
          y = (height * gathered * (1D - ease(span(tick, STRIKE - 1, STRIKE + 1)))) - (size.y() * span(tick, FADE_FROM, FADED));
          k = ease(span(tick, 0, 8)) * (tick >= FADED ? 0D : 1D);
        }
        case SINK -> {
          y = (-size.y() + ((size.y() + base) * gathered)) - ((base + size.y()) * ease(span(tick, FADE_FROM - 4, FADED)));
          k = tick >= FADED ? 0D : 1D;
        }
        case TOPPLE -> lean = DisplayRig.multiply(tilt,
            Quat.axisAngle(1F, 0F, 0F, (float) ((Math.PI / 2D) * ease(span(tick, STRIKE, STRIKE + 6)))));
        case PLUNGE -> y = tick < STRIKE ? height + (0.6D * (1D - gathered))
            : height - ((height - base) * ease(span(tick, STRIKE, STRIKE + 2)));
      }
      Quat turn = DisplayRig.multiply(outward(angle), lean);
      return part(items, round(r, angle, y), scaled(size, k), turn);
    }
  }

  /** A straight stroke on the ground from {@code from} to {@code to}, in the player's frame. */
  public record Stroke(Vec3 from, Vec3 to) {
  }

  /**
   * Strokes of {@code block} burned into the ground: each draws itself out from {@code appear}, the strokes one after
   * another over {@code stagger} ticks, and they thin away through the bloom.
   */
  public record Lines(Id block, List<Stroke> strokes, double width, int appear, int stagger) implements Motif {
    public Lines {
      strokes = List.copyOf(strokes);
    }

    /**
     * A sigil of radius {@code radius}: a circle of {@code segments} strokes, {@code spokes} spokes from the middle out
     * and a {@code star} of that many points drawn with chords.
     */
    public static Lines sigil(Id block, double radius, int segments, int spokes, int star, double width, int appear) {
      List<Stroke> strokes = new ArrayList<>();
      for (int index = 0; index < segments; index++) {
        strokes.add(new Stroke(round(radius, TAU * index / segments, 0D), round(radius, TAU * (index + 1) / segments, 0D)));
      }
      for (int index = 0; index < spokes; index++) {
        double angle = (Math.PI / 2D) + (TAU * index / spokes);
        strokes.add(new Stroke(round(radius * 0.3D, angle, 0D), round(radius * 0.95D, angle, 0D)));
      }
      int skip = Math.max(1, (star - 1) / 2);
      for (int index = 0; index < star; index++) {
        strokes.add(new Stroke(round(radius * 0.95D, (Math.PI / 2D) + (TAU * index / star), 0D),
            round(radius * 0.95D, (Math.PI / 2D) + (TAU * (index + skip) / star), 0D)));
      }
      return new Lines(block, strokes, width, appear, 6);
    }

    /** A clock face drawn through the gather: a rim of {@code segments} strokes and {@code marks} hour marks inside it. */
    public static Lines dial(Id block, double radius, int segments, int marks, double width) {
      List<Stroke> strokes = new ArrayList<>(segments + marks);
      for (int index = 0; index < segments; index++) {
        strokes.add(new Stroke(round(radius, TAU * index / segments, 0D), round(radius, TAU * (index + 1) / segments, 0D)));
      }
      for (int index = 0; index < marks; index++) {
        double angle = (Math.PI / 2D) + (TAU * index / marks);
        strokes.add(new Stroke(round(radius * 0.78D, angle, 0D), round(radius * 0.95D, angle, 0D)));
      }
      return new Lines(block, strokes, width, 0, STRIKE - 5);
    }

    /** A chalked square of side {@code side} round the player, drawn through the gather. */
    public static Lines square(Id block, double side, double width) {
      double half = side / 2D;
      Vec3 a = new Vec3(half, 0D, half);
      Vec3 b = new Vec3(-half, 0D, half);
      Vec3 c = new Vec3(-half, 0D, -half);
      Vec3 d = new Vec3(half, 0D, -half);
      return new Lines(block, List.of(new Stroke(a, b), new Stroke(b, c), new Stroke(c, d), new Stroke(d, a)), width, 1,
          STRIKE - 6);
    }

    /** Three gouges raked across the ground ahead of the player at the strike. */
    public static Lines claws(Id block, double length, double gap, double reach) {
      List<Stroke> strokes = new ArrayList<>(3);
      for (int index = 0; index < 3; index++) {
        double x = (index - 1) * gap;
        strokes.add(new Stroke(new Vec3(x + (length * 0.25D), 0D, reach + (length / 2D)),
            new Vec3(x - (length * 0.25D), 0D, reach - (length / 2D))));
      }
      return new Lines(block, strokes, 0.12D, STRIKE, 3);
    }

    /** Cracks splitting out across the ground from under the player at the strike. */
    public static Lines cracks(Id block, int count, double reach) {
      List<Stroke> strokes = new ArrayList<>(count * 2);
      for (int index = 0; index < count; index++) {
        double angle = (TAU * index / count) + (0.35D * Math.sin(index * 2.1D));
        double bend = angle + (0.3D * Math.cos(index * 1.7D));
        Vec3 knee = round(reach * 0.55D, angle, 0D);
        strokes.add(new Stroke(round(0.3D, angle, 0D), knee));
        strokes.add(new Stroke(knee, round(reach, bend, 0D)));
      }
      return new Lines(block, strokes, 0.1D, STRIKE, 4);
    }

    @Override
    public int parts() {
      return strokes.size();
    }

    @Override
    public Id look(int part) {
      return block;
    }

    @Override
    public boolean item(int part) {
      return false;
    }

    @Override
    public Transform pose(int part, int tick) {
      Stroke stroke = strokes.get(part);
      Vec3 delta = stroke.to().subtract(stroke.from());
      double length = Math.sqrt((delta.x() * delta.x()) + (delta.z() * delta.z()));
      int start = appear + ((part * stagger) / Math.max(1, strokes.size()));
      double drawn = ease(span(tick, start, start + 4));
      double thick = width * (1D - ease(span(tick, FADE_FROM - 4, FADED)));
      Vec3 size = drawn <= 0D || thick <= 0D ? NOTHING
          : new Vec3(Math.max(GONE, thick), 0.02D, Math.max(GONE, length * drawn));
      Quat turn = yaw(Math.atan2(delta.x(), delta.z()));
      Vec3 at = new Vec3(stroke.from().x(), 0.02D + (part * 0.0005D), stroke.from().z());
      return DisplayRig.pinned(at, turn, size, BASE_END);
    }
  }

  /** A flat ring of {@code count} slabs that runs out from {@code from} to {@code to} after {@code start}, thinning away. */
  public record Wave(Id block, int count, double from, double to, int start, int ticks, double thickness,
                     double height) implements Motif {
    @Override
    public int parts() {
      return count;
    }

    @Override
    public Id look(int part) {
      return block;
    }

    @Override
    public boolean item(int part) {
      return false;
    }

    @Override
    public Transform pose(int part, int tick) {
      double angle = TAU * part / count;
      if (tick < start || tick >= start + ticks) {
        return standing(round(from, angle, 0D), NOTHING, yaw(-angle));
      }
      double run = span(tick, start, start + ticks);
      double out = 1D - ((1D - run) * (1D - run));
      double r = from + ((to - from) * out);
      double left = 1D - run;
      Vec3 size = new Vec3(Math.max(GONE, thickness * left), Math.max(GONE, height * left),
          Math.max(GONE, (TAU * r / count) * 0.85D));
      return standing(round(r, angle, 0.02D), size, yaw(-angle));
    }
  }

  /** A column of {@code block} that shoots up from the ground at {@code start}, twists slowly and thins away. */
  public record Pillar(Id block, double width, double height, int start) implements Motif {
    @Override
    public int parts() {
      return 1;
    }

    @Override
    public Id look(int part) {
      return block;
    }

    @Override
    public boolean item(int part) {
      return false;
    }

    @Override
    public Transform pose(int part, int tick) {
      if (tick < start) {
        return standing(Vec3.ZERO, NOTHING, Quat.IDENTITY);
      }
      double tall = height * ease(span(tick, start, start + 3)) * (1D - ease(span(tick, FADE_FROM + 4, FADED)));
      double wide = width * (1D - (0.35D * span(tick, start + 3, FADE_FROM))) * fade(tick);
      return standing(Vec3.ZERO, scaled(new Vec3(wide, tall, wide), 1D), yaw(0.6D * span(tick, start, LENGTH)));
    }
  }

  /** {@code count} parts thrown out from {@code height} at {@code start}, arcing and tumbling, gone after {@code ticks}. */
  public record Burst(List<Id> looks, boolean items, int count, double size, double reach, double height, int start,
                      int ticks) implements Motif {
    public Burst {
      looks = List.copyOf(looks);
    }

    @Override
    public int parts() {
      return count;
    }

    @Override
    public Id look(int part) {
      return looks.get(part % looks.size());
    }

    @Override
    public boolean item(int part) {
      return items;
    }

    @Override
    public Transform pose(int part, int tick) {
      double angle = part * GOLDEN;
      double up = 0.35D + (0.5D * ((part * 0.618D) % 1D));
      double level = Math.sqrt(1D - (up * up));
      double flight = span(tick, start, start + ticks);
      Vec3 at = new Vec3(Math.cos(angle) * level * reach * flight,
          Math.max(0.05D, height + (reach * up * 1.2D * flight) - (1.6D * reach * flight * flight)),
          Math.sin(angle) * level * reach * flight);
      double k = tick < start || tick >= start + ticks ? 0D
          : ease(Math.min(1D, flight / 0.15D)) * (1D - ease(span(tick, start + (ticks / 2), start + ticks)));
      Quat tumble = Quat.axisAngle((float) Math.sin(angle), 0.5F, (float) Math.cos(angle), (float) (4D * Math.PI * flight));
      Vec3 dimensions = new Vec3(size, size, size);
      return items ? Stage.held(at, Math.max(GONE, size * k), tumble) : centred(at, scaled(dimensions, k), tumble);
    }
  }

  /** {@code count} parts that drift up from the ground within {@code radius} through the bloom, swaying, in and out. */
  public record Drift(List<Id> looks, boolean items, int count, double radius, double size, double rise,
                      int start) implements Motif {
    private static final int FLOAT = 16;

    public Drift {
      looks = List.copyOf(looks);
    }

    @Override
    public int parts() {
      return count;
    }

    @Override
    public Id look(int part) {
      return looks.get(part % looks.size());
    }

    @Override
    public boolean item(int part) {
      return items;
    }

    @Override
    public Transform pose(int part, int tick) {
      int own = start + (((part * 5) % count) * Math.max(0, FADED - FLOAT - start)) / count;
      double life = span(tick, own, own + FLOAT);
      double angle = part * GOLDEN;
      double r = radius * Math.sqrt((part + 0.5D) / count);
      double sway = 0.15D * Math.sin((life * TAU) + part);
      Vec3 at = new Vec3((Math.cos(angle) * r) + sway, 0.2D + (rise * life), (Math.sin(angle) * r) - sway);
      double k = tick < own || tick >= own + FLOAT ? 0D : Math.sin(Math.PI * life);
      Quat turn = yaw(angle + (life * Math.PI));
      return items ? Stage.held(at, Math.max(GONE, size * k), turn) : centred(at, scaled(new Vec3(size, size, size), k), turn);
    }
  }

  /**
   * Two clock hands flat on the ground under the player: the long one sweeps two turns and the short one a sixth
   * through the gather, both reaching twelve, straight ahead, on the strike.
   */
  public record Hands(Id block, double length, double width) implements Motif {
    @Override
    public int parts() {
      return 2;
    }

    @Override
    public Id look(int part) {
      return block;
    }

    @Override
    public boolean item(int part) {
      return false;
    }

    @Override
    public Transform pose(int part, int tick) {
      double left = 1D - ease(span(tick, 0, STRIKE));
      double angle = part == 0 ? -2D * TAU * left : -(Math.PI / 3D) * left;
      double reach = (part == 0 ? length : length * 0.6D) * ease(span(tick, 0, 5)) * fade(tick);
      double wide = (part == 0 ? width : width * 1.5D) * fade(tick);
      Vec3 size = scaled(new Vec3(wide, 0.03D * fade(tick), reach), 1D);
      return DisplayRig.pinned(new Vec3(0D, 0.04D + (part * 0.01D), 0D), yaw(angle), size, BASE_END);
    }
  }

  /**
   * An arch of {@code block} over the player, across their view: two piers and seven stones fly in one by one, the
   * keystone last, seated on the strike; after the bloom each stone shrinks away from the keystone outward.
   */
  public record Arch(Id block, double width, double rise) implements Motif {
    private static final int STONES = 7;
    private static final int PIERS = 4;

    @Override
    public int parts() {
      return PIERS + STONES;
    }

    @Override
    public Id look(int part) {
      return block;
    }

    @Override
    public boolean item(int part) {
      return false;
    }

    @Override
    public Transform pose(int part, int tick) {
      double radius = width / 2D;
      double cell = Math.min(0.75D, rise / 2D);
      Vec3 target;
      Vec3 start;
      Quat turn;
      Vec3 size;
      int arrive;
      int distance;
      if (part < PIERS) {
        double side = part % 2 == 0 ? -1D : 1D;
        int course = part / 2;
        target = new Vec3(side * radius, course * cell, 0D);
        start = target.add(side * 1.5D, -1.5D, 0D);
        turn = Quat.IDENTITY;
        size = new Vec3(cell, cell, 0.9D);
        arrive = 3 + (course * 2);
        distance = 4;
      } else {
        int stone = part - PIERS;
        double theta = Math.PI * (stone + 0.5D) / STONES;
        Vec3 out = new Vec3(Math.cos(theta), Math.sin(theta), 0D);
        target = new Vec3(radius * out.x(), (PIERS / 2D * cell) + (radius * out.y()) - (cell / 2D), 0D);
        distance = Math.abs(stone - (STONES / 2));
        start = distance == 0 ? target.add(0D, 1.6D, 0D) : target.add(out.multiply(2D));
        turn = Quat.axisAngle(0F, 0F, 1F, (float) (theta - (Math.PI / 2D)));
        size = new Vec3(cell, cell * 0.9D, 0.9D);
        arrive = STRIKE - (distance * 3);
      }
      double flown = ease(span(tick, arrive - 6, arrive));
      double settle = 0.06D * Math.sin(Math.PI * span(tick, arrive, arrive + 3));
      Vec3 at = start.add(target.subtract(start).multiply(flown)).add(0D, -settle, 0D);
      int leave = FADE_FROM - 4 + (distance * 2);
      double k = (0.3D + (0.7D * flown)) * (tick < arrive - 6 ? 0D : 1D) * (1D - ease(span(tick, leave, Math.min(FADED, leave + 8))));
      return standing(at, scaled(size, k), turn);
    }
  }

  /** A single large item at {@code height} that spins {@code turns} times through the gather and settles facing ahead. */
  public record Spin(Id item, double size, double height, double turns) implements Motif {
    @Override
    public int parts() {
      return 1;
    }

    @Override
    public Id look(int part) {
      return item;
    }

    @Override
    public boolean item(int part) {
      return true;
    }

    @Override
    public Transform pose(int part, int tick) {
      double left = 1D - ease(span(tick, 0, STRIKE));
      double k = ease(span(tick, 0, 6)) * fade(tick);
      double bob = 0.08D * Math.sin(TAU * span(tick, STRIKE, LENGTH));
      return Stage.held(new Vec3(0D, height + bob, 0D), Math.max(GONE, size * k), yaw(turns * TAU * left));
    }

    @Override
    public int step() {
      return 2;
    }
  }

  /** A block at chest height that thumps {@code beats} times through the gather, swells on the strike and is gone. */
  public record Pulse(Id block, double size, double height, int beats) implements Motif {
    @Override
    public int parts() {
      return 1;
    }

    @Override
    public Id look(int part) {
      return block;
    }

    @Override
    public boolean item(int part) {
      return false;
    }

    @Override
    public Transform pose(int part, int tick) {
      double bump = 0D;
      for (int beat = 0; beat < beats; beat++) {
        double at = 3D + (beat * (STRIKE - 4D) / Math.max(1, beats));
        bump = Math.max(bump, 1D - (Math.abs(tick - at) / 2.5D));
      }
      double swell = ease(span(tick, STRIKE - 2, STRIKE + 1));
      double k = ease(span(tick, 0, 3)) * (0.6D + (0.4D * bump) + (0.8D * swell)) * (1D - ease(span(tick, STRIKE + 1, STRIKE + 7)));
      return centred(new Vec3(0D, height, 0D), scaled(new Vec3(size, size, size), k), yaw(0.4D * span(tick, 0, STRIKE)));
    }

    @Override
    public int step() {
      return 2;
    }
  }
}
