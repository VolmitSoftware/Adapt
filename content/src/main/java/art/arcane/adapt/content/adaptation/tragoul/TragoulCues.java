package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

/** TragOul's cue, layer and screen calls, each with the particles it draws today as the fallback. */
public final class TragoulCues {
  static final int SHOCK_TICKS = 4;

  private TragoulCues() {
  }

  public static void play(ContentComponent owner, Loc at, Id cue, FxArgs args, FxPriority priority,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, FxKind.AESTHETIC, cause, fallback);
  }

  public static void play(ContentComponent owner, EntityRef at, Id cue, FxArgs args, FxPriority priority,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, FxKind.AESTHETIC, cause, fallback);
  }

  /** Shows a layer where layers render; false where they do not, so the caller keeps its particles. */
  public static boolean layer(EntityRef entity, LayerSpec spec) {
    LayerPort layers = LayerPort.current();
    return layers.available() && layers.show(entity, spec);
  }

  public static void hideLayer(EntityRef entity, Id layer) {
    LayerPort layers = LayerPort.current();
    if (layers.available()) {
      layers.hide(entity, layer);
    }
  }

  /** Plays a screen effect for the viewer; false for a viewer whose client does not draw it. */
  public static boolean screen(PlayerRef viewer, ScreenFx effect) {
    ScreenPort screens = ScreenPort.current();
    return screens.renders(viewer) && screens.play(viewer, effect);
  }

  /** Whether declared items, blocks and effects are registered game content here. */
  public static boolean registered() {
    return Declarations.registered();
  }

  /** Flies an item sprite from {@code from} into {@code to}; false where fly-ins are not drawn. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to) {
    FlyInPort flyIns = FlyInPort.current();
    return flyIns.available() && flyIns.fly(item, from, to, FlyInSpec.SINGLE);
  }

  /** A shockwave ripple to {@code radius}; false where shockwaves are not drawn, so the caller keeps its ring. */
  public static boolean shock(Loc center, double radius, double strength, @Nullable PlayerRef cause) {
    ShockPort shocks = ShockPort.current();
    return shocks.available() && shocks.shock(center, new ShockSpec(radius, strength, SHOCK_TICKS, cause));
  }

  /** Cue arguments for a line from {@code from} to {@code to}: its offset as dx, dy and dz from the cue's anchor. */
  public static FxArgs.Builder toward(Loc from, Loc to) {
    return FxArgs.builder().number("dx", to.x() - from.x()).number("dy", to.y() - from.y())
        .number("dz", to.z() - from.z());
  }

  /** The Minecraft yaw, in whole degrees, of where {@code entity} is heading: its level motion, else its look. */
  public static int headingYaw(EntityRef entity) {
    Vec3 motion = entity.velocity().withY(0D);
    Vec3 heading = motion.lengthSquared() > 0.0025D ? motion : entity.location().direction().withY(0D);
    return (int) Math.round(Math.toDegrees(Math.atan2(-heading.x(), heading.z())));
  }

  /** Adds hx and hz, the level unit vector from {@code at} toward {@code attacker}; nothing without one. */
  public static FxArgs.Builder hitSide(FxArgs.Builder args, Loc at, @Nullable EntityRef attacker) {
    if (attacker == null) {
      return args;
    }
    Vec3 toward = attacker.location().position().subtract(at.position()).withY(0D);
    if (toward.lengthSquared() < 1.0E-6D) {
      return args;
    }
    Vec3 unit = toward.normalize();
    return args.number("hx", unit.x()).number("hz", unit.z());
  }

  /** Flies {@code count} item sprites from {@code from} into {@code to}; false where fly-ins are not drawn. */
  public static boolean flyIn(ItemRef item, Loc from, EntityRef to, int count) {
    FlyInPort flyIns = FlyInPort.current();
    return flyIns.available() && flyIns.fly(item, from, to, new FlyInSpec(Math.max(1, count), 10, 0.8D, null));
  }

  /** An outline that follows {@code entity} for {@code viewer} only; false where that client draws no marks. */
  public static boolean markEntity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style,
                                   int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.entity(channel, key, viewer, entity, style, ticks);
  }

  /** A line from {@code start} to {@code end} for {@code viewer} only; false where that client draws no marks. */
  public static boolean markLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, MarkStyle style,
                                 int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.line(channel, key, viewer, start, end, style, ticks);
  }

  /** Holds {@code cue} at {@code at} under the channel and key; false where anchors do not exist. */
  public static boolean anchor(Id channel, String key, Loc at, FxCue cue, int ticks) {
    AnchorPort anchors = AnchorPort.current();
    if (!anchors.available()) {
      return false;
    }
    Optional<Anchor> placed = anchors.place(at, new AnchorSpec(channel, key, cue, ticks, false));
    return placed.isPresent();
  }
}
