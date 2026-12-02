package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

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
  private static final Map<UUID, Map<Id, Double>> WALKED = new ConcurrentHashMap<>();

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

  /** The cooling crust under a step; particles where the client has no crust cue. */
  public static void step(Adaptation<?> owner, PlayerRef p) {
    Loc feet = p.location();
    FxCue cue = new FxCue(NetherDeclarations.Cues.LAVA_STEP, FxArgs.builder()
        .number("yaw", feet.yaw())
        .integer("crustTicks", 20)
        .build());
    Fx.cue(owner, feet, cue, FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.SMOKE, 2, 0D, 0.1D, 0D, 0.15D, 0.02D)
        .particle(Particles.LAVA, 1, 0D, 0.1D, 0D, 0.1D, 0D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.2F, 1.4F));
  }

  public static void forget(UUID player) {
    WALKED.remove(player);
  }
}
