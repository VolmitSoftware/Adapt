package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.PieceRig;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/** Only moves displays on cast and release. A late arrival sees the locked pose. */
final class StoppedTimeRig {
  private final DisplayRig plain;
  private final @Nullable PackScene pack;
  private final StoppedTime style;
  private final double radius;
  private final PieceRig[] parts;
  private boolean ending;

  static @Nullable StoppedTimeRig open(ContentComponent owner, Loc center, double radius, int ticks, StoppedTime style) {
    DisplayRig plain = DisplayRig.open(owner, center, radius + 48, ticks, FxKind.FUNCTIONAL, null, PackLook::plainViewer);
    if (plain == null) {
      return null;
    }
    PackScene pack = PackScene.open(owner, center, radius + 48, ticks, FxKind.FUNCTIONAL, null, 1);
    return new StoppedTimeRig(plain, pack, style, radius);
  }

  private StoppedTimeRig(DisplayRig plain, @Nullable PackScene pack, StoppedTime style, double radius) {
    this.plain = plain;
    this.pack = pack;
    this.style = style;
    this.radius = radius;
    parts = new PieceRig[style.parts()];
    for (int i = 0; i < parts.length; i++) {
      parts[i] = new PieceRig(plain, pack, style.shape(i), style.tint(i), style.material(), style.pose(i, radius, 0, 0));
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

  void release() {
    ending = true;
    for (int tick = 2; tick <= style.release(); tick += 2) {
      int frame = tick;
      plain.later(tick - 1, () -> pose(style.lock(), frame));
    }
    plain.later(style.release() + 2, this::close);
  }

  private void pose(int age, int release) {
    for (int i = 0; i < parts.length; i++) {
      parts[i].move(style.pose(i, radius, age, release), 2);
    }
  }

  void close() {
    ending = true;
    plain.close();
    if (pack != null) {
      pack.close();
    }
  }
}
