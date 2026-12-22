package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.golem.GolemContext;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class AnglerFeedback {
  private static final int CAST_PARTICLES = 4;
  private static final int LINE_TICKS = 600;
  private static final int CATCH_TICKS = 10;
  private static final int CATCH_PARTICLES = 12;
  private static final double SPREAD = 0.3D;
  private static final double SPEED = 0.05D;
  private static final float VOLUME = 0.6F;
  private static final float PITCH = 1.0F;
  private static final Id BOBBER_BODY = Id.minecraft("red_concrete");
  private static final Id BOBBER_CAP = Id.minecraft("white_concrete");
  private static final Vec3 CENTERED = new Vec3(0.5D, 0D, 0.5D);
  private static final double BOBBER_WIDTH = 0.16D;
  private static final double BODY_HEIGHT = 0.1D;
  private static final double CAP_HEIGHT = 0.06D;
  private static final double FLOAT = -0.06D;
  private static final double DROP = 0.5D;
  private static final double DIP = 0.16D;
  private static final double YANK = 0.6D;
  private static final double BOBBER_REACH = 32D;
  private static final int PLOP_TICKS = 6;
  private static final int BITE_LEAD_TICKS = 12;
  private static final int DIP_TICKS = 2;
  private static final int DIP_HOLD_TICKS = 4;
  private static final int YANK_TICKS = 4;
  static final int RECAST_TICKS = 8;
  private static final int BITE_PARTICLES = 3;
  private static final float BITE_VOLUME = 0.3F;
  private static final float BITE_PITCH = 1.2F;
  private static final Map<UUID, Bobber> BOBBERS = new ConcurrentHashMap<>();

  private AnglerFeedback() {
  }

  static void play(Adaptation<?> source, GolemContext golem, Loc at, Kind kind) {
    PlayerRef owner = golem.owner();
    LayerPort.current().show(golem.golem(), LayerSpec.of(GolemancyDeclarations.LAYER_FISHING_LINE).value(kind.ordinal())
        .forTicks(kind == Kind.CAST ? LINE_TICKS : CATCH_TICKS));
    Id sound = switch (kind) {
      case CAST -> Sounds.ENTITY_FISHING_BOBBER_THROW;
      case CATCH -> Sounds.ENTITY_FISHING_BOBBER_SPLASH;
    };
    int particles = switch (kind) {
      case CAST -> CAST_PARTICLES;
      case CATCH -> CATCH_PARTICLES;
    };
    Fx.cue(source, at, new FxCue(GolemancyDeclarations.CUE_ANGLER, FxArgs.builder().flag("catch", kind == Kind.CATCH)
            .entity("golem", golem.golem().uuid()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx
            .sound(sound, VOLUME, PITCH)
            .particle(Particles.SPLASH, particles, 0D, 0D, 0D, SPREAD, SPEED));
  }

  /** Ticks until the golem's next catch: the node's interval, stretched by the core's slot speed as the worker does. */
  static int waitTicks(GolemContext golem, int intervalTicks) {
    return waitTicks(intervalTicks, GolemMastery.coreSpeed(golem.handle(), golem.core()));
  }

  static int waitTicks(int intervalTicks, double speed) {
    double safe = Double.isFinite(speed) && speed > 0D ? speed : 1D;
    return (int) Math.max(1L, Math.round(intervalTicks / safe));
  }

  /** Ticks after a cast lands that the bite shows: a moment before the catch, never before the bobber settles. */
  static int biteDelay(int waitTicks) {
    return Math.max(PLOP_TICKS + 1, waitTicks - BITE_LEAD_TICKS);
  }

  /**
   * A red and white bobber drops onto the water at {@code at}, floats, and dips with a small splash just before the
   * catch due in {@code waitTicks}. Every viewer sees it; no cue draws a bobber.
   */
  static void bobber(Adaptation<?> source, GolemContext golem, Loc at, int waitTicks) {
    UUID id = golem.golem().uuid();
    reel(id);
    PlayerRef owner = golem.owner();
    DisplayRig rig = DisplayRig.open(source, at, BOBBER_REACH, waitTicks + YANK_TICKS + 2, FxKind.AESTHETIC, owner,
        (PlayerRef viewer) -> true);
    if (rig == null) {
      return;
    }
    List<BlockDisplayRef> parts = new ArrayList<>(2);
    BlockDisplayRef body = rig.block(BOBBER_BODY, part(DROP, BODY_HEIGHT, 0D), null);
    BlockDisplayRef cap = rig.block(BOBBER_CAP, part(DROP, CAP_HEIGHT, BODY_HEIGHT), null);
    if (body == null || cap == null) {
      rig.close();
      return;
    }
    parts.add(body);
    parts.add(cap);
    rig.reveal();
    Bobber bobber = new Bobber(rig, parts);
    BOBBERS.put(id, bobber);
    bobber.move(0D, PLOP_TICKS);
    rig.later(biteDelay(waitTicks), () -> {
      bobber.move(-DIP, DIP_TICKS);
      Fx.now(source, at, FxPriority.AMBIENT, FxKind.AESTHETIC, owner)
          .particle(Particles.SPLASH, BITE_PARTICLES, 0D, 0D, 0D, 0.1D, SPEED)
          .sound(Sounds.ENTITY_FISHING_BOBBER_SPLASH, BITE_VOLUME, BITE_PITCH);
      rig.later(DIP_HOLD_TICKS, () -> bobber.move(-DIP * 0.5D, DIP_TICKS));
    });
  }

  /** The golem pulls its bobber out of the water: it rises and is gone a few ticks later. */
  static void reel(UUID golem) {
    Bobber bobber = BOBBERS.remove(golem);
    if (bobber == null) {
      return;
    }
    bobber.move(YANK, YANK_TICKS);
    bobber.rig().later(YANK_TICKS + 1, bobber.rig()::close);
  }

  /** Casts again {@link #RECAST_TICKS} after a catch, so the old bobber is out of the water first. */
  static void recast(Adaptation<?> source, GolemContext golem, Loc at, int waitTicks) {
    if (AdaptApi.isRunning()) {
      AdaptApi.scheduler().runAt(at, () -> bobber(source, golem, at, Math.max(1, waitTicks - RECAST_TICKS)), RECAST_TICKS);
    }
  }

  static void forget() {
    for (Bobber bobber : BOBBERS.values()) {
      bobber.rig().close();
    }
    BOBBERS.clear();
  }

  private static Transform part(double lift, double height, double above) {
    return DisplayRig.pinned(new Vec3(0D, FLOAT + lift + above, 0D), Quat.IDENTITY,
        new Vec3(BOBBER_WIDTH, height, BOBBER_WIDTH), CENTERED);
  }

  private record Bobber(DisplayRig rig, List<BlockDisplayRef> parts) {
    void move(double lift, int ticks) {
      rig.pose(parts.get(0), part(lift, BODY_HEIGHT, 0D), ticks);
      rig.pose(parts.get(1), part(lift, CAP_HEIGHT, BODY_HEIGHT), ticks);
    }
  }

  enum Kind {
    CAST,
    CATCH
  }
}
