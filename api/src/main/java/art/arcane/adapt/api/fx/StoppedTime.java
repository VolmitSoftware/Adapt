package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

/**
 * Local poses for stopped time. Both display clients and mesh clients sample the same paths. Heights are relative to the
 * field centre; a {@link Floor} keeps every piece above the ground under it.
 */
@ApiStatus.Experimental
public enum StoppedTime {
  STASIS(30, 12, 12),
  FROZEN(35, 8, 10);

  /** Stasis: sand grains hang in tufts of three, then amethyst plates. */
  public static final int TUFTS = 8;
  public static final int GRAINS = TUFTS * 3;
  /** Frozen Moment: five splits of five crystal sections, then two sand grains per split. */
  public static final int SPLITS = 5;
  public static final int SECTIONS = 5;
  public static final int FISSURES = SPLITS * SECTIONS;
  /** Edge of a sand grain seen from 4 blocks or nearer. */
  public static final double GRAIN = 0.07D;
  /** How far a tuft's grains sit from its centre at most, before the small-field shrink. */
  public static final double TUFT_SPREAD = 0.18D;
  /** Furthest a frozen crystal stands from the point under the centre, and its tallest and shortest height. */
  public static final double FISSURE_REACH = 3.0D;
  public static final double FISSURE_TALLEST = 1.3D;
  public static final double FISSURE_SHORTEST = 0.5D;
  /** How far below a frozen centre the ground may lie, and how far a split's end may stray from it. */
  public static final double FROZEN_FLOOR_REACH = 3.0D;
  public static final double SPLIT_STEP = 1.0D;
  public static final int SAND_TINT = 0xE3CFA0;
  public static final int BRASS_TINT = 0xC9A24A;
  public static final int AMETHYST_TINT = 0xA47BD6;
  public static final int AMETHYST_PALE = 0xCBA9F2;
  public static final int FROZEN_DEEP = 0x9A6FD0;
  public static final int FROZEN_PALE = 0xC9A6F0;
  private static final Id SAND = Id.minecraft("sand");
  private static final Id AMETHYST = Id.minecraft("amethyst_block");
  private static final double GOLDEN = Math.PI * (3.0D - Math.sqrt(5.0D));
  private static final double SEAM_LIFT = 0.03D;
  /** Ground height assumed for frozen grains when no floor is in reach: the centre stands a block up. */
  private static final double ASSUMED_FLOOR = -1.0D;

  private final int parts;
  private final int lock;
  private final int release;

  StoppedTime(int parts, int lock, int release) {
    this.parts = parts;
    this.lock = lock;
    this.release = release;
  }

  public int parts() { return parts; }
  public int lock() { return lock; }
  public int release() { return release; }

  /** Ground heights round a field centre, relative to it; NaN where no ground is in reach. */
  @FunctionalInterface
  public interface Ground {
    double floorAt(double dx, double dz);
  }

  /**
   * The ground under a field: its height relative to the centre (NaN when there is none in reach) and, for Frozen Moment,
   * a bit per split whose end found ground near that height.
   */
  public record Floor(double height, int splits) {
    public static final Floor NONE = new Floor(Double.NaN, 0);

    public boolean present() {
      return !Double.isNaN(height);
    }
  }

  /** How many blocks a ground probe for a field of {@code radius} searches, so it reaches every floor {@link #floor} keeps. */
  public int groundReach(double radius) {
    return Math.max(3, (int) Math.ceil(floorReach(radius)));
  }

  private double floorReach(double radius) {
    return this == STASIS ? radius : FROZEN_FLOOR_REACH;
  }

  /** Probes {@code ground} under the centre and, for Frozen Moment, under each split's end. */
  public Floor floor(double radius, Ground ground) {
    double under = ground.floorAt(0.0D, 0.0D);
    double reach = floorReach(radius);
    if (Double.isNaN(under) || under < -reach) {
      return Floor.NONE;
    }
    int keep = 0;
    if (this == FROZEN) {
      for (int split = 0; split < SPLITS; split++) {
        Vec3 end = heading(split).multiply(splitReach(split, radius));
        double at = ground.floorAt(end.x(), end.z());
        if (!Double.isNaN(at) && Math.abs(at - under) <= SPLIT_STEP) {
          keep |= 1 << split;
        }
      }
    }
    return new Floor(under, keep);
  }

  /** Whether part {@code i} shows over {@code floor}: a frozen crystal only stands on ground its split found. */
  public boolean drawn(int i, Floor floor) {
    return this == STASIS || i >= FISSURES || (floor.splits() >> (i / SECTIONS) & 1) != 0;
  }

  public Id material(int i) {
    return this == STASIS ? (i < GRAINS ? SAND : AMETHYST) : (i < FISSURES ? AMETHYST : SAND);
  }

  public int tint(int i) {
    if (this == STASIS) {
      return i < GRAINS ? (i % 3 == 0 ? BRASS_TINT : SAND_TINT) : (i % 2 == 0 ? AMETHYST_TINT : AMETHYST_PALE);
    }
    return i < FISSURES ? (i % SECTIONS < 3 ? FROZEN_DEEP : FROZEN_PALE) : SAND_TINT;
  }

  public FxPiece shape(int i) {
    if (this == STASIS) {
      return i < GRAINS ? FxPiece.FRAGMENT : FxPiece.PLATE;
    }
    return i < FISSURES ? FxPiece.SHARD : FxPiece.FRAGMENT;
  }

  public Transform pose(int i, double radius, double age, double released, Floor floor) {
    Transform pose = this == STASIS ? stasis(i, radius, age, released, floor)
        : i < FISSURES ? fissure(i, radius, age, released, floor) : forkGrain(i, radius, age, released, floor);
    return floor.present() ? clamp(pose, floor.height()) : pose;
  }

  /** Where a stasis piece hangs once locked, relative to the centre. */
  public Vec3 spot(int i, double radius) {
    if (i < GRAINS) {
      int tuft = i / 3;
      int grain = i % 3;
      double turn = grain * 2.1D + tuft;
      Vec3 scatter = new Vec3(Math.cos(turn), 0.6D * Math.sin(grain * 1.3D + tuft * 0.7D), Math.sin(turn)).normalize()
          .multiply((0.08D + 0.05D * grain) * Math.min(1.0D, radius * 0.2D));
      return tuftCentre(tuft, radius).add(scatter);
    }
    int plate = i - GRAINS;
    double share = 0.5D + 0.3D * fraction(plate * 0.381966D);
    double y = -0.2D + 0.8D * fraction(plate * 0.618034D + 0.3D);
    double across = Math.sqrt(1.0D - y * y);
    double turn = plate * 1.047D + 0.4D;
    return new Vec3(Math.cos(turn) * across, y, Math.sin(turn) * across).multiply(share * radius);
  }

  /** The middle of a hanging tuft of sand: golden-angle turns, mostly above the centre, 0.3 to 0.95 of the radius out. */
  public Vec3 tuftCentre(int tuft, double radius) {
    double y = -0.35D + 1.25D * (tuft + 0.5D) / TUFTS;
    double across = Math.sqrt(1.0D - y * y);
    double turn = tuft * GOLDEN;
    double share = 0.3D + 0.65D * fraction(tuft * 0.618034D + 0.1D);
    return new Vec3(Math.cos(turn) * across, y, Math.sin(turn) * across).multiply(share * radius);
  }

  /** How much bigger a piece this far from the centre is drawn, so the caster at the centre can still read it. */
  public static double distanceScale(double distance) {
    return Math.max(1.0D, Math.min(2.5D, distance / 4.0D));
  }

  private Transform stasis(int i, double radius, double age, double released, Floor floor) {
    Vec3 spot = spot(i, radius);
    double factor = distanceScale(spot.length());
    double out = Ease.OUT_QUAD.apply(age / lock);
    double free = released / release;
    double fall = Ease.IN_QUAD.apply(free / 0.6D);
    double fade = free <= 0.6D ? 1.0D : Math.max(0.0D, 1.0D - (free - 0.6D) / 0.4D);
    Vec3 full = i < GRAINS ? new Vec3(GRAIN, GRAIN, GRAIN).multiply(factor) : new Vec3(0.14D, 0.22D, 0.02D).multiply(factor);
    Vec3 scale = full.multiply((0.15D + 0.85D * out) * Math.max(0.01D, fade));
    Quat turn = i < GRAINS ? Quat.axisAngle(0, 1, 0, (float) (i * 1.7D))
        : DisplayRig.multiply(Quat.axisAngle(0, 1, 0, (float) ((i - GRAINS) * 1.1D)), Quat.axisAngle(1, 0, 0, 0.3F));
    Vec3 held = spot.multiply(out);
    double ground = floor.present() ? floor.height() : held.y() - radius;
    double y = held.y() + (Math.min(held.y(), ground) - held.y()) * fall;
    return new Transform(held.withY(y), turn, scale, Quat.IDENTITY);
  }

  private static Vec3 heading(int split) {
    double angle = split * 2.4D + 0.13D * Math.cos(split * 3.0D);
    return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
  }

  private static double lean(double radius) {
    return Math.min(0.25D, 0.05D * radius);
  }

  private static double splitReach(int split, double radius) {
    double share = 0.35D + 0.2D * ((split * 3 % 5) / 4.0D);
    return Math.min(FISSURE_REACH - lean(radius), share * radius);
  }

  private static double tall(int split) {
    return FISSURE_SHORTEST + (FISSURE_TALLEST - FISSURE_SHORTEST) * ((split * 2 % 5) / 4.0D);
  }

  /** The joints of one split, in blocks from the centre: root, foot, knee, tip, fork and fork tip. */
  private static Vec3[] joints(int split, double radius, double ground) {
    Vec3 dir = heading(split);
    double hand = split % 2 == 0 ? 1.0D : -1.0D;
    Vec3 side = new Vec3(-dir.z(), 0.0D, dir.x()).multiply(hand);
    double tall = tall(split);
    double lean = lean(radius);
    Vec3 root = dir.multiply(0.05D * radius).withY(ground + SEAM_LIFT);
    Vec3 foot = dir.multiply(splitReach(split, radius)).withY(ground + SEAM_LIFT);
    Vec3 knee = foot.add(side.multiply(0.08D)).add(0.0D, tall * 0.55D, 0.0D);
    Vec3 tip = foot.add(dir.multiply(lean)).add(0.0D, tall - SEAM_LIFT - 0.05D, 0.0D);
    Vec3 fork = foot.add(dir.multiply(lean * 0.6D)).add(side.multiply(0.16D)).add(0.0D, tall * 0.45D, 0.0D);
    Vec3 forkTip = fork.add(side.multiply(0.08D)).add(0.0D, tall * 0.2D, 0.0D);
    return new Vec3[]{root, foot, knee, tip, fork, forkTip};
  }

  /** Five splits, each a seam along the ground and a crystal with a fork standing at its end. Growth runs out from the root. */
  private Transform fissure(int i, double radius, double age, double released, Floor floor) {
    int split = i / SECTIONS;
    int section = i % SECTIONS;
    double hand = split % 2 == 0 ? 1.0D : -1.0D;
    double ground = floor.present() ? floor.height() : ASSUMED_FLOOR;
    Vec3[] joint = joints(split, radius, ground);
    double grow = Ease.LINEAR.apply((age - split % 3 - switch (section) {
      case 0 -> 0;
      case 1, 3 -> 2;
      default -> 4;
    }) / 2.0D);
    double fall = Ease.LINEAR.apply((released - (i * 3 % 5)) / (release - 4.0D));
    Vec3 from = switch (section) {
      case 0 -> joint[0];
      case 1, 3 -> joint[1];
      case 2 -> joint[2];
      default -> joint[4];
    };
    Vec3 to = switch (section) {
      case 0 -> joint[1];
      case 1 -> joint[2];
      case 2 -> joint[3];
      case 3 -> joint[4];
      default -> joint[5];
    };
    Vec3 delta = to.subtract(from);
    Vec3 up = delta.normalize();
    Vec3 side = up.cross(Math.abs(up.y()) < 0.7D ? Vec3.UP : heading(split)).normalize();
    Quat tilt = Quat.axisAngle(0, 0, 1, (float) (fall * hand * (section + 1) * 0.52D));
    double size = 0.005D + 0.995D * grow * (1.0D - fall * fall);
    double width = (section == 0 ? 0.06D : section < 3 ? 0.12D : 0.07D) * size;
    Vec3 at = from.add(delta.multiply(grow * 0.5D)).add(fall * 0.14D * hand, -fall * fall * (tall(split) + 0.3D), 0.0D);
    return new Transform(at, DisplayRig.multiply(DisplayRig.basis(side, up, side.cross(up)), tilt),
        new Vec3(width, delta.length() * size, width * 0.67D), Quat.IDENTITY);
  }

  /** Two sand grains caught in the fork of each split, low between the crystal and its branch. */
  private Transform forkGrain(int i, double radius, double age, double released, Floor floor) {
    int split = (i - FISSURES) / 2;
    int grain = (i - FISSURES) % 2;
    double ground = floor.present() ? floor.height() : ASSUMED_FLOOR;
    Vec3[] joint = joints(split, radius, ground);
    Vec3 at = joint[1].add(joint[4].subtract(joint[1]).multiply(0.3D + 0.25D * grain));
    double grow = Ease.LINEAR.apply((age - split % 3 - 3) / 2.0D);
    double free = released / release;
    double fade = Math.max(0.01D, 1.0D - free);
    double y = at.y() - (at.y() - ground) * Ease.IN_QUAD.apply(free * 1.5D);
    return new Transform(at.withY(y), Quat.axisAngle(0, 1, 0, (float) (i * 1.3D)),
        new Vec3(GRAIN, GRAIN, GRAIN).multiply((0.05D + 0.95D * grow) * fade), Quat.IDENTITY);
  }

  /** Lifts {@code pose} so its lowest point is no lower than {@code floor}. */
  private static Transform clamp(Transform pose, double floor) {
    double half = halfHeight(pose);
    double lowest = floor + half;
    if (pose.translation().y() >= lowest) {
      return pose;
    }
    return new Transform(pose.translation().withY(lowest), pose.leftRotation(), pose.scale(), pose.rightRotation());
  }

  /** Half the vertical extent of a box posed by {@code pose}. */
  public static double halfHeight(Transform pose) {
    Vec3 scale = pose.scale();
    Quat turn = pose.leftRotation();
    return 0.5D * (Math.abs(DisplayRig.rotate(turn, new Vec3(scale.x(), 0.0D, 0.0D)).y())
        + Math.abs(DisplayRig.rotate(turn, new Vec3(0.0D, scale.y(), 0.0D)).y())
        + Math.abs(DisplayRig.rotate(turn, new Vec3(0.0D, 0.0D, scale.z())).y()));
  }

  private static double fraction(double value) {
    return value - Math.floor(value);
  }
}
