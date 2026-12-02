package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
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
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The modded-fidelity calls the Unarmed and Stealth abilities share. Each one reports whether the platform did it; a
 * false answer means the caller keeps the effect it always had.
 */
public final class UnarmedFx {
  private static final int MARK_TICKS = 40;

  private UnarmedFx() {
  }

  /** Declared effects, blocks and entity styles are registered game content here. */
  public static boolean registered() {
    return Declarations.registered();
  }

  /** Gives {@code living} the registered effect {@code effect}; false where it is not registered content. */
  public static boolean effect(LivingRef living, Id effect, int ticks, int amplifier) {
    if (!registered()) {
      return false;
    }
    return living.addEffect(EffectInstance.of(effect, ticks, amplifier).withParticles(false));
  }

  /** The named cue {@code cue} at {@code at}; {@code fallback} draws what the effect always was. */
  public static void cue(ContentComponent owner, Loc at, Id cue, FxArgs args, @Nullable PlayerRef cause,
                         Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.COMBAT, FxKind.AESTHETIC, cause, fallback);
  }

  /** As {@link #cue(ContentComponent, Loc, Id, FxArgs, PlayerRef, Consumer)}, following {@code at}. */
  public static void cue(ContentComponent owner, EntityRef at, Id cue, FxArgs args, @Nullable PlayerRef cause,
                         Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.COMBAT, FxKind.AESTHETIC, cause, fallback);
  }

  /** {@code args} with {@code dx}, {@code dy} and {@code dz}, the offset from {@code from} to {@code to} a cue line draws. */
  public static FxArgs.Builder offset(FxArgs.Builder args, Loc from, Loc to) {
    Vec3 path = to.position().subtract(from.position());
    return args.number("dx", path.x()).number("dy", path.y()).number("dz", path.z());
  }

  /**
   * {@code args} with {@code arc}, the start angle in degrees of a cue arc spanning {@code span} degrees centred on
   * {@code direction}, plus its flat {@code dx} and {@code dz}.
   */
  public static FxArgs.Builder facing(FxArgs.Builder args, Vec3 direction, double span) {
    return args.number("arc", Math.toDegrees(Math.atan2(direction.z(), direction.x())) - (span / 2D))
        .number("dx", direction.x()).number("dz", direction.z());
  }

  /** {@code item} flies from {@code from} to {@code to} before it shows in the inventory. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to) {
    return !item.isEmpty() && FlyInPort.current().fly(item, from, to, FlyInSpec.SINGLE);
  }

  /** {@code item} flies from {@code from} to the spot {@code to}, where the server drops it. */
  public static boolean flyTo(ItemRef item, Loc from, Loc to) {
    return !item.isEmpty() && FlyInPort.current().fly(item, from, to, FlyInSpec.SINGLE);
  }

  /** A shockwave ring at {@code center}. */
  public static boolean shock(Loc center, double radius, double strength, @Nullable PlayerRef cause) {
    return ShockPort.current().shock(center, new ShockSpec(radius, strength, 8, cause));
  }

  /** Staged breaking of {@code blocks} in their order, {@code onBreak} breaking each on the server. */
  public static boolean breakWave(PlayerRef breaker, List<BlockRef> blocks, Consumer<BlockRef> onBreak) {
    return !blocks.isEmpty() && BreakWavePort.current().available()
        && BreakWavePort.current().start(breaker, blocks, new BreakWaveSpec(1, 2, onBreak, null));
  }

  /** The static layer {@code layer} on {@code entity} for {@code ticks}, for {@code viewer} alone when given. */
  public static boolean layer(EntityRef entity, Id layer, int value, @Nullable Rgb tint, int ticks,
                              @Nullable PlayerRef viewer) {
    LayerSpec spec = LayerSpec.of(layer).value(value).forTicks(ticks);
    if (tint != null) {
      spec = spec.tint(tint);
    }
    if (viewer != null) {
      spec = spec.onlyFor(viewer);
    }
    return LayerPort.current().available() && LayerPort.current().show(entity, spec);
  }

  /** An outline of {@code entity} for {@code viewer} in {@code color}, seen through walls. */
  public static boolean outline(String channel, PlayerRef viewer, EntityRef entity, Rgb color, int ticks) {
    return MarkPort.current().entity(channel, entity.uuid().toString(), viewer, entity,
        MarkStyle.outline(color).seenThroughWalls(), ticks <= 0 ? MARK_TICKS : ticks);
  }

  /** A line from {@code from} to {@code to} for {@code viewer} in {@code color}. */
  public static boolean line(String channel, String key, PlayerRef viewer, Loc from, Loc to, Rgb color, int ticks) {
    return MarkPort.current().line(channel, key, viewer, from, to, MarkStyle.outline(color), ticks);
  }

  /** Runs {@code entity} at {@code factor} of its normal tick rate for {@code ticks}. */
  public static boolean timeScale(EntityRef entity, double factor, int ticks) {
    return TimePort.current().entitiesAvailable() && TimePort.current().scale(entity, factor, ticks);
  }

  /**
   * Arms the server-armed impulse {@code kernel} for {@code player} with {@code speed} and {@code lift}; the client
   * plays it on its next tick. False where kernels are not predicted.
   */
  public static boolean impulse(PlayerRef player, Id kernel, double speed, double lift) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return false;
    }
    motion.grant(player, kernel, new MotionTuning(1, Map.of("speed", speed, "lift", lift)));
    motion.charge(player, kernel, 1, 0);
    return true;
  }
}
