package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.UUID;

/**
 * Private sight aids: client-drawn marks for a viewer whose client draws them, else the block displays used before.
 * Channels and keys are shared by both, so a clear removes either.
 */
public final class MarkViews {
  private static final Vec3 UNIT = new Vec3(1.0D, 1.0D, 1.0D);
  private static final double BEAM_HEIGHT = 96.0D;
  private static final Rgb UNLIT = Rgb.of(0xFFFFFF);

  private MarkViews() {
  }

  /** An outline through walls on the real block at {@code location}, or a glowing copy of {@code block}. */
  public static boolean block(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block, Rgb color,
                              int ticks) {
    Loc corner = new Loc(location.world(), location.blockX(), location.blockY(), location.blockZ());
    if (MarkPort.current().box(channel, key, viewer, corner, UNIT, MarkStyle.outline(color).seenThroughWalls(), ticks)) {
      return true;
    }
    return ViewerDisplayPort.current().showBlock(channel, key, viewer, location, block, color, Math.max(1, ticks));
  }

  public static boolean persistentBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                                        Rgb color) {
    Loc corner = new Loc(location.world(), location.blockX(), location.blockY(), location.blockZ());
    if (MarkPort.current().box(channel, key, viewer, corner, UNIT, MarkStyle.outline(color).seenThroughWalls(), 0)) {
      return true;
    }
    return ViewerDisplayPort.current().showPersistentBlock(channel, key, viewer, location, block, color);
  }

  public static boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                             Rgb color, double thickness, int ticks) {
    MarkStyle style = new MarkStyle(color, 1.0F, (float) Math.max(1.0D, thickness * 16.0D), false, true);
    if (MarkPort.current().line(channel, key, viewer, start, end, style, ticks)) {
      return true;
    }
    return ViewerDisplayPort.current().showLine(channel, key, viewer, start, end, block, color, thickness, Math.max(1, ticks));
  }

  /**
   * A wireframe box; the inward copy the display fallback needs is not drawn as a mark. {@code color} is the glow, or
   * null for an unlit box, which a mark draws white.
   */
  public static boolean cuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, BlockStateRef block,
                               Rgb color, boolean inside, int ticks) {
    if (MarkPort.current().renders(viewer)) {
      MarkStyle style = MarkStyle.outline(color == null ? UNLIT : color).filled(0.08F);
      return inside || MarkPort.current().box(channel, key, viewer, minimum, size, style, ticks);
    }
    return ViewerDisplayPort.current().showCuboid(channel, key, viewer, minimum, size, block, color, inside, Math.max(1, ticks));
  }

  /** A waypoint beam standing on {@code base}; false where the viewer's client does not draw marks. */
  public static boolean beam(String channel, String key, PlayerRef viewer, Loc base, Rgb color, int ticks) {
    Loc top = base.add(0.0D, BEAM_HEIGHT, 0.0D);
    return MarkPort.current().line(channel, key, viewer, base, top, new MarkStyle(color, 0.7F, 6.0F, false, true), ticks);
  }

  /** A thin line such as a tether or command ping; false where the viewer's client does not draw marks. */
  public static boolean tether(String channel, String key, PlayerRef viewer, Loc from, Loc to, Rgb color, int ticks) {
    return MarkPort.current().line(channel, key, viewer, from, to, new MarkStyle(color, 0.8F, 1.5F, false, false), ticks);
  }

  /** An exact-colour outline on {@code entity}; false where the viewer's client does not draw marks. */
  public static boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, Rgb color, int ticks) {
    return MarkPort.current().entity(channel, key, viewer, entity, MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  public static void clearViewer(String channel, UUID viewer) {
    MarkPort.current().clearViewer(channel, viewer);
    ViewerDisplayPort.current().clearViewer(channel, viewer);
  }

  public static void clearViewerKey(String channel, String key, UUID viewer) {
    MarkPort.current().clearViewerKey(channel, key, viewer);
    ViewerDisplayPort.current().clearViewerKey(channel, key, viewer);
  }

  public static void clearChannel(String channel) {
    MarkPort.current().clearChannel(channel);
    ViewerDisplayPort.current().clearChannel(channel);
  }
}
