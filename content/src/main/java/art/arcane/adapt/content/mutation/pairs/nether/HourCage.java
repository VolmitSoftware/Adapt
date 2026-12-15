package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.WitheringRoots;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The unmodded view of Withering Hour. Dark stems sprout pale hooks and drop away in sequence. */
final class HourCage {
  static final int HOURS = WitheringRoots.HOURS.size();
  private static final int OPEN_TICKS = 6;
  private static final int CLOSE_TICKS = 4;
  private static final int STEP_TICKS = 5;
  private static final int WITHER_TICKS = 6;
  private static final double GONE = 0.02D;
  private static final double RIB = 0.14D;
  private static final Id RIB_BLOCK = Id.minecraft("polished_blackstone");
  private static final Id MARK_BLOCK = Id.minecraft("bone_block");
  private static final Brightness DIM = new Brightness(9, 15);
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 FOOT = new Vec3(0D, 0.5D, 0.5D);

  private final DisplayRig rig;
  private final double radius;
  private final int ticks;
  private final List<Part> parts = new ArrayList<>();
  private final boolean[] withered = new boolean[HOURS];

  private HourCage(DisplayRig rig, double radius, int ticks) {
    this.rig = rig;
    this.radius = radius;
    this.ticks = ticks;
  }

  /** Opens the cage at {@code center} for {@code ticks}; does nothing when it cannot be shown. */
  static void open(ContentComponent owner, Loc center, double radius, int ticks, @Nullable PlayerRef cause) {
    DisplayRig rig = DisplayRig.open(owner, center, radius + 48D, ticks + 20, FxKind.FUNCTIONAL, cause,
        DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    HourCage cage = new HourCage(rig, Math.max(0.5D, radius), Math.max(OPEN_TICKS + CLOSE_TICKS + 1, ticks));
    cage.build();
    rig.reveal();
    rig.later(2, () -> {
      cage.poseAll(1D, OPEN_TICKS);
      rig.later(STEP_TICKS, () -> cage.step(2 + STEP_TICKS));
    });
  }

  static double swept(int age, int ticks) {
    int span = Math.max(1, ticks - CLOSE_TICKS - OPEN_TICKS);
    return Math.max(0D, Math.min(1D, (double) (age - OPEN_TICKS) / span));
  }

  /** Whether hour {@code hour} has withered at {@code swept}; the last hour never does. */
  static boolean passed(int hour, double swept) {
    return hour < HOURS - 1 && swept * HOURS >= hour + 1;
  }

  private void build() {
    for (int hour = 0; hour < HOURS; hour++) {
      WitheringRoots root = WitheringRoots.HOURS.get(hour);
      bar(RIB_BLOCK, root.foot(), root.elbow(), RIB, hour, DIM);
      bar(MARK_BLOCK, root.elbow(), root.thorn(), RIB * 0.54D, hour, LIT);
    }
  }

  /** A square bar of {@code thickness} from {@code from} to {@code to}, both in radii. */
  private void bar(Id block, Vec3 from, Vec3 to, double thickness, int hour, Brightness light) {
    Vec3 along = to.subtract(from);
    double length = along.length() * radius;
    Vec3 x = along.normalize();
    Vec3 side = new Vec3(-x.z(), 0D, x.x());
    Vec3 z = side.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : side.normalize();
    Vec3 y = z.cross(x);
    add(block, from, DisplayRig.basis(x, y, z), new Vec3(length * 1.04D, thickness, thickness), FOOT, hour, light);
  }

  private @Nullable Part add(Id block, Vec3 at, Quat orient, Vec3 size, Vec3 pivot, int hour,
                             Brightness light) {
    Part part = new Part(at, orient, size, pivot, hour, null);
    DisplayRef shown = rig.block(block, pose(part, GONE, GONE), light);
    if (shown == null) {
      return null;
    }
    Part placed = part.with(shown);
    parts.add(placed);
    return placed;
  }

  private void step(int age) {
    if (age >= ticks - CLOSE_TICKS) {
      poseAll(GONE, CLOSE_TICKS);
      rig.later(CLOSE_TICKS + 1, rig::close);
      return;
    }
    rig.reveal();
    double swept = swept(age + STEP_TICKS, ticks);
    for (int hour = 0; hour < HOURS; hour++) {
      if (!withered[hour] && passed(hour, swept)) {
        withered[hour] = true;
        for (Part part : parts) {
          if (part.hour() == hour) {
            rig.pose(part.display(), pose(part, 1D, GONE), WITHER_TICKS);
          }
        }
      }
    }
    rig.later(STEP_TICKS, () -> step(age + STEP_TICKS));
  }

  private void poseAll(double size, int ticks) {
    for (Part part : parts) {
      if (!withered[part.hour()]) {
        rig.pose(part.display(), pose(part, size, size), ticks);
      }
    }
  }

  /** {@code part} set {@code place} of the way out from the centre at {@code size} of its full size. */
  private Transform pose(Part part, double place, double size) {
    return DisplayRig.pinned(part.at().multiply(radius * place), part.orient(), part.size().multiply(size), part.pivot());
  }

  private record Part(Vec3 at, Quat orient, Vec3 size, Vec3 pivot, int hour, DisplayRef display) {
    private Part with(DisplayRef shown) {
      return new Part(at, orient, size, pivot, hour, shown);
    }
  }
}
