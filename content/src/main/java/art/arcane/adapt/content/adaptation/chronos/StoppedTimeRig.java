package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.PieceRig;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/** Only moves displays on cast and release. A late arrival sees the locked pose. */
public final class StoppedTimeRig {
  private final DisplayRig plain;
  private final @Nullable PackScene pack;
  private final StoppedTime style;
  private final double radius;
  private final StoppedTime.Floor floor;
  private final @Nullable PieceRig[] parts;
  private boolean ending;

  public static @Nullable StoppedTimeRig open(ContentComponent owner, Loc center, double radius, int ticks, StoppedTime style) {
    DisplayRig plain = DisplayRig.open(owner, center, radius + 48, ticks, FxKind.FUNCTIONAL, null, PackLook::plainViewer);
    if (plain == null) {
      return null;
    }
    PackScene pack = PackScene.open(owner, center, radius + 48, ticks, FxKind.FUNCTIONAL, null, 1);
    return new StoppedTimeRig(plain, pack, style, radius, floor(center, radius, style));
  }

  /** The ground under {@code center} and, for Frozen Moment, under each split's end, as the server finds it. */
  static StoppedTime.Floor floor(Loc center, double radius, StoppedTime style) {
    int reach = style.groundReach(radius);
    return style.floor(radius, (double dx, double dz) -> groundAt(center.world(), center.x() + dx, center.y(), center.z() + dz, reach));
  }

  /**
   * Height of the top face under {@code x, z} relative to {@code y}: the first solid block with open space above it,
   * searching down {@code reach} blocks from the centre's own block or, inside a solid block, up as far. NaN when none is
   * in reach.
   */
  static double groundAt(WorldRef world, double x, double y, double z, int reach) {
    int bx = (int) Math.floor(x);
    int by = (int) Math.floor(y);
    int bz = (int) Math.floor(z);
    if (world.blockAt(bx, by, bz).isSolid()) {
      for (int cell = by; cell <= by + reach; cell++) {
        if (!world.blockAt(bx, cell + 1, bz).isSolid()) {
          return cell + 1 - y;
        }
      }
      return Double.NaN;
    }
    for (int cell = by - 1; cell >= by - reach; cell--) {
      if (world.blockAt(bx, cell, bz).isSolid()) {
        return cell + 1 - y;
      }
    }
    return Double.NaN;
  }

  private StoppedTimeRig(DisplayRig plain, @Nullable PackScene pack, StoppedTime style, double radius, StoppedTime.Floor floor) {
    this.plain = plain;
    this.pack = pack;
    this.style = style;
    this.radius = radius;
    this.floor = floor;
    parts = new PieceRig[style.parts()];
    for (int i = 0; i < parts.length; i++) {
      if (style.drawn(i, floor)) {
        parts[i] = new PieceRig(plain, pack, style.shape(i), style.tint(i), style.material(i), style.pose(i, radius, 0, 0, floor));
      }
    }
    if (pack != null && style == StoppedTime.STASIS) {
      pack.part(radius > 4.0D ? PackLook.SAND_LARGE : PackLook.SAND, Rgb.of(StoppedTime.SAND_TINT), Vec3.ZERO,
          new Vec3(radius, radius, radius), Quat.IDENTITY, 0D);
    }
    reveal();
    for (int age = 2; age <= style.lock(); age += 2) {
      int frame = age;
      plain.later(age, () -> {
        if (!ending) {
          pose(frame, 0);
        }
      });
    }
  }

  private void reveal() {
    if (!ending) {
      plain.reveal();
      if (pack != null) {
        pack.show();
      }
      plain.later(10, this::reveal);
    }
  }

  public void release() {
    ending = true;
    for (int tick = 2; tick <= style.release(); tick += 2) {
      int frame = tick;
      plain.later(tick - 1, () -> pose(style.lock(), frame));
    }
    plain.later(style.release() + 2, this::close);
  }

  private void pose(int age, int release) {
    for (int i = 0; i < parts.length; i++) {
      PieceRig part = parts[i];
      if (part != null) {
        part.move(style.pose(i, radius, age, release, floor), 2);
      }
    }
  }

  public void close() {
    ending = true;
    plain.close();
    if (pack != null) {
      pack.close();
    }
  }
}
