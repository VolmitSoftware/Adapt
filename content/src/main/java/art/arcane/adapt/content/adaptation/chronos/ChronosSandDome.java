package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.TemporalFragments;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.PieceRig;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** Brass and sand hang in flight. Only the launch and release need pose updates. */
final class ChronosSandDome {
  private final DisplayRig plain;
  private final @Nullable PackScene pack;
  private final double radius;
  private final PieceRig[] parts = new PieceRig[TemporalFragments.PARTS];
  private boolean ending;

  private ChronosSandDome(DisplayRig plain, @Nullable PackScene scene, double radius) {
    this.plain = plain;
    this.pack = scene;
    this.radius = radius;
    for (int i = 0; i < parts.length; i++) {
      parts[i] = new PieceRig(plain, scene, TemporalFragments.shape(i), TemporalFragments.tint(i),
          TemporalFragments.material(i), TemporalFragments.pose(i, radius, 0, 0));
    }
    reveal();
    plain.later(2, () -> {
      if (!ending) {
        pose(5, 0, 3);
      }
    });
    plain.later(5, () -> {
      if (!ending) {
        pose(TemporalFragments.LOCK, 0, TemporalFragments.LOCK - 5);
      }
    });
  }

  static @Nullable ChronosSandDome open(ContentComponent owner, Loc center, double radius, int lifetimeTicks,
                                        Predicate<PlayerRef> audience) {
    DisplayRig plain = DisplayRig.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null,
        viewer -> !PackLook.loaded(viewer) && audience.test(viewer));
    if (plain == null) {
      return null;
    }
    PackScene scene = PackScene.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null, 1D, audience);
    return new ChronosSandDome(plain, scene, radius);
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

  void collapse(int ticks) {
    if (ending) {
      return;
    }
    ending = true;
    int half = ticks / 2;
    pose(TemporalFragments.LOCK, half, half);
    plain.later(half, () -> pose(TemporalFragments.LOCK, ticks, ticks - half));
    plain.later(ticks + 2, this::close);
  }

  private void pose(int age, int release, int span) {
    for (int i = 0; i < parts.length; i++) {
      parts[i].move(TemporalFragments.pose(i, radius, age, release), span);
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
