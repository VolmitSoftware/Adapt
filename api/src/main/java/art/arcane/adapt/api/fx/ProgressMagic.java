package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/** Paths relative to the event, shared by the display and client renderers. Times are in game ticks. */
@ApiStatus.Experimental
public enum ProgressMagic {
  LEVEL_UP(34,
      new Flight(0, 24, 0.16, false, List.of(
          new Vec3(-1.45, 0.28, -0.8), new Vec3(-0.32, 0.17, 0.65), new Vec3(1.16, 0.95, 0.35),
          new Vec3(0.68, 2.02, -0.74), new Vec3(-0.58, 2.45, -0.26), new Vec3(-0.8, 3.16, 0.49))),
      new Flight(8, 22, 0.095, true, List.of(
          new Vec3(0.12, 0.33, 0.68), new Vec3(-0.95, 0.98, 0.58),
          new Vec3(-0.52, 1.99, -0.68), new Vec3(0.6, 2.65, -0.46)))),
  LEARN(30, new Flight(0, 20, 0.13, false, List.of(
      new Vec3(-1.8, 1.83, -0.62), new Vec3(-1.1, 0.76, 0.57), new Vec3(0.23, 0.64, 0.82),
      new Vec3(0.88, 1.55, 0.14), new Vec3(0.47, 1.39, -0.38)))),
  DISCOVER(26, new Flight(0, 16, 0.11, false, List.of(
      new Vec3(-0.44, 0.18, -0.11), new Vec3(0.27, 0.45, 0.31),
      new Vec3(0.51, 1.06, -0.18), new Vec3(0.04, 0.96, -0.23)))),
  MASTERWORK(84,
      // Both stars cross overhead at tick 20 before peeling off in different directions.
      new Flight(0, 40, 0.19, false, List.of(
          new Vec3(-3.1, 1.41, -1.2), new Vec3(-1.61, 0.21, 0.77), new Vec3(0.7, 0.53, 1.53),
          new Vec3(1.43, 1.72, 0.46), new Vec3(0, 2.28, 0), new Vec3(-1.87, 2.83, -0.85),
          new Vec3(-2.1, 3.96, -0.25), new Vec3(-1.5, 4.29, 0.68), new Vec3(-1.24, 3.97, 1.12))),
      new Flight(4, 36, 0.14, true, List.of(
          new Vec3(2.72, 0.34, -1.1), new Vec3(0.59, 0.76, -1.49), new Vec3(-1.21, 1.65, -0.49),
          new Vec3(0, 2.28, 0), new Vec3(1.85, 2.8, 1.24), new Vec3(2.34, 4.07, 0.47),
          new Vec3(1.99, 4.83, -0.83))),
      new Flight(32, 62, 0.13, false, List.of(
          new Vec3(1.74, 2.57, -1.12), new Vec3(1.44, 1.22, 0.47), new Vec3(0.22, 0.92, 1.67),
          new Vec3(-1.63, 1.84, 1.23), new Vec3(-1.33, 2.52, 0.04), new Vec3(-0.26, 2.91, -0.79))),
      new Flight(54, 74, 0.17, true, List.of(
          new Vec3(-1.52, 2.5, -0.38), new Vec3(0.54, 2.29, -0.98), new Vec3(1.45, 3.13, 0.29),
          new Vec3(0.36, 4.1, 1.35), new Vec3(-0.74, 4.8, 0.31))));

  public static final int GOLD = 0xFFD36A;
  public static final int IVORY = 0xFFF6C9;
  public static final int TRAIL_TICKS = 7;
  public static final int SPARKS = 5;
  /** Widest the moving tip is drawn, in blocks, however wide its stroke. */
  public static final double HEAD_MOST = 0.9;
  /**
   * The rank seal: a ring laid at the feet in the skill's material that opens from {@link #SEAL_INNER} to
   * {@link #SEAL_OUTER} blocks over {@link #SEAL_OPEN} ticks, holds, and is gone by {@link #SEAL_TICKS}. It never rises
   * past the shins, so it marks a level-up from a distance without covering the player.
   */
  public static final int SEAL_TICKS = 22;
  public static final int SEAL_OPEN = 8;
  public static final double SEAL_INNER = 0.45;
  public static final double SEAL_OUTER = 1.05;
  /** Width of the seal's ring, in blocks. */
  public static final double SEAL_BAND = 0.16;
  /** Height of the low rim that stands on the seal's edge, in blocks. */
  public static final double SEAL_RIM = 0.22;
  private final int ticks;
  private final List<Flight> flights;

  ProgressMagic(int ticks, Flight... flights) {
    this.ticks = ticks;
    this.flights = List.of(flights);
  }

  public int ticks() {
    return ticks;
  }

  public List<Flight> flights() {
    return flights;
  }

  /** The seal's radius at {@code tick}. */
  public static double sealRadius(double tick) {
    return SEAL_INNER + (SEAL_OUTER - SEAL_INNER) * Ease.OUT_QUAD.apply(tick / SEAL_OPEN);
  }

  /** How much of the seal shows at {@code tick}: in over two ticks, held, and out from tick 12; 0 outside its life. */
  public static double sealStrength(double tick) {
    if (tick < 0 || tick >= SEAL_TICKS) {
      return 0;
    }
    return Ease.SMOOTH.apply(tick / 2) * Ease.SMOOTH.apply((SEAL_TICKS - tick) / (SEAL_TICKS - 12D));
  }

  /** {@code rgb} lifted 55 percent toward white: the hot core of a stroke drawn in that colour. */
  public static int lit(int rgb) {
    return (lift((rgb >> 16) & 255) << 16) | (lift((rgb >> 8) & 255) << 8) | lift(rgb & 255);
  }

  private static int lift(int channel) {
    return (int) Math.round(channel + (255 - channel) * 0.55);
  }

  /** The skill's own gesture. Add-on skills without a score keep the default paths. */
  public List<Flight> flights(Id skill, int level) {
    return SkillFlourishes.resolve(this, skill, level);
  }

  /** A mutated line keeps the lead's movement. Its partner answers from the other side in gold. */
  public List<Flight> flights(Id skill, int level, Id partner) {
    List<Flight> lead = flights(skill, level);
    if (this != LEVEL_UP || partner == null) {
      return lead;
    }
    Flight echo = flights(partner, level).get(0);
    int duration = Math.min(18, echo.end() - echo.start());
    int start = Math.min(6, lead.get(0).end() / 2);
    Flight answer = new Flight(start, start + duration, echo.width() * 0.83, true,
        echo.path().stream().map(v -> new Vec3(-v.x(), v.y(), -v.z())).toList(), echo.wake());
    return List.of(lead.get(0), answer);
  }

  /** The shorter, single stroke for a Mastery purchase. */
  public static List<Flight> mastery(Id skill, Id mastery) {
    return MasteryFlourishes.resolve(skill, mastery);
  }

  /** Texture at the moving tip. Loose sparks keep the tiny star. */
  public PackLook brush(Id skill) {
    return this == LEVEL_UP || this == MASTERWORK ? SkillFlourishes.brush(skill) : PackLook.STAR;
  }

  public record Spark(Vec3 at, double size, double turn) {
  }

  /** The material the gesture moves. Loose motes fly like it and the client draws them as it. */
  public enum Wake {
    EMBER, CHIP, SPRAY, LEAF, ASH, THREAD, ECHO, INK, DUST, VEIL, GLINT, THORN,
    /** Spray whose last two motes fork down like a small lightning strike. */
    STORM
  }

  /** The star flies through each waypoint in order. Its tail and loose sparks can linger after it stops. */
  public record Flight(int start, int end, double width, boolean gold, List<Vec3> path, Wake wake) {
    public Flight(int start, int end, double width, boolean gold, List<Vec3> path) {
      this(start, end, width, gold, path, Wake.EMBER);
    }

    public Flight {
      path = List.copyOf(path);
      if (path.size() < 2 || end <= start) {
        throw new IllegalArgumentException("A flight needs two points and positive duration");
      }
    }

    /** Catmull-Rom interpolation keeps the tangent continuous through hand-placed turns. */
    public Vec3 point(double tick) {
      double position = Ease.LINEAR.apply((tick - start) / (end - start)) * (path.size() - 1);
      int i = Math.min((int) position, path.size() - 2);
      double t = position - i;
      Vec3 a = path.get(i);
      Vec3 b = path.get(i + 1);
      Vec3 in = b.subtract(path.get(Math.max(0, i - 1))).multiply(0.5);
      Vec3 out = path.get(Math.min(path.size() - 1, i + 2)).subtract(a).multiply(0.5);
      return a.add(b.subtract(a).multiply(Ease.SMOOTH.apply(t)))
          .add(in.multiply(t * (1 - t) * (1 - t))).subtract(out.multiply(t * t * (1 - t)));
    }

    /** Use the same seven segments to keep a growing branch or seam visible until it is complete. */
    public Vec3 trailPoint(double tick, double lag) {
      double span = switch (wake) {
        case GLINT, THREAD, VEIL -> 1.0;
        case LEAF, SPRAY, STORM, ASH -> 0.76;
        case THORN, INK -> 0.62;
        default -> 0.0;
      };
      double oldest = Math.min(tick - TRAIL_TICKS, start + (1 - span) * (end - start));
      if (span == 0 || tick <= start + TRAIL_TICKS) {
        return point(tick - lag);
      }
      double catchUp = Ease.SMOOTH.apply((tick - end) / TRAIL_TICKS);
      double head = Math.min(end, tick);
      double extent = (head - oldest) * (1 - catchUp);
      return point(head - extent * lag / TRAIL_TICKS);
    }

    public double thickness(double tick, double lag) {
      double taper = 1 - lag / TRAIL_TICKS;
      taper = switch (wake) {
        case CHIP, THORN -> taper * taper;
        case LEAF, SPRAY, STORM -> taper * (0.45 + Math.sin(4 * lag / TRAIL_TICKS));
        case THREAD, GLINT -> Math.sqrt(taper);
        case VEIL -> Math.sin(Math.PI * taper) * 0.84;
        default -> taper;
      };
      return width * taper * Ease.SMOOTH.apply((tick - start) / 3) * Ease.SMOOTH.apply((end + TRAIL_TICKS - tick) / 6);
    }

    /** The head flares at the end. Detach each mote at its own waypoint. */
    public Spark spark(int index, double tick) {
      if (index == 0) {
        double shine = Ease.OUT_QUAD.apply((tick - start) / 3) * Ease.SMOOTH.apply((end + 7 - tick) / 6);
        double flare = Math.max(0, 1 - Math.abs(tick - end) / 4);
        double size = switch (wake) {
          case VEIL, INK, THREAD -> 2.35 + 0.6 * flare;
          case THORN, CHIP, SPRAY, STORM -> 1.6 + 0.95 * flare;
          default -> 2.6 + 1.55 * flare;
        };
        double turn = switch (wake) {
          case GLINT, INK, SPRAY, STORM, ASH, ECHO -> 0.14 * Math.sin(tick * 0.35);
          case LEAF, THREAD, VEIL, THORN -> 0.42 * Math.sin(tick * 0.23);
          default -> tick * (gold ? -0.09 : 0.12);
        };
        return new Spark(point(tick), Math.min(HEAD_MOST, width * size * shine), turn);
      }
      double birth = start + (end - start) * switch (index) {
        case 1 -> 0.17;
        case 2 -> 0.49;
        case 3 -> 0.69;
        default -> 0.94;
      };
      double side = index % 2 == 0 ? -1 : 1;
      Vec3 origin = point(birth);
      if (wake == Wake.STORM && index >= 3) {
        return fork(origin, Ease.LINEAR.apply((tick - birth) / 6), side, index);
      }
      double t = Ease.LINEAR.apply((tick - birth) / 10);
      if (t <= 0 || t >= 1) {
        return new Spark(origin, 0, 0);
      }
      double depth = (index < 3 ? 0.45 : -0.38) * t;
      Vec3 at = switch (wake) {
        case CHIP -> origin.add(0.51 * side * t, 1.7 * t * (0.83 - t), depth);
        case SPRAY, STORM -> origin.add(0.69 * t, t * (1.7 + side * 0.35 - 2.1 * t), depth);
        case LEAF -> origin.add(side * 0.28 * Math.sin(t * 6), 0.36 * Math.sin(t * 4), depth);
        case ASH -> origin.add(0.18 * Math.sin(8 * t + index) * t, 0.96 * t, depth * 0.45);
        case THREAD -> point(birth + 4 * t).add(0, side * 0.12 * Math.sin(6 * t), 0);
        case ECHO -> point(birth - 5 * t);
        case INK -> origin.add(0.07 * side * t, -0.74 * t * t, depth * 0.3);
        case DUST -> origin.add(0.31 * side * t, 0.23 * t, depth);
        case VEIL -> origin.add(0.08 * side * t, 0.09 * t, -0.63 * t);
        case GLINT -> origin;
        case THORN -> origin.add(origin.subtract(point(birth - 1)).multiply(1.4 * t));
        case EMBER -> origin.add(side * (0.34 * t + 0.13 * Math.sin(t * 5)), t * (1.18 - 1.42 * t), depth);
      };
      double twinkle = Math.sin(Math.PI * t) * (1 + 0.34 * Math.sin(12 * t + index));
      return new Spark(at, width * 1.42 * twinkle, side * (index + 2.4 * t));
    }

    /** Falls 0.6 below its waypoint over six ticks, stepping 0.08 to alternate sides at each third. */
    private Spark fork(Vec3 origin, double t, double side, int index) {
      if (t <= 0 || t >= 1) {
        return new Spark(origin, 0, 0);
      }
      double step = (int) (t * 3) % 2 == 0 ? side : -side;
      double twinkle = Math.sin(Math.PI * t) * (1 + 0.34 * Math.sin(12 * t + index));
      return new Spark(origin.add(0.08 * step, -0.6 * t, 0), width * 1.42 * twinkle, side * (index + 2.4 * t));
    }
  }
}
