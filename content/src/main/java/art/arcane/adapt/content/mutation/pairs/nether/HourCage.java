package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Withering Hour as display entities, for players whose client does not draw it: a cage of twelve blackstone ribs
 * under a wither skull, over twelve bone hour marks. A pale hand goes round once in the field's life and each hour
 * it passes withers, rib and mark, so the cage empties sunwise; the last hour stands until the field closes.
 */
final class HourCage {
  static final int HOURS = 12;
  private static final int OPEN_TICKS = 6;
  private static final int CLOSE_TICKS = 4;
  private static final int STEP_TICKS = 5;
  private static final int WITHER_TICKS = 6;
  private static final int PACK_STEP_TICKS = 5;
  private static final double FACE = 0.6D;
  private static final double GONE = 0.02D;
  private static final double RIB = 0.14D;
  private static final Id RIB_BLOCK = Id.minecraft("polished_blackstone");
  private static final Id MARK_BLOCK = Id.minecraft("bone_block");
  private static final Id HAND_BLOCK = Id.minecraft("light_blue_stained_glass");
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Brightness DIM = new Brightness(9, 15);
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 FOOT = new Vec3(0D, 0.5D, 0.5D);
  private static final Vec3 CENTRED = new Vec3(0.5D, 0.5D, 0.5D);

  private final DisplayRig rig;
  private final double radius;
  private final int ticks;
  private final List<Part> parts = new ArrayList<>();
  private final boolean[] withered = new boolean[HOURS];
  private @Nullable Part hand;

  private HourCage(DisplayRig rig, double radius, int ticks) {
    this.rig = rig;
    this.radius = radius;
    this.ticks = ticks;
  }

  /** Opens the cage at {@code center} for {@code ticks}; does nothing when it cannot be shown. */
  static void open(ContentComponent owner, Loc center, double radius, int ticks, @Nullable PlayerRef cause) {
    DisplayRig rig = DisplayRig.open(owner, center, radius + 48D, ticks + 20, FxKind.FUNCTIONAL, cause,
        PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    HourCage cage = new HourCage(rig, Math.max(0.5D, radius), Math.max(OPEN_TICKS + CLOSE_TICKS + 1, ticks));
    packCage(owner, center, cage.radius, cage.ticks, cause);
    cage.build();
    rig.reveal();
    rig.later(2, () -> {
      cage.poseAll(1D, OPEN_TICKS);
      rig.later(STEP_TICKS, () -> cage.step(2 + STEP_TICKS));
    });
  }

  /**
   * The cage for pack viewers: a dome of ribs over a dial of hour marks, and a pale hand that goes round once in the
   * field's life.
   */
  private static void packCage(ContentComponent owner, Loc center, double radius, int ticks, @Nullable PlayerRef cause) {
    PackScene scene = PackScene.open(owner, center, radius + 48D, ticks + 20, FxKind.FUNCTIONAL, cause, 0.6D);
    if (scene == null) {
      return;
    }
    int sweep = Math.max(1, ticks - CLOSE_TICKS - OPEN_TICKS);
    scene.part(PackLook.HOUR_CAGE, null, Vec3.ZERO, new Vec3(radius, radius, radius), Quat.IDENTITY, 0D);
    double dial = radius * 0.98D;
    scene.part(PackLook.HOUR_DIAL, null, new Vec3(0D, FACE, 0D), new Vec3(dial, 1D, dial), Quat.IDENTITY, 0D);
    double reach = radius * 0.9D;
    scene.part(PackLook.HOUR_HAND, null, new Vec3(0D, FACE + 0.03D, 0D), new Vec3(reach, 1D, reach), Quat.IDENTITY,
        -(Math.PI * 2D * PACK_STEP_TICKS) / sweep);
    scene.start(OPEN_TICKS, PACK_STEP_TICKS);
    scene.later(Math.max(OPEN_TICKS + 3, ticks - CLOSE_TICKS), () -> scene.end(CLOSE_TICKS + 2, 0.6D));
  }

  /** The share of the round the hand has swept at {@code age}: it starts once the cage is open. */
  static double swept(int age, int ticks) {
    int span = Math.max(1, ticks - CLOSE_TICKS - OPEN_TICKS);
    return Math.max(0D, Math.min(1D, (double) (age - OPEN_TICKS) / span));
  }

  /** Whether hour {@code hour} has withered at {@code swept}; the last hour never does. */
  static boolean passed(int hour, double swept) {
    return hour < HOURS - 1 && swept * HOURS >= hour + 1;
  }

  private void build() {
    double knee = Math.toRadians(48D);
    double crown = Math.toRadians(84D);
    for (int hour = 0; hour < HOURS; hour++) {
      double angle = sunwise((hour + 0.5D) / HOURS);
      Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
      Vec3 foot = out;
      Vec3 bend = out.multiply(Math.cos(knee)).add(0D, Math.sin(knee), 0D);
      Vec3 top = out.multiply(Math.cos(crown)).add(0D, Math.sin(crown), 0D);
      bar(RIB_BLOCK, foot, bend, RIB, hour, DIM);
      bar(RIB_BLOCK, bend, top, RIB * 0.8D, hour, DIM);
      Vec3 across = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
      boolean quarter = hour % 3 == 0;
      Vec3 mark = new Vec3(quarter ? 0.3D : 0.18D, 0.06D, quarter ? 0.14D : 0.1D);
      add(MARK_BLOCK, out.multiply(0.8D), FACE, DisplayRig.basis(out, Vec3.UP, across), mark, CENTRED, hour, LIT);
    }
    hand = add(HAND_BLOCK, new Vec3(0.1D, 0D, 0D), FACE + 0.04D, Quat.IDENTITY, new Vec3(radius * 0.62D, 0.05D, 0.1D), FOOT,
        -1, LIT);
    ItemRef skull = AdaptApi.platform().host().items().create(SKULL, 1);
    Part head = new Part(Vec3.UP, -0.2D, Quat.IDENTITY, new Vec3(0.9D, 0.9D, 0.9D), Vec3.ZERO, -1, null);
    DisplayRef shown = rig.item(skull, pose(head, GONE, GONE, 0D), Billboard.VERTICAL, LIT);
    if (shown != null) {
      parts.add(head.with(shown));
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
    add(block, from, 0D, DisplayRig.basis(x, y, z), new Vec3(length * 1.04D, thickness, thickness), FOOT, hour, light);
  }

  private @Nullable Part add(Id block, Vec3 at, double lift, Quat orient, Vec3 size, Vec3 pivot, int hour,
                             Brightness light) {
    Part part = new Part(at, lift, orient, size, pivot, hour, null);
    DisplayRef shown = rig.block(block, pose(part, GONE, GONE, 0D), light);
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
            rig.pose(part.display(), pose(part, 1D, GONE, 0D), WITHER_TICKS);
          }
        }
      }
    }
    if (hand != null) {
      rig.pose(hand.display(), pose(hand, 1D, 1D, sunwise(swept)), STEP_TICKS);
    }
    rig.later(STEP_TICKS, () -> step(age + STEP_TICKS));
  }

  private void poseAll(double size, int ticks) {
    for (Part part : parts) {
      if (part.hour() < 0 || !withered[part.hour()]) {
        rig.pose(part.display(), pose(part, size, size, 0D), ticks);
      }
    }
  }

  /** {@code part} set {@code place} of the way out from the centre at {@code size} of its full size. */
  private Transform pose(Part part, double place, double size, double turn) {
    Quat spin = Quat.axisAngle(0F, 1F, 0F, (float) -turn);
    Vec3 at = DisplayRig.rotate(spin, part.at().multiply(radius * place)).add(0D, part.lift() * place, 0D);
    return DisplayRig.pinned(at, DisplayRig.multiply(spin, part.orient()), part.size().multiply(size), part.pivot());
  }

  /** The angle of {@code share} of the round, going sunwise seen from above. */
  private static double sunwise(double share) {
    return Math.PI * 2D * share;
  }

  private record Part(Vec3 at, double lift, Quat orient, Vec3 size, Vec3 pivot, int hour, DisplayRef display) {
    private Part with(DisplayRef shown) {
      return new Part(at, lift, orient, size, pivot, hour, shown);
    }
  }
}
