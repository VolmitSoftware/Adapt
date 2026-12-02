package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;

/** Client-drawn ghosts and chalk strokes for one builder. Every call reports false where the viewer cannot draw marks. */
public final class ArchitectMarks {
  public static final Rgb GHOST = Rgb.of(0x7FD8FF);
  public static final Rgb MISSING = Rgb.of(0xFF6A5A);
  public static final Rgb CHALK = Rgb.of(0xF2EFE6);

  private ArchitectMarks() {
  }

  public static boolean renders(PlayerRef viewer) {
    return viewer != null && MarkPort.current().renders(viewer);
  }

  /** Redraws the channel as a ghost of each source block on its free face. */
  public static boolean ghosts(PlayerRef viewer, String channel, Map<BlockRef, BlockFace> faces) {
    if (!renders(viewer)) {
      return false;
    }
    MarkPort marks = MarkPort.current();
    marks.clearViewer(channel, viewer.uuid());
    MarkStyle style = MarkStyle.outline(GHOST).filled(0.35F);
    for (Map.Entry<BlockRef, BlockFace> entry : faces.entrySet()) {
      if (entry.getKey() == null || entry.getValue() == null) {
        continue;
      }
      BlockRef target = entry.getKey().relative(entry.getValue());
      if (target.type().isAir()) {
        marks.ghost(channel, key(target), viewer, target.location(), entry.getKey().state(), style, 0);
      }
    }
    return true;
  }

  public static boolean ghost(PlayerRef viewer, String channel, String key, Loc location, BlockStateRef block,
                              Rgb tint, int durationTicks) {
    return renders(viewer) && MarkPort.current().ghost(channel, key, viewer, location, block,
        MarkStyle.outline(tint).filled(0.35F), durationTicks);
  }

  /** A chalk stroke from {@code start} to {@code end}, drawn on the surfaces it crosses. */
  public static boolean stroke(PlayerRef viewer, String channel, String key, Loc start, Loc end, Rgb color,
                               int durationTicks) {
    return renders(viewer) && MarkPort.current().line(channel, key, viewer, start, end,
        new MarkStyle(color, 0.9F, 3.0F, false, false), durationTicks);
  }

  /** A flat chalk mark lying on the top of the block at {@code location}. */
  public static boolean decal(PlayerRef viewer, String channel, String key, Loc location, Rgb color) {
    return renders(viewer) && MarkPort.current().box(channel, key, viewer, location.add(0.1D, 0.01D, 0.1D),
        new Vec3(0.8D, 0.02D, 0.8D), new MarkStyle(color, 0.85F, 1.0F, true, false), 0);
  }

  /** A private outline that follows {@code entity}, seen through walls. */
  public static boolean outline(PlayerRef viewer, String channel, EntityRef entity, Rgb color, int durationTicks) {
    return renders(viewer) && MarkPort.current().entity(channel, entity.uuid().toString(), viewer, entity,
        MarkStyle.outline(color).seenThroughWalls(), Math.max(1, durationTicks));
  }

  /** A private outline around one block, seen through walls. */
  public static boolean block(PlayerRef viewer, String channel, BlockRef block, Rgb color, int durationTicks) {
    return renders(viewer) && MarkPort.current().box(channel, key(block), viewer, block.location(),
        new Vec3(1.0D, 1.0D, 1.0D), MarkStyle.outline(color).seenThroughWalls(), Math.max(1, durationTicks));
  }

  /** A flat ring of {@code points} chalk segments around {@code center}, lying at its height. */
  public static boolean ring(PlayerRef viewer, String channel, String key, Loc center, double radius, int points,
                             Rgb color, int durationTicks) {
    if (!renders(viewer)) {
      return false;
    }
    MarkPort marks = MarkPort.current();
    MarkStyle style = new MarkStyle(color, 0.8F, 2.0F, false, false);
    int count = Math.max(6, points);
    Loc previous = center.add(radius, 0D, 0D);
    for (int i = 1; i <= count; i++) {
      double angle = Math.PI * 2D * i / count;
      Loc next = center.add(Math.cos(angle) * radius, 0D, Math.sin(angle) * radius);
      marks.line(channel, key + "#" + i, viewer, previous, next, style, durationTicks);
      previous = next;
    }
    return true;
  }

  public static String key(BlockRef block) {
    return block.x() + "," + block.y() + "," + block.z();
  }
}
