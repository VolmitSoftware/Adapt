package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import java.util.function.Predicate;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.entity.Hand;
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

  /** Crack fragments of {@code block}, for viewers without cues. */
  public static ParticleSpec crack(Id block) {
    return Particles.blockCrack(AdaptApi.platform().host().items().blockState(block));
  }

  /** {@code player}'s look laid level and made unit. */
  public static Vec3 level(PlayerRef player) {
    Vec3 look = player.eyeLocation().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    return flat.lengthSquared() < 1.0E-6D ? Vec3.fromRotation(player.location().yaw(), 0F) : flat.normalize();
  }

  /** A turn about the vertical that faces a pack card along level {@code facing}. */
  public static Quat facing(Vec3 facing) {
    return Quat.axisAngle(0F, 1F, 0F, (float) Math.atan2(facing.x(), facing.z()));
  }

  /**
   * For pack viewers among {@code audience} without cues: one baked {@code look} of {@code size} blocks at {@code at},
   * turned by {@code tilt}, held {@code ticks} and faded out.
   */
  public static void packCard(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint,
                              double size, Quat tilt, int ticks, Predicate<PlayerRef> audience) {
    PackScene scene = PackScene.open(owner, at, 48D, ticks + 12, FxKind.AESTHETIC, cause, 1D,
        (PlayerRef viewer) -> DisplayRig.fallbackViewer(viewer) && audience.test(viewer));
    if (scene == null) {
      return;
    }
    scene.part(look, tint, Vec3.ZERO, new Vec3(size, size, size), tilt, 0D);
    scene.show();
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
  }

  /**
   * For pack viewers without cues: {@code count} baked {@code look} pieces of {@code size} blocks leaving {@code at} and
   * dropping {@code drop} blocks over {@code ticks}, spread a little along level {@code away}, then fading.
   */
  public static void packDrop(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint,
                              int count, double size, Vec3 away, double drop, int ticks) {
    PackScene scene = PackScene.open(owner, at, 48D, ticks + 12, FxKind.AESTHETIC, cause, 1D);
    if (scene == null || count <= 0) {
      return;
    }
    Vec3 piece = new Vec3(size, size, size);
    int[] parts = new int[count];
    for (int index = 0; index < count; index++) {
      parts[index] = scene.part(look, tint, Vec3.ZERO, piece, Quat.axisAngle(0F, 1F, 0F, index * 1.3F), 0D);
    }
    scene.show();
    Vec3 flat = new Vec3(away.x(), 0D, away.z());
    Vec3 base = flat.lengthSquared() < 1.0E-6D ? new Vec3(1D, 0D, 0D) : flat.normalize();
    scene.later(1, () -> {
      for (int index = 0; index < count; index++) {
        double angle = count <= 1 ? 0D : (index / (count - 1D) * 2D - 1D) * 0.7D;
        Vec3 out = new Vec3(base.x() * Math.cos(angle) - base.z() * Math.sin(angle), 0D,
            base.x() * Math.sin(angle) + base.z() * Math.cos(angle));
        scene.move(parts[index], out.multiply(0.3D).add(0D, size * 0.5D - drop, 0D), piece, ticks);
      }
    });
    scene.later(ticks + 2, () -> scene.end(4, 1D));
  }

  /**
   * For pack viewers among {@code audience} without cues: one baked {@code look} of {@code size} blocks that starts
   * {@code stops[0]} from {@code at} and moves through the later stops, {@code legTicks} per leg, then fades.
   */
  public static void packFlight(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint,
                                double size, Quat tilt, int legTicks, Predicate<PlayerRef> audience, Vec3... stops) {
    int legs = Math.max(0, stops.length - 1);
    PackScene scene = PackScene.open(owner, at, 48D, legs * legTicks + 12, FxKind.AESTHETIC, cause, 1D,
        (PlayerRef viewer) -> DisplayRig.fallbackViewer(viewer) && audience.test(viewer));
    if (scene == null || stops.length == 0) {
      return;
    }
    Vec3 piece = new Vec3(size, size, size);
    int part = scene.part(look, tint, stops[0], piece, tilt, 0D);
    scene.show();
    for (int leg = 1; leg <= legs; leg++) {
      Vec3 stop = stops[leg];
      scene.later((leg - 1) * legTicks + 1, () -> scene.move(part, stop, piece, legTicks));
    }
    scene.later(legs * legTicks + 1, () -> scene.end(3, 0.5D));
  }

  /**
   * For viewers among {@code audience} without cues or pack: one {@code item} display of {@code size} blocks that
   * starts {@code stops[0]} from {@code at} and moves through the later stops, {@code legTicks} per leg, then closes.
   */
  public static void plainFlight(ContentComponent owner, Loc at, @Nullable PlayerRef cause, Id item, double size, int legTicks,
                                 Predicate<PlayerRef> audience, Vec3... stops) {
    int legs = Math.max(0, stops.length - 1);
    ItemRef shown = stops.length == 0 ? null : AdaptApi.platform().host().items().create(item, 1);
    if (shown == null || shown.isEmpty()) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, at, 48D, legs * legTicks + 4, FxKind.AESTHETIC, cause,
        (PlayerRef viewer) -> PackLook.plainViewer(viewer) && audience.test(viewer));
    if (rig == null) {
      return;
    }
    Vec3 scale = new Vec3(size, size, size);
    ItemDisplayRef part = rig.item(shown, new Transform(stops[0], Quat.IDENTITY, scale, Quat.IDENTITY), Billboard.CENTER,
        new Brightness(15, 15));
    if (part == null) {
      rig.close();
      return;
    }
    rig.reveal();
    for (int leg = 1; leg <= legs; leg++) {
      Vec3 stop = stops[leg];
      rig.later((leg - 1) * legTicks + 1, () -> rig.pose(part, new Transform(stop, Quat.IDENTITY, scale, Quat.IDENTITY), legTicks));
    }
    rig.later(legs * legTicks + 2, rig::close);
  }

  /** Everyone but {@code player}, for a rig that would sit in that player's own view. */
  public static Predicate<PlayerRef> others(PlayerRef player) {
    return (PlayerRef viewer) -> !viewer.uuid().equals(player.uuid());
  }

  /** Offset of {@code player}'s raised off-hand shield face from their feet. */
  public static Vec3 shieldOffset(PlayerRef player) {
    Loc feet = player.location();
    Loc face = FxAnchors.shield(player, Hand.OFF_HAND);
    return new Vec3(face.x() - feet.x(), face.y() - feet.y(), face.z() - feet.z());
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
}
