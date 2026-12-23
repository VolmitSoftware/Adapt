package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.AnimusAssembly;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.PieceRig;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleConsumer;
import java.util.function.Predicate;

/** The bind assembly follows the golem through its scale tween, including an interrupted ritual. */
final class RitualLooks {
  static final int CLOSE_TICKS = 6;
  static final int RELEASE_TICKS = 8;
  private static final Id CORE = Id.minecraft("sea_lantern");
  private static final double REACH = 48D;
  private static final int STEP = 2;

  private RitualLooks() {
  }

  /** A look driven once a tick by its ritual, closed when the ritual completes and released when it breaks. */
  interface Look {
    Look NONE = new Look() {
      @Override
      public void step(int tick, double progress) {
      }

      @Override
      public void end() {
      }

      @Override
      public void release() {
      }
    };

    void step(int tick, double progress);

    /** The ritual completed: the braces settle. */
    void end();

    /** The ritual broke: the braces open and fade while the golem eases back to its size. */
    void release();
  }

  /** The braces closing round {@code golem}; {@code cued} when the ritual's cue is attached and draws them for mod clients. */
  static Look binding(ContentComponent owner, MobRef golem, int ticks, double endHeight, boolean cued,
                      @Nullable PlayerRef cause) {
    Loc feet = golem.location().withRotation(0F, 0F);
    Predicate<PlayerRef> audience = GearRigs.audience(cued);
    Predicate<PlayerRef> plain = (PlayerRef viewer) -> audience.test(viewer) && !PackLook.loaded(viewer);
    boolean packed = PackScene.viewerNear(feet, REACH, audience);
    if (!packed && !DisplayRig.anyViewer(feet, REACH, plain)) {
      return Look.NONE;
    }
    DisplayRig rig = GolemRigs.open(owner, feet, ticks + 40, FxKind.AESTHETIC, cause, plain);
    if (rig == null) {
      return Look.NONE;
    }
    PackScene scene = packed ? PackScene.open(owner, feet, REACH, ticks + 40, FxKind.AESTHETIC, cause, 1D, audience) : null;
    double startHeight = golem.height();
    PieceRig[] parts = new PieceRig[AnimusAssembly.PARTS];
    for (int i = 0; i < parts.length; i++) {
      Id material = i == AnimusAssembly.CORE ? CORE : Id.minecraft(i % 2 == 0 ? "exposed_copper" : "cut_copper");
      parts[i] = new PieceRig(rig, scene, AnimusAssembly.shape(i), AnimusAssembly.tint(i), material,
          AnimusAssembly.pose(i, startHeight, 0, 0, 0));
    }
    rig.reveal();
    if (scene != null) {
      scene.show();
    }
    return new Look() {
      private double lastProgress;
      private double height = startHeight;
      private double visible;

      @Override
      public void step(int tick, double progress) {
        if (tick % STEP != 0 || rig.closed()) {
          return;
        }
        lastProgress = progress;
        height = golem.height();
        visible = Ease.SMOOTH.apply((tick + STEP) / 6D);
        rig.reveal();
        if (scene != null) {
          scene.show();
        }
        pose(height, progress, visible, 0);
      }

      @Override
      public void end() {
        finish(CLOSE_TICKS, false);
      }

      @Override
      public void release() {
        finish(RELEASE_TICKS, true);
      }

      private void finish(int ticks, boolean broken) {
        double target = broken ? startHeight : endHeight;
        ease(rig, ticks, share -> pose(height + (target - height) * share, lastProgress,
            visible * (1 - share), broken ? share : 0));
        if (scene != null) {
          scene.later(ticks + STEP, scene::close);
        }
      }

      private void pose(double at, double progress, double size, double recoil) {
        for (int i = 0; i < parts.length; i++) {
          parts[i].move(AnimusAssembly.pose(i, at, progress, size, recoil), STEP);
        }
      }
    };
  }

  /** Poses {@code frame} along an in-out curve over {@code ticks}, a pose every two ticks, then closes the rig. */
  private static void ease(DisplayRig rig, int ticks, DoubleConsumer frame) {
    if (rig.closed()) {
      return;
    }
    for (int at = STEP; at <= ticks; at += STEP) {
      double share = Ease.IN_OUT_SINE.apply(at / (double) ticks);
      rig.later(at - STEP + 1, () -> frame.accept(share));
    }
    rig.later(ticks + STEP, rig::close);
  }
}
