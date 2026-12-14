package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.golem.GolemRings;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleConsumer;

/**
 * Display-entity forms of the bind ritual for clients that draw no cues: two leaning rings that follow the golem's
 * chest as it shrinks. A client with the resource pack sees the pack's rune rings; a plain client sees rings of thin
 * solid bars.
 */
final class RitualLooks {
  static final int CLOSE_TICKS = 6;
  static final int RELEASE_TICKS = 8;
  private static final Id CORE = Id.minecraft("sea_lantern");
  private static final double REACH = 48D;
  private static final double CHEST = 0.55D;
  private static final double INNER = 0.84D;
  private static final double WIDEN = 1.3D;
  private static final double GONE = 0.02D;
  private static final double BAR = 0.09D;
  private static final double SPIN = 0.16D;
  private static final int STEP = 2;
  private static final int GROW_TICKS = 8;
  private static final Quat LEAN_A = GolemRigs.lean(24D, 0D);
  private static final Quat LEAN_B = GolemRigs.lean(-24D, 90D);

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

    /** The ritual completed: the rings close into the chest. */
    void end();

    /** The ritual broke: the rings widen and fade while the golem eases back to its size. */
    void release();
  }

  /** The bind rings round {@code golem} over {@code ticks}, its height easing to {@code endHeight}. */
  static Look binding(ContentComponent owner, MobRef golem, int ticks, double endHeight, @Nullable PlayerRef cause) {
    Loc feet = golem.location().withRotation(0F, 0F);
    Look pack = packRings(owner, golem, feet, ticks, endHeight, cause);
    Look plain = plainRings(owner, golem, feet, ticks, cause);
    return new Look() {
      @Override
      public void step(int tick, double progress) {
        pack.step(tick, progress);
        plain.step(tick, progress);
      }

      @Override
      public void end() {
        pack.end();
        plain.end();
      }

      @Override
      public void release() {
        pack.release();
        plain.release();
      }
    };
  }

  static double radius(double height, double progress, double grow) {
    return Math.max(0.55D, height * 0.46D) * (1D - (0.35D * progress)) * (0.35D + (0.65D * grow));
  }

  static double grow(int tick) {
    return Ease.SMOOTH.apply((tick + STEP) / (double) GROW_TICKS);
  }

  private static Look packRings(ContentComponent owner, MobRef golem, Loc feet, int ticks, double endHeight,
                                @Nullable PlayerRef cause) {
    double endChest = endHeight * CHEST;
    Loc anchor = feet.add(0D, endChest, 0D);
    if (!PackScene.viewerNear(anchor, REACH)) {
      return Look.NONE;
    }
    PackScene scene = PackScene.open(owner, anchor, REACH, ticks + 40, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return Look.NONE;
    }
    double startHeight = golem.height();
    double first = radius(startHeight, 0D, 0D);
    Vec3 centre = lift(startHeight, endChest);
    int outer = scene.part(PackLook.RUNE_RING, GolemRings.ANIMUS, centre, ring(first), LEAN_A, SPIN * STEP);
    int inner = scene.part(PackLook.RUNE_RING, GolemRings.ANIMUS, centre, ring(first * INNER), LEAN_B, -SPIN * STEP * 1.3D);
    if (outer < 0 || inner < 0) {
      scene.close();
      return Look.NONE;
    }
    scene.fade(outer, PackLook.FADES);
    scene.fade(inner, PackLook.FADES);
    scene.start(STEP, STEP);
    return new Look() {
      private double radius = first;

      @Override
      public void step(int tick, double progress) {
        if (tick % STEP != 0) {
          return;
        }
        if (tick <= PackLook.FADES * STEP) {
          int fade = PackLook.FADES - (tick / STEP);
          scene.fade(outer, fade);
          scene.fade(inner, fade);
        }
        double height = golem.height();
        radius = radius(height, progress, grow(tick));
        Vec3 at = lift(height, endChest);
        scene.move(outer, at, ring(radius), STEP);
        scene.move(inner, at, ring(radius * INNER), STEP);
      }

      @Override
      public void end() {
        scene.end(CLOSE_TICKS, GONE);
      }

      @Override
      public void release() {
        Vec3 settled = lift(startHeight, endChest).multiply(1D / WIDEN);
        scene.move(outer, settled, ring(radius), RELEASE_TICKS);
        scene.move(inner, settled, ring(radius * INNER), RELEASE_TICKS);
        scene.end(RELEASE_TICKS, WIDEN);
      }
    };
  }

  private static Look plainRings(ContentComponent owner, MobRef golem, Loc feet, int ticks, @Nullable PlayerRef cause) {
    if (!PackScene.plainViewerNear(feet, REACH)) {
      return Look.NONE;
    }
    DisplayRig rig = GolemRigs.open(owner, feet, ticks + 40, FxKind.AESTHETIC, cause, PackLook::plainViewer);
    if (rig == null) {
      return Look.NONE;
    }
    GolemRigs.Hoop outer = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_BLOCK, 16, GolemRigs.LIT);
    GolemRigs.Hoop inner = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_BLOCK, 14, GolemRigs.LIT);
    GolemRigs.Gem core = GolemRigs.Gem.of(rig, CORE, GolemRigs.LIT);
    if (outer == null || inner == null || core == null) {
      rig.close();
      return Look.NONE;
    }
    rig.reveal();
    double startHeight = golem.height();
    return new Look() {
      private Vec3 chest = new Vec3(0D, startHeight * CHEST, 0D);
      private double radius = radius(startHeight, 0D, 0D);
      private double bar;
      private double gem;
      private double spin;

      @Override
      public void step(int tick, double progress) {
        if (tick % STEP != 0 || rig.closed()) {
          return;
        }
        rig.reveal();
        double height = golem.height();
        double grow = grow(tick);
        chest = new Vec3(0D, height * CHEST, 0D);
        radius = radius(height, progress, grow);
        bar = BAR * grow;
        gem = (0.1D + (0.26D * progress)) * grow;
        spin = tick * SPIN;
        pose(chest, radius, bar, gem, spin, STEP);
      }

      @Override
      public void end() {
        Vec3 from = chest;
        double size = radius;
        double thick = bar;
        double lit = gem;
        double turn = spin;
        ease(rig, CLOSE_TICKS, (double share) -> pose(from, size * (1D - share), thick * (1D - share),
            lit * (1D - share), turn + (share * SPIN * CLOSE_TICKS), STEP));
      }

      @Override
      public void release() {
        Vec3 from = chest;
        Vec3 to = new Vec3(0D, startHeight * CHEST, 0D);
        double size = radius;
        double thick = bar;
        double lit = gem;
        double turn = spin;
        ease(rig, RELEASE_TICKS, (double share) -> pose(from.add(to.subtract(from).multiply(share)),
            size * (1D + ((WIDEN - 1D) * share)), thick * (1D - share), lit * (1D - share),
            turn + (share * SPIN * RELEASE_TICKS), STEP));
      }

      private void pose(Vec3 at, double ringRadius, double thick, double gemSize, double turn, int over) {
        outer.pose(at, ringRadius, thick, thick, LEAN_A, turn, over);
        inner.pose(at, ringRadius * INNER, thick, thick, LEAN_B, -turn * 1.3D, over);
        core.pose(at, gemSize, turn * 0.5D, over);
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

  private static Vec3 lift(double height, double endChest) {
    return new Vec3(0D, (height * CHEST) - endChest, 0D);
  }

  private static Vec3 ring(double radius) {
    double size = Math.max(GONE, radius);
    return new Vec3(size, 1D, size);
  }
}
