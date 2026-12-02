package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.CustomEffect;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectCategory;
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
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** The modded paths the Axes and Pickaxes abilities share: staged breaks, falling pieces, fly-ins, shocks, layers. */
public final class AxeFidelity {
  /** Bark Hide's registered effect: its stacks raise max absorption where the attribute exists. */
  public static final CustomEffect.Definition BARK_HIDE = CustomEffect.builder(AdaptIds.Effects.BARK_HIDE,
          Id.minecraft("absorption"))
      .category(EffectCategory.BENEFICIAL)
      .color(new Rgb(122, 86, 52))
      .modifier(Attributes.MAX_ABSORPTION, 4D, AttributeOperation.ADD_VALUE)
      .build();
  /** Ticks each block shows destroy stages before it breaks. */
  public static final int STAGE_TICKS = 3;
  /** Ticks a fly-in takes from block to hand. */
  public static final int FLY_IN_TICKS = 8;
  private static final FlyInSpec PICKUP = new FlyInSpec(1, FLY_IN_TICKS, 0.6D, null);

  private AxeFidelity() {
  }

  /**
   * Breaks {@code ordered} as a staged wave lasting about {@code ticks}; {@code onBreak} runs for each block in turn.
   * False when no wave can run, and the caller breaks everything at once as before.
   */
  public static boolean wave(PlayerRef breaker, List<BlockRef> ordered, int ticks, Consumer<BlockRef> onBreak,
                             @Nullable Runnable onDone) {
    BreakWavePort port = BreakWavePort.current();
    if (!port.available() || ordered.isEmpty()) {
      return false;
    }
    BreakWaveSpec spec = new BreakWaveSpec(BreakOrder.pace(ordered.size(), ticks), STAGE_TICKS, onBreak, onDone);
    return port.start(breaker, List.copyOf(ordered), spec);
  }

  /**
   * Plays cue {@code id} at {@code at}. Viewers who cannot play it get {@code legacy}, today's effect, started once
   * however many of them there are; on a platform without cues that is every viewer, as before.
   */
  public static void cue(ContentComponent owner, Loc at, Id id, FxArgs args, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Runnable legacy) {
    AtomicBoolean started = new AtomicBoolean();
    Fx.cue(owner, at, new FxCue(id, args), priority, kind, cause, (FxEmitter fallback) -> {
      if (started.compareAndSet(false, true)) {
        legacy.run();
      }
    });
  }

  /** As {@link #cue(ContentComponent, Loc, Id, FxArgs, FxPriority, FxKind, PlayerRef, Runnable)}, at an entity. */
  public static void cue(ContentComponent owner, EntityRef at, Id id, FxArgs args, FxPriority priority, FxKind kind,
                         @Nullable PlayerRef cause, Runnable legacy) {
    AtomicBoolean started = new AtomicBoolean();
    Fx.cue(owner, at, new FxCue(id, args), priority, kind, cause, (FxEmitter fallback) -> {
      if (started.compareAndSet(false, true)) {
        legacy.run();
      }
    });
  }

  /** Draws {@code item} flying from {@code from} to {@code to}; false where no client draws it. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to) {
    FlyInPort port = FlyInPort.current();
    return port.available() && item != null && !item.isEmpty() && port.fly(item, from, to, PICKUP);
  }

  /** Draws every stack in {@code items} flying from {@code from} to {@code to}; false where no client draws it. */
  public static boolean flyIn(List<ItemRef> items, Loc from, EntityRef to) {
    if (!FlyInPort.current().available()) {
      return false;
    }
    boolean any = false;
    for (ItemRef item : items) {
      any |= flyIn(item, from, to);
    }
    return any;
  }

  /** A ground ripple to {@code radius}; false where no client draws it and the caller keeps its particle ring. */
  public static boolean shock(Loc center, double radius, double strength, @Nullable PlayerRef cause) {
    ShockPort port = ShockPort.current();
    return port.available() && port.shock(center, new ShockSpec(radius, strength, shockTicks(radius), cause));
  }

  /** A ground ripple shaped by {@code spec}; false where no client draws it. */
  public static boolean shock(Loc center, ShockSpec spec) {
    ShockPort port = ShockPort.current();
    return port.available() && port.shock(center, spec);
  }

  /** Ticks a ripple takes to reach {@code radius}: about two blocks a tick, at least two ticks. */
  public static int shockTicks(double radius) {
    return Math.max(2, (int) Math.ceil(radius / 2D));
  }

  /**
   * Holds {@code stacks} of Bark Hide as the registered {@code adapt:bark_hide} effect, whose own modifier raises the
   * absorption ceiling; false where effects are not registered and the caller keeps the attribute path.
   */
  public static boolean barkHide(LivingRef entity, int stacks, int ticks) {
    if (!Declarations.registered() || !entity.hasAttribute(Attributes.MAX_ABSORPTION)) {
      return false;
    }
    entity.removeEffect(AdaptIds.Effects.BARK_HIDE);
    if (stacks > 0 && ticks > 0) {
      entity.addEffect(EffectInstance.of(AdaptIds.Effects.BARK_HIDE, ticks, stacks - 1));
    }
    return true;
  }

  /** Shows {@code layer} on {@code entity} at {@code value}; false where layers are not drawn. */
  public static boolean layer(EntityRef entity, Id layer, int value, int ticks) {
    LayerPort port = LayerPort.current();
    if (!port.available()) {
      return false;
    }
    if (value <= 0) {
      port.hide(entity, layer);
      return true;
    }
    return port.show(entity, LayerSpec.of(layer).value(value).forTicks(ticks));
  }

  /**
   * Captured blocks of a piece about to fall: their states and offsets from {@code pivot}, taken before they break.
   */
  public record Piece(Loc pivot, List<BlockStateRef> states, List<Vec3> offsets) {
    public static Piece of(Loc pivot, List<BlockRef> blocks) {
      if (!ThrownPort.current().available()) {
        return new Piece(pivot, List.of(), List.of());
      }
      List<BlockStateRef> states = new ArrayList<>(blocks.size());
      List<Vec3> offsets = new ArrayList<>(blocks.size());
      for (BlockRef block : blocks) {
        states.add(block.state());
        offsets.add(new Vec3(block.x() - Math.floor(pivot.x()), block.y() - Math.floor(pivot.y()),
            block.z() - Math.floor(pivot.z())));
      }
      return new Piece(pivot, states, offsets);
    }
  }

  /**
   * Tips {@code piece} away from {@code thrower} as one rigid {@code style} entity that breaks apart where it lands.
   * The blocks themselves break through the caller's normal path; the piece only shows the fall. Empty where no
   * client draws thrown blocks.
   */
  public static Optional<Thrown> fall(EntityRef thrower, Piece piece, Id style, @Nullable Consumer<ThrownHit> onLand) {
    ThrownPort port = ThrownPort.current();
    if (!port.available() || piece.states().isEmpty()) {
      return Optional.empty();
    }
    Vec3 away = tipDirection(thrower.location().position(), piece.pivot().position());
    ThrownSpec spec = ThrownSpec.builder(style)
        .spin(6D)
        .gravity(0.06D)
        .drag(0.02D)
        .lifetimeTicks(80)
        .onHit((ThrownHit hit) -> {
          hit.thrown().remove();
          if (onLand != null) {
            onLand.accept(hit);
          }
        })
        .build();
    if (piece.states().size() == 1) {
      return port.throwBlock(thrower, piece.states().get(0), piece.pivot(), away.multiply(0.18D).add(0D, 0.12D, 0D), spec);
    }
    return port.throwBlocks(thrower, piece.states(), piece.offsets(), piece.pivot(), away.multiply(0.12D), spec);
  }

  /** The felled-tree style for a whole tree, the plain thrown block for a single log. */
  public static Id pieceStyle(int blocks) {
    return blocks > 1 ? AdaptIds.EntityStyles.FELLED_TREE : AdaptIds.EntityStyles.THROWN_BLOCK;
  }

  /** The horizontal direction from {@code from} toward {@code to}, normalized; along +X when they share a column. */
  public static Vec3 tipDirection(Vec3 from, Vec3 to) {
    Vec3 flat = new Vec3(to.x() - from.x(), 0D, to.z() - from.z());
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(1D, 0D, 0D) : flat.normalize();
  }
}
