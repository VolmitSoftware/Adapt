package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;


/**
 * The modded visuals the crafting and sword abilities share. Every call reports false where its port is unavailable
 * or the viewer cannot draw it, and the caller then runs the code it has always run.
 */
public final class FidelityKit {
  private FidelityKit() {
  }

  /** A static layer on {@code entity} for everyone tracking it. */
  public static boolean layer(EntityRef entity, Id layer, @Nullable Rgb tint, int value, int ticks) {
    LayerPort port = LayerPort.current();
    if (!port.available()) {
      return false;
    }
    LayerSpec spec = LayerSpec.of(layer).value(value).forTicks(Math.max(0, ticks));
    return port.show(entity, tint == null ? spec : spec.tint(tint));
  }

  /** A static layer carrying {@code item}, such as a held or worn thing. */
  public static boolean carried(EntityRef entity, Id layer, ItemRef item, int value, int ticks) {
    LayerPort port = LayerPort.current();
    return port.available()
        && port.show(entity, LayerSpec.of(layer).item(item).value(value).forTicks(Math.max(0, ticks)));
  }

  /**
   * A static layer on {@code entity} only {@code viewer} sees: the look for a state only its owner should know, such as
   * charges left or a buffer's fill. Give it {@code ticks} or {@link #hide} it when the state ends.
   */
  public static boolean privateLayer(EntityRef entity, Id layer, PlayerRef viewer, @Nullable Rgb tint, int value,
                                     int ticks) {
    LayerPort port = LayerPort.current();
    if (!port.available()) {
      return false;
    }
    LayerSpec spec = LayerSpec.of(layer).value(value).forTicks(Math.max(0, ticks)).onlyFor(viewer);
    return port.show(entity, tint == null ? spec : spec.tint(tint));
  }

  public static void hide(EntityRef entity, Id layer) {
    LayerPort port = LayerPort.current();
    if (port.available()) {
      port.hide(entity, layer);
    }
  }

  /**
   * {@code target} glows for {@code viewer} alone for {@code ticks}, in the exact colour where their client draws
   * outlines. False where private glow is unavailable; there is no public Glowing fallback.
   */
  public static boolean privateGlow(GlowLayer layer, PlayerRef viewer, EntityRef target, Rgb color, int ticks) {
    return ViewerGlowPort.current().setFor(layer, target, viewer, color, ticks);
  }

  /** An outline on {@code target} only {@code viewer} sees. */
  public static boolean outline(String channel, PlayerRef viewer, EntityRef target, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.entity(channel, target.uuid().toString(), viewer, target,
        MarkStyle.outline(color).seenThroughWalls(), Math.max(0, ticks));
  }

  /** A line from {@code start} to {@code end} only {@code viewer} sees. */
  public static boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, Rgb color, int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.line(channel, key, viewer, start, end, MarkStyle.outline(color),
        Math.max(0, ticks));
  }

  /** A box from the block corner {@code minimum} of {@code size} only {@code viewer} sees. */
  public static boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, Rgb color,
                            int ticks) {
    MarkPort port = MarkPort.current();
    return port.renders(viewer) && port.box(channel, key, viewer, minimum, size, MarkStyle.outline(color),
        Math.max(0, ticks));
  }

  public static void clearMark(String channel, String key, PlayerRef viewer) {
    MarkPort port = MarkPort.current();
    if (port.renders(viewer)) {
      port.clearViewerKey(channel, key, viewer.uuid());
    }
  }

  /** A shockwave ring; damage and knockback stay with the caller. */
  public static boolean shock(Loc center, double radius, double strength, int ticks, @Nullable PlayerRef cause) {
    ShockPort port = ShockPort.current();
    return port.available() && port.shock(center, new ShockSpec(radius, strength, Math.max(1, ticks), cause));
  }

  /** Item sprites flying from {@code from} to {@code to}; the caller still moves the real items. */
  public static boolean fly(ItemRef item, Loc from, EntityRef to) {
    FlyInPort port = FlyInPort.current();
    return port.available() && item != null && !item.isEmpty() && port.fly(item, from, to, FlyInSpec.SINGLE);
  }

  public static boolean fly(ItemRef item, Loc from, Loc to) {
    FlyInPort port = FlyInPort.current();
    return port.available() && item != null && !item.isEmpty() && port.fly(item, from, to, FlyInSpec.SINGLE);
  }

  /** A screen effect for one viewer. */
  public static boolean screen(PlayerRef viewer, ScreenFx effect) {
    ScreenPort port = ScreenPort.current();
    return port.renders(viewer) && port.play(viewer, effect);
  }

  /** Turns a vanilla projectile in flight into a styled bolt with a trail. */
  public static boolean bolt(ProjectileRef projectile, Id style, @Nullable Id trail) {
    BoltPort port = BoltPort.current();
    if (!port.available()) {
      return false;
    }
    BoltSpec.Builder spec = BoltSpec.builder(style);
    if (trail != null) {
      spec.trail(trail);
    }
    return port.adopt(projectile, spec.build()).isPresent();
  }
}
