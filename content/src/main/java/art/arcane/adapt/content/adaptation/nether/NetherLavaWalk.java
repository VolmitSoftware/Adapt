package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lava as a real surface for one player, where the platform can make it one: walked at normal speed and charged by
 * the block, with a cooling crust under each step. Lava Walker and Hellwalker each hold their own surface under their
 * own key, so one ability ending its grant never pulls the lava out from under the other.
 */
public final class NetherLavaWalk {
  private static final double REACH = 1.5D;
  public static final int CRUST_TICKS = 20;
  /** Ticks a footprint sinks and fades after it has cooled. */
  public static final int SINK_TICKS = 6;
  static final double STEP_SIZE = 0.85D;
  static final double FOOTING_SIZE = 0.9D;
  /** Ticks between the plain footing's checks whether the walker has stopped. */
  static final int FOOTING_CHECK_TICKS = 5;
  static final double STILL_BLOCKS = 0.05D;
  static final double LEFT_BLOCKS = 0.3D;
  private static final Id BASALT_STEP = Id.minecraft("block.basalt.step");
  private static final Map<UUID, Map<Id, Double>> WALKED = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<Id, Footing>> FOOTINGS = new ConcurrentHashMap<>();

  private NetherLavaWalk() {
  }

  /** Whether lava can be made solid underfoot here. */
  public static boolean available() {
    return SurfacePort.current().available();
  }

  /**
   * Holds the lava surface {@code key} under the player while {@code walk}, ends it otherwise; whether they walk on
   * it now.
   */
  public static boolean hold(PlayerRef p, Id key, boolean walk) {
    Optional<Surface> current = SurfacePort.current().of(p, key);
    if (!walk) {
      endFooting(p.uuid(), key);
      current.ifPresent(Surface::end);
      Map<Id, Double> walked = WALKED.get(p.uuid());
      if (walked != null) {
        walked.remove(key);
      }
      return false;
    }
    if (current.isPresent() && current.get().active()) {
      return true;
    }
    return SurfacePort.current().grant(p, new SurfaceSpec(key, SurfaceSpec.Medium.LAVA, REACH, 0)).isPresent();
  }

  /** Whether the player stands on the lava surface {@code key} right now. */
  public static boolean walking(PlayerRef p, Id key) {
    return SurfacePort.current().of(p, key).map(Surface::active).orElse(false) && NetherLavaStride.onLava(p);
  }

  /** Adds the ground covered from {@code from} to {@code to} on {@code key}; the whole blocks this step completed. */
  public static int walk(PlayerRef p, Id key, Loc from, Loc to) {
    double dx = to.x() - from.x();
    double dz = to.z() - from.z();
    double step = Math.min(4D, Math.sqrt((dx * dx) + (dz * dz)));
    Map<Id, Double> walked = WALKED.computeIfAbsent(p.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    double total = walked.getOrDefault(key, 0D) + step;
    int blocks = (int) Math.floor(total);
    walked.put(key, total - blocks);
    return blocks;
  }

  /** The cooling basalt crust under a step; a smooth basalt slab where the client has no crust cue. */
  public static void step(Adaptation<?> owner, PlayerRef p) {
    Loc feet = p.location();
    FxCue cue = new FxCue(NetherDeclarations.Cues.LAVA_STEP, FxArgs.builder()
        .number("yaw", feet.yaw())
        .integer("crustTicks", CRUST_TICKS)
        .integer("ticks", CRUST_TICKS + SINK_TICKS)
        .build());
    Fx.cue(owner, feet, cue, FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      NetherCrustRig.step(owner, p, STEP_SIZE, CRUST_TICKS);
      fx.particle(Particles.SMOKE, 2, 0D, 0.1D, 0D, 0.15D, 0.02D)
          .particle(Particles.LAVA, 1, 0D, 0.1D, 0D, 0.1D, 0D)
          .sound(BASALT_STEP, 0.25F, 1.0F);
    });
  }

  /**
   * Keeps the crust plate under a walker standing on lava surface {@code key} while {@code standing}: an attached cue,
   * or for a platform without cue clients a smooth basalt slab laid once they stop. Ends it when {@code standing} turns
   * false.
   */
  public static void footing(Adaptation<?> owner, PlayerRef p, Id key, boolean standing) {
    if (!standing) {
      endFooting(p.uuid(), key);
      return;
    }
    Map<Id, Footing> held = FOOTINGS.computeIfAbsent(p.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    if (held.containsKey(key)) {
      return;
    }
    FxAttach attach = Fx.attach(owner, p, FxCue.of(NetherDeclarations.Cues.LAVA_FOOTING), FxKind.AESTHETIC, p);
    Footing footing = new Footing(attach);
    held.put(key, footing);
    if (!attach.active()) {
      footing.plain(owner, p);
    }
  }

  /** Whether a footing is held for the player on surface {@code key}. */
  public static boolean footed(PlayerRef p, Id key) {
    Map<Id, Footing> held = FOOTINGS.get(p.uuid());
    return held != null && held.containsKey(key);
  }

  private static void endFooting(UUID player, Id key) {
    Map<Id, Footing> held = FOOTINGS.get(player);
    Footing footing = held == null ? null : held.remove(key);
    if (footing != null) {
      footing.end();
    }
  }

  public static void forget(UUID player) {
    WALKED.remove(player);
    Map<Id, Footing> held = FOOTINGS.remove(player);
    if (held != null) {
      held.values().forEach(Footing::end);
    }
  }

  /** One walker's plate on one surface: the attached cue, or the plain timeline and its slab. */
  private static final class Footing {
    private final FxAttach attach;
    private @Nullable FxTimeline timeline;
    private @Nullable NetherCrustRig plate;
    private @Nullable Loc checked;

    private Footing(FxAttach attach) {
      this.attach = attach;
    }

    private void plain(Adaptation<?> owner, PlayerRef p) {
      FxTimeline follow = FxTimeline.follow(owner, p, FxKind.AESTHETIC, p).duration(Integer.MAX_VALUE)
          .frame((FxEmitter fx, int tick, double progress) -> {
            if (tick % FOOTING_CHECK_TICKS == 0) {
              check(owner, p);
            }
          });
      timeline = follow;
      follow.start();
    }

    private synchronized void check(Adaptation<?> owner, PlayerRef p) {
      Loc at = p.location();
      if (plate != null && at.distance(plate.anchor()) > LEFT_BLOCKS) {
        plate.sink();
        plate = null;
      } else if (plate == null && checked != null && at.distance(checked) < STILL_BLOCKS) {
        plate = NetherCrustRig.plate(owner, p, at, FOOTING_SIZE);
      }
      checked = at;
    }

    private synchronized void end() {
      attach.end();
      if (timeline != null) {
        timeline.cancel();
        timeline = null;
      }
      if (plate != null) {
        plate.sink();
        plate = null;
      }
    }
  }
}
