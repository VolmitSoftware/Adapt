package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Display-entity forms of the golem rituals for servers whose clients cannot draw their cues: glass rings that close
 * on the golem while it is bound, sweep down it while it is packed and climb it as it wakes.
 */
final class RitualLooks {
  private static final Id CORE = Id.minecraft("sea_lantern");
  private static final int STEP = 2;
  private static final int CLOSE_TICKS = 4;
  private static final int SWEEP_TICKS = 16;
  private static final Quat LEAN_A = GolemRigs.lean(24D, 0D);
  private static final Quat LEAN_B = GolemRigs.lean(-24D, 90D);
  private static final Quat LEVEL = Quat.IDENTITY;

  private RitualLooks() {
  }

  /** A look driven once a tick by its ritual and ended when the ritual ends. */
  interface Look {
    Look NONE = new Look() {
      @Override
      public void step(int tick, double progress) {
      }

      @Override
      public void end() {
      }
    };

    void step(int tick, double progress);

    void end();
  }

  /** Two leaning rings turning against each other close on the golem's chest while a core lights in it. */
  static Look binding(ContentComponent owner, MobRef golem, int ticks, @Nullable PlayerRef cause) {
    DisplayRig rig = GolemRigs.open(owner, golem.location(), ticks + 40, FxKind.AESTHETIC, cause, GolemRigs::everyone);
    if (rig == null) {
      return Look.NONE;
    }
    GolemRigs.Hoop outer = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_GLASS, 12, GolemRigs.LIT);
    GolemRigs.Hoop inner = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_GLASS, 10, GolemRigs.LIT);
    GolemRigs.Gem core = GolemRigs.Gem.of(rig, CORE, GolemRigs.LIT);
    if (outer == null || inner == null || core == null) {
      rig.close();
      return Look.NONE;
    }
    double height = golem.height();
    Vec3 chest = new Vec3(0D, height * 0.55D, 0D);
    double reach = Math.max(0.55D, height * 0.46D);
    rig.reveal();
    return new Look() {
      @Override
      public void step(int tick, double progress) {
        if (tick % STEP != 0) {
          return;
        }
        rig.reveal();
        double grow = ease((tick + STEP) / 8D);
        double radius = reach * (1D - 0.35D * progress) * (0.35D + 0.65D * grow);
        double spin = tick * 0.16D;
        outer.pose(chest, radius, 0.22D * grow, 0.05D, LEAN_A, spin, STEP);
        inner.pose(chest, radius * 0.84D, 0.18D * grow, 0.05D, LEAN_B, -spin * 1.3D, STEP);
        core.pose(chest, (0.1D + 0.26D * progress) * grow, spin * 0.5D, STEP);
      }

      @Override
      public void end() {
        close(rig, () -> {
          outer.pose(chest, 0D, 0D, 0D, LEAN_A, 0D, CLOSE_TICKS);
          inner.pose(chest, 0D, 0D, 0D, LEAN_B, 0D, CLOSE_TICKS);
          core.pose(chest, 0D, 0D, CLOSE_TICKS);
        });
      }
    };
  }

  /** Level rings sweep down the golem from crown to feet, each narrowing to a point, while a ring on the ground closes. */
  static Look packing(ContentComponent owner, MobRef golem, int ticks, @Nullable PlayerRef cause) {
    DisplayRig rig = GolemRigs.open(owner, golem.location(), ticks + 40, FxKind.AESTHETIC, cause, GolemRigs::everyone);
    if (rig == null) {
      return Look.NONE;
    }
    GolemRigs.Hoop first = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_GLASS, 12, GolemRigs.LIT);
    GolemRigs.Hoop second = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_GLASS, 12, GolemRigs.LIT);
    GolemRigs.Hoop ground = GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_GLASS, 14, GolemRigs.LIT);
    if (first == null || second == null || ground == null) {
      rig.close();
      return Look.NONE;
    }
    double height = golem.height();
    double reach = Math.max(0.55D, height * 0.45D);
    Vec3 feet = new Vec3(0D, 0.04D, 0D);
    rig.reveal();
    return new Look() {
      @Override
      public void step(int tick, double progress) {
        if (tick % STEP != 0) {
          return;
        }
        rig.reveal();
        sweep(first, tick, progress);
        sweep(second, tick + SWEEP_TICKS / 2 / STEP * STEP, progress);
        double grow = ease((tick + STEP) / 8D);
        ground.lay(feet, (reach + 0.35D) * (1D - 0.75D * progress) * grow, 0.22D * grow, 0.02D, -tick * 0.05D, STEP);
      }

      private void sweep(GolemRigs.Hoop hoop, int tick, double progress) {
        double share = (tick % (SWEEP_TICKS + STEP)) / (double) SWEEP_TICKS;
        int ease = share <= 0D ? 0 : STEP;
        double y = height * (1D - share) * (1D - 0.6D * progress);
        double radius = reach * Math.sqrt(Math.max(0D, Math.sin(Math.PI * Math.min(1D, share)))) * (1D - 0.5D * progress);
        hoop.pose(new Vec3(0D, y, 0D), radius, 0.2D, 0.05D, LEVEL, tick * 0.12D, ease);
      }

      @Override
      public void end() {
        close(rig, () -> {
          first.pose(feet, 0D, 0D, 0D, LEVEL, 0D, CLOSE_TICKS);
          second.pose(feet, 0D, 0D, 0D, LEVEL, 0D, CLOSE_TICKS);
          ground.lay(feet, 0D, 0D, 0D, 0D, CLOSE_TICKS);
        });
      }
    };
  }

  /** One level ring climbs the waking golem from its feet to its crown and thins away there. */
  static Look rising(ContentComponent owner, MobRef golem, int ticks, @Nullable PlayerRef cause) {
    DisplayRig rig = GolemRigs.open(owner, golem.location(), ticks + 40, FxKind.AESTHETIC, cause, GolemRigs::everyone);
    GolemRigs.Hoop hoop = rig == null ? null : GolemRigs.Hoop.of(rig, GolemRigs.ANIMUS_GLASS, 12, GolemRigs.LIT);
    if (hoop == null) {
      if (rig != null) {
        rig.close();
      }
      return Look.NONE;
    }
    rig.reveal();
    return new Look() {
      @Override
      public void step(int tick, double progress) {
        if (tick % STEP != 0) {
          return;
        }
        double height = golem.isValid() ? golem.height() : 1D;
        double reach = Math.max(0.5D, height * 0.42D);
        double thin = 1D - ease((progress - 0.75D) / 0.25D);
        hoop.pose(new Vec3(0D, height * progress, 0D), reach * (0.6D + 0.4D * ease(progress * 3D)), 0.2D * thin, 0.05D,
            LEVEL, tick * 0.1D, STEP);
      }

      @Override
      public void end() {
        close(rig, () -> hoop.pose(new Vec3(0D, golem.isValid() ? golem.height() : 1D, 0D), 0D, 0D, 0D, LEVEL, 0D,
            CLOSE_TICKS));
      }
    };
  }

  private static void close(DisplayRig rig, Runnable shrink) {
    if (rig.closed()) {
      return;
    }
    shrink.run();
    rig.later(CLOSE_TICKS + 1, rig::close);
  }

  private static double ease(double share) {
    double t = Math.max(0D, Math.min(1D, share));
    return t * t * (3D - 2D * t);
  }
}
