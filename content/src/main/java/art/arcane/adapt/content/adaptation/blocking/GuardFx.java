package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * The modded side of Blocking and Taming effects in one place: named cues with their particle fallback, and the
 * layer, mark, fly-in, shock, binding and kernel ports, each a no-op that reports false where the platform has none.
 */
public final class GuardFx {
  private static final Map<String, Integer> GRANTED = new ConcurrentHashMap<>();
  private static final double LOB_GRAVITY = 0.04D;

  static {
    MotionLedger.onReset(GuardFx.class, (Class<GuardFx> type, PlayerRef player) -> {
      String prefix = player.uuid() + "|";
      GRANTED.keySet().removeIf((String key) -> key.startsWith(prefix));
    });
  }

  private GuardFx() {
  }

  /** As {@link #cue(ContentComponent, Loc, Id, FxArgs, FxPriority, PlayerRef, Consumer)}, of {@code kind}. */
  public static void cue(ContentComponent owner, Loc at, Id cue, FxArgs args, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, kind, cause, fallback);
  }

  /** As {@link #cue(ContentComponent, EntityRef, Id, FxArgs, FxPriority, PlayerRef, Consumer)}, of {@code kind}. */
  public static void cue(ContentComponent owner, EntityRef at, Id cue, FxArgs args, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, kind, cause, fallback);
  }

  /** Plays {@code cue} at {@code at}; viewers who cannot play it see {@code fallback}. */
  public static void cue(ContentComponent owner, Loc at, Id cue, FxArgs args, FxPriority priority,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, FxKind.AESTHETIC, cause, fallback);
  }

  /** As {@link #cue(ContentComponent, Loc, Id, FxArgs, FxPriority, PlayerRef, Consumer)}, following an entity. */
  public static void cue(ContentComponent owner, EntityRef at, Id cue, FxArgs args, FxPriority priority,
                         @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, FxKind.AESTHETIC, cause, fallback);
  }

  /** A cue with no visible fallback, for touches that only a capable client draws. */
  public static void accent(ContentComponent owner, EntityRef at, Id cue, FxArgs args, @Nullable PlayerRef cause) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.COMBAT, FxKind.AESTHETIC, cause, (FxEmitter none) -> {
    });
  }

  /** A line from one entity to another that pulses once; {@code fallback} draws it for other viewers. */
  public static void tether(ContentComponent owner, EntityRef from, EntityRef to, Id cue, @Nullable Rgb tint,
                            @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    FxArgs.Builder args = FxArgs.builder().entity("to", to.uuid());
    if (tint != null) {
      args.color("tint", tint);
    }
    cue(owner, from, cue, args.build(), FxPriority.COMBAT, cause, fallback);
  }

  public static FxArgs args(String name, double value) {
    return FxArgs.builder().number(name, value).build();
  }

  public static FxArgs toward(Vec3 direction) {
    return FxArgs.builder().vector("dir", direction).build();
  }

  public static boolean layers() {
    return LayerPort.current().available();
  }

  /** Shows a layer on {@code entity}; false where layers are not drawn. */
  public static boolean layer(EntityRef entity, LayerSpec spec) {
    LayerPort port = LayerPort.current();
    return port.available() && port.show(entity, spec);
  }

  public static void hide(EntityRef entity, Id layer) {
    LayerPort port = LayerPort.current();
    if (port.available()) {
      port.hide(entity, layer);
    }
  }

  /**
   * Counter stacks as notched pips on the shield face, seen by everyone tracking the player. The layer value holds the
   * lit pips in its low byte and the pip slots in the next.
   */
  public static void pips(PlayerRef player, int stacks, int slots) {
    if (stacks <= 0) {
      hide(player, BlockingDeclarations.LAYER_PIPS);
      return;
    }
    layer(player, LayerSpec.of(BlockingDeclarations.LAYER_PIPS).value(Math.min(255, stacks) | (Math.min(255, slots) << 8)));
  }

  /** A private outline on {@code target} for {@code viewer}; false when the viewer's client draws no marks. */
  public static boolean outline(String channel, PlayerRef viewer, EntityRef target, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer)
        && port.entity(channel, target.uuid().toString(), viewer, target, MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  /** A private line for {@code viewer}; false when the viewer's client draws no marks. */
  public static boolean line(String channel, String key, PlayerRef viewer, Loc from, Loc to, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.line(channel, key, viewer, from, to, MarkStyle.outline(color), ticks);
  }

  /** A translucent copy of {@code block} at {@code at} for {@code viewer}; false when the viewer draws no marks. */
  public static boolean ghost(String channel, String key, PlayerRef viewer, Loc at, Id block, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.ghost(channel, key, viewer, at,
        AdaptApi.platform().host().items().blockState(block), MarkStyle.outline(color).filled(0.35F), ticks);
  }

  /** Item sprites flying from {@code from} into {@code to}; false where the client cannot draw them. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to) {
    FlyInPort port = FlyInPort.current();
    return port.available() && port.fly(item, from, to, FlyInSpec.SINGLE);
  }

  public static boolean flyIn(ItemRef item, Loc from, Loc to) {
    FlyInPort port = FlyInPort.current();
    return port.available() && port.fly(item, from, to, FlyInSpec.SINGLE);
  }

  /**
   * Breaks {@code ordered} as a staged wave from the first block out, running {@code onBreak} for each in place of a
   * plain break; false where the caller breaks them all at once.
   */
  public static boolean breakWave(PlayerRef breaker, List<BlockRef> ordered, Consumer<BlockRef> onBreak) {
    BreakWavePort port = BreakWavePort.current();
    return port.available() && !ordered.isEmpty()
        && port.start(breaker, ordered, new BreakWaveSpec(2, 3, onBreak, null));
  }

  /**
   * Lobs {@code block} as a small thrown block from {@code from} at {@code target} on a short arc; {@code onStrike}
   * runs once if it strikes the target. False where thrown blocks do not exist and the caller deals its hit at once.
   */
  public static boolean lob(EntityRef thrower, BlockStateRef block, Loc from, EntityRef target, Consumer<EntityRef> onStrike) {
    ThrownPort port = ThrownPort.current();
    if (!port.available() || !from.sameWorld(target.location())) {
      return false;
    }
    Vec3 to = target.location().position().add(0D, target.height() * 0.6D, 0D);
    Vec3 gap = to.subtract(from.position());
    double flightTicks = Math.max(4D, Math.min(14D, gap.length() * 1.6D));
    Vec3 velocity = new Vec3(gap.x() / flightTicks, (gap.y() / flightTicks) + (LOB_GRAVITY * flightTicks * 0.5D),
        gap.z() / flightTicks);
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).gravity(LOB_GRAVITY).spin(30D)
        .lifetimeTicks(40).onHit((ThrownHit hit) -> {
          if (hit.entity() != null && hit.entity().uuid().equals(target.uuid())) {
            onStrike.accept(target);
          }
          hit.thrown().remove();
        }).build();
    return port.throwBlock(thrower, block, from, velocity, spec).isPresent();
  }

  /** A shockwave ripple; false where the caller still draws its ring. */
  public static boolean shock(Loc center, double radius, double strength, @Nullable PlayerRef cause) {
    ShockPort port = ShockPort.current();
    return port.available() && port.shock(center, new ShockSpec(radius, strength, Math.max(4, (int) (radius * 2)), cause));
  }

  /** Whether declared items and blocks are registered game content here, not just named stand-ins. */
  public static boolean registered() {
    return Declarations.registered();
  }

  public static boolean motion() {
    return MotionLedger.port().available();
  }

  /**
   * Lets the player use {@code kernel} at {@code level}, or takes it away at level 0; repeated calls with the same
   * level send nothing. False where kernels do not run.
   */
  public static boolean grant(PlayerRef player, Id kernel, int level) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return false;
    }
    String key = player.uuid() + "|" + kernel;
    Integer before = level > 0 ? GRANTED.put(key, level) : GRANTED.remove(key);
    if (before != null && before == level) {
      return true;
    }
    if (level > 0) {
      port.grant(player, kernel, MotionTuning.ofLevel(level));
    } else if (before != null) {
      port.revoke(player, kernel);
    }
    return true;
  }

  /** Grants {@code kernel} and hands it one charge, so a kernel waiting on a server event fires on the next tick. */
  public static boolean fire(PlayerRef player, Id kernel, int level) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return false;
    }
    port.grant(player, kernel, MotionTuning.ofLevel(level));
    port.charge(player, kernel, 1, 0);
    return true;
  }

  /** Listens for presses of {@code binding} by players {@code owner} may act for. */
  public static Subscription onPress(Adaptation<?> owner, Binding binding, Consumer<PlayerRef> pressed) {
    return BindingRoute.edges(owner, binding, (PlayerRef player, KeyEdge edge) -> {
      if (edge == KeyEdge.PRESS) {
        pressed.accept(player);
      }
    });
  }
}
