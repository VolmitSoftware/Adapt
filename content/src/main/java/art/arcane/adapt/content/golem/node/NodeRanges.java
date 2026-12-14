package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayMode;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golem node work areas shown to their owner alone, drawn where they meet the world: a client with the mod draws the
 * area itself from an AREA mark; a vanilla client gets private display entities standing on the ground the area
 * covers. The area in focus gets its full outline: a perimeter line with a tick at every block, L brackets at the
 * corners, posts and roof edges, a highlight that runs round the perimeter, and while edited a band climbing the
 * walls; with the resource pack it also gets curtains of light rising from the line and the vertical edges. Other
 * areas show only a thin perimeter line and small corners.
 */
public final class NodeRanges {
  static final int GLIDE_TICKS = 3;
  static final double LIFT = 0.006D;
  static final double CURTAIN = 1.5D;
  static final double ARM = 0.45D;
  static final double TICK = 0.25D;
  static final int MAX_PIECES = 48;
  static final double VALANCE_FROM = 4D;
  static final int SWEEP_TICKS_PER_BLOCK = 2;
  static final int SWEEP_REST_TICKS = 60;
  static final int SCAN_TICKS = 80;
  private static final double LAYER = 0.0025D;
  private static final int LAYERS = 4;
  private static final double EDGE_DEPTH = 0.6D;
  private static final double LINE_DEPTH = 0.3D;
  private static final double EDGE_GLOW = 0.6D;
  private static final double CORNER_CARD = 0.6D;
  private static final double FAINT_CORNER_CARD = 0.45D;
  private static final double VALANCE = 0.75D;
  private static final double BAR_WIDTH = 0.07D;
  private static final double BAR_HEIGHT = 0.03D;
  private static final double FAINT_BAR_WIDTH = 0.045D;
  private static final double FAINT_BAR_HEIGHT = 0.02D;
  private static final double ARM_WIDTH = 0.14D;
  private static final double ARM_HEIGHT = 0.05D;
  private static final double FAINT_ARM = 0.3D;
  private static final double FAINT_ARM_WIDTH = 0.09D;
  private static final double FAINT_ARM_HEIGHT = 0.035D;
  private static final double TICK_WIDTH = 0.05D;
  private static final double TICK_HEIGHT = 0.035D;
  private static final double POST = 0.05D;
  private static final double SPARK = 0.2D;
  private static final double SCAN_BAR = 0.035D;
  private static final int HIDE_TICKS = 4;
  private static final float LINE_PIXELS = 2.5F;
  private static final float IDLE = 0.6F;
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Rgb ACCENT = Rgb.of(0x00AAAA);
  private static final Vec3 UP = new Vec3(0D, 1D, 0D);
  private static final Vec3 DOWN = new Vec3(0D, -1D, 0D);
  private static final double FLUID_TOP = 0.9D;

  /** How a part moves after it is placed. */
  enum Motion {
    NONE, SWEEP, SCAN
  }

  /**
   * One display of an area: a pack card ({@code look} at {@code fade}) or, when {@code look} is null, a block of the
   * channel's concrete, or its stained glass when {@code glass}.
   */
  record Part(PackLook look, int fade, boolean glass, Transform pose, Motion motion) {
    boolean sameKind(Part other) {
      return look == other.look && fade == other.fade && glass == other.glass && motion == other.motion;
    }
  }

  private final String channel;
  private final Map<String, Rig> rigs = new ConcurrentHashMap<>();

  public NodeRanges(String channel) {
    this.channel = Objects.requireNonNull(channel, "channel");
  }

  /**
   * Shows under {@code key} to {@code viewer} for {@code ticks} the area whose lowest corner lies {@code offset} from
   * the node's block {@code anchor} and which is {@code size} large, in the node's channel {@code dye} (null for
   * none), drawn in full when {@code focused} and as edited while its owner edits it. Replaces what that key showed.
   */
  public void show(PlayerRef viewer, String key, Loc anchor, Vec3 offset, Vec3 size, DyeColor dye, boolean edited,
                   boolean focused, int ticks) {
    Rgb color = color(dye);
    MarkStyle style = new MarkStyle(color, edited ? 1.0F : IDLE, LINE_PIXELS, true, false);
    String rigKey = viewer.uuid() + "|" + key;
    if (MarkPort.current().area(channel, key, viewer, anchor.add(offset.x(), offset.y(), offset.z()), size, style, ticks)) {
      Rig dropped = rigs.remove(rigKey);
      if (dropped != null) {
        dropped.close();
      }
      return;
    }
    boolean pack = PackLook.loaded(viewer);
    double layer = Math.floorMod(key.hashCode(), LAYERS) * LAYER;
    Rig rig = rigs.compute(rigKey, (String ignored, Rig current) -> {
      if (current != null && current.fits(anchor)) {
        return current;
      }
      if (current != null) {
        current.close();
      }
      return new Rig(anchor, layer);
    });
    rig.show(viewer, new Look(pack, focused, edited, dye, offset, size), ticks, () -> rigs.remove(rigKey, rig));
  }

  public void clear(UUID viewer, String key) {
    MarkPort.current().clearViewerKey(channel, key, viewer);
    Rig rig = rigs.remove(viewer + "|" + key);
    if (rig != null) {
      rig.close();
    }
  }

  public void clearViewer(UUID viewer) {
    MarkPort.current().clearViewer(channel, viewer);
    String prefix = viewer + "|";
    for (String key : List.copyOf(rigs.keySet())) {
      if (key.startsWith(prefix)) {
        clear(viewer, key.substring(prefix.length()));
      }
    }
  }

  public void clearAll() {
    MarkPort.current().clearChannel(channel);
    for (String key : List.copyOf(rigs.keySet())) {
      Rig rig = rigs.remove(key);
      if (rig != null) {
        rig.close();
      }
    }
  }

  /** The node's channel colour, or Golemancy's own for a node on no channel. */
  static Rgb color(DyeColor dye) {
    return dye == null ? ACCENT : dye.color();
  }

  /** The block a part is made of in the node's channel colour: concrete, or stained glass for the sweep's highlight. */
  static Id block(boolean glass, DyeColor dye) {
    return Id.minecraft((dye == null ? DyeColor.CYAN : dye).id() + (glass ? "_stained_glass" : "_concrete"));
  }

  /**
   * Every display of the area {@code offset} from the anchor and {@code size} large whose ground lies {@code floor}
   * above the anchor, posed from the anchor; see the class for what each tier and focus gets.
   */
  static List<Part> parts(boolean pack, boolean focused, boolean edited, Vec3 offset, Vec3 size, double floor) {
    Outline outline = new Outline(offset, size, floor);
    List<Part> parts = new ArrayList<>();
    if (!focused) {
      for (int side = 0; side < 4; side++) {
        if (pack) {
          parts.add(card(PackLook.RANGE_CURTAIN, 2, outline.flat(side, outline.span(side) / 2D, LINE_DEPTH, outline.floor + LIFT),
              outline.along(side), outline.inward(side), outline.span(side), LINE_DEPTH));
        } else {
          parts.add(block(outline.bar(side, outline.floor + LIFT, FAINT_BAR_WIDTH, FAINT_BAR_HEIGHT)));
        }
      }
      corners(parts, pack, outline, FAINT_CORNER_CARD, 1, FAINT_ARM, FAINT_ARM_WIDTH, FAINT_ARM_HEIGHT);
      return parts;
    }
    int stride = Math.max(1, (int) Math.ceil(outline.perimeter() / MAX_PIECES));
    if (pack) {
      for (int side = 0; side < 4; side++) {
        int count = outline.pieces(side, stride);
        double length = outline.span(side) / count;
        for (int piece = 0; piece < count; piece++) {
          parts.add(card(PackLook.RANGE_EDGE, 0, outline.flat(side, length * (piece + 0.5D), EDGE_DEPTH, outline.floor + LIFT * 2D),
              outline.along(side), outline.inward(side), length, EDGE_DEPTH));
        }
      }
      double curtain = Math.min(CURTAIN, outline.height());
      for (int side = 0; side < 4; side++) {
        parts.add(card(PackLook.RANGE_CURTAIN, 0, outline.point(side, outline.span(side) / 2D, 0D, outline.floor + curtain / 2D),
            outline.along(side), UP, outline.span(side), curtain));
      }
      for (int side = 0; side < 4; side++) {
        for (Vec3 away : new Vec3[]{outline.along(side), outline.inward(side)}) {
          Vec3 at = outline.corner(side).add(away.multiply(EDGE_GLOW / 2D)).withY(outline.floor + outline.height() / 2D);
          parts.add(card(PackLook.RANGE_CURTAIN, 1, at, UP, away, outline.height(), EDGE_GLOW));
        }
      }
      corners(parts, true, outline, CORNER_CARD, 0, ARM, ARM_WIDTH, ARM_HEIGHT);
      if (outline.height() > VALANCE_FROM) {
        for (int side = 0; side < 4; side++) {
          parts.add(card(PackLook.RANGE_CURTAIN, 1, outline.point(side, outline.span(side) / 2D, 0D, outline.top - VALANCE / 2D),
              outline.along(side), DOWN, outline.span(side), VALANCE));
        }
      }
    } else {
      for (int side = 0; side < 4; side++) {
        parts.add(block(outline.bar(side, outline.floor + LIFT, BAR_WIDTH, BAR_HEIGHT)));
      }
      corners(parts, false, outline, CORNER_CARD, 0, ARM, ARM_WIDTH, ARM_HEIGHT);
      for (int side = 0; side < 4; side++) {
        int count = outline.pieces(side, stride);
        double length = outline.span(side) / count;
        for (int piece = 1; piece < count; piece++) {
          parts.add(block(outline.strip(outline.point(side, length * piece, 0D, outline.floor + LIFT), outline.inward(side), TICK,
              TICK_WIDTH, TICK_HEIGHT, 0D)));
        }
      }
    }
    for (int side = 0; side < 4; side++) {
      Vec3 corner = outline.corner(side);
      parts.add(block(cube(corner.x() - POST / 2D, outline.floor, corner.z() - POST / 2D, POST, outline.height(), POST)));
    }
    for (int side = 0; side < 4; side++) {
      parts.add(block(outline.bar(side, outline.top - POST / 2D, POST, POST)));
    }
    parts.add(new Part(null, 0, true, spark(outline, 0D), Motion.SWEEP));
    if (edited) {
      for (int side = 0; side < 4; side++) {
        parts.add(new Part(null, 0, false, scanBar(outline, side, outline.floor), Motion.SCAN));
      }
    }
    return parts;
  }

  private static void corners(List<Part> parts, boolean pack, Outline outline, double card, int fade, double arm, double width,
                              double height) {
    for (int side = 0; side < 4; side++) {
      Vec3 corner = outline.corner(side);
      Vec3 along = outline.along(side);
      Vec3 inward = outline.inward(side);
      if (pack) {
        Vec3 at = corner.add(along.add(inward).multiply(card / 2D)).withY(outline.floor + LIFT * 3D);
        parts.add(card(PackLook.RANGE_CORNER, fade, at, along, inward, card, card));
      } else {
        Vec3 ground = corner.withY(outline.floor + LIFT);
        parts.add(block(outline.strip(ground, along, arm, width, height, width / 2D)));
        parts.add(block(outline.strip(ground, inward, arm, width, height, width / 2D)));
      }
    }
  }

  /** The sweep's highlight {@code distance} round the perimeter from the lowest corner, standing on the ground. */
  static Transform spark(Outline outline, double distance) {
    Vec3 at = outline.round(distance);
    return cube(at.x() - SPARK / 2D, outline.floor + LIFT, at.z() - SPARK / 2D, SPARK, SPARK, SPARK);
  }

  private static Transform scanBar(Outline outline, int side, double y) {
    return outline.bar(side, y, SCAN_BAR, SCAN_BAR);
  }

  private static Part block(Transform pose) {
    return new Part(null, 0, false, pose, Motion.NONE);
  }

  /** A pack card centred on {@code at}, its own x along {@code x} and its own y along {@code y}, {@code width} by {@code height}. */
  private static Part card(PackLook look, int fade, Vec3 at, Vec3 x, Vec3 y, double width, double height) {
    return new Part(look, fade, false, new Transform(at, basis(x, y), new Vec3(width, height, 1D), Quat.IDENTITY), Motion.NONE);
  }

  static Transform cube(double x, double y, double z, double sizeX, double sizeY, double sizeZ) {
    return new Transform(new Vec3(x, y, z), Quat.IDENTITY, new Vec3(sizeX, sizeY, sizeZ), Quat.IDENTITY);
  }

  /** The rotation taking the unit x and y axes to the perpendicular unit vectors {@code x} and {@code y}. */
  static Quat basis(Vec3 x, Vec3 y) {
    Vec3 z = x.cross(y);
    double m00 = x.x();
    double m11 = y.y();
    double m22 = z.z();
    double trace = m00 + m11 + m22;
    double qw;
    double qx;
    double qy;
    double qz;
    if (trace > 0D) {
      double s = Math.sqrt(trace + 1D) * 2D;
      qw = s / 4D;
      qx = (y.z() - z.y()) / s;
      qy = (z.x() - x.z()) / s;
      qz = (x.y() - y.x()) / s;
    } else if (m00 > m11 && m00 > m22) {
      double s = Math.sqrt(1D + m00 - m11 - m22) * 2D;
      qw = (y.z() - z.y()) / s;
      qx = s / 4D;
      qy = (y.x() + x.y()) / s;
      qz = (z.x() + x.z()) / s;
    } else if (m11 > m22) {
      double s = Math.sqrt(1D + m11 - m00 - m22) * 2D;
      qw = (z.x() - x.z()) / s;
      qx = (y.x() + x.y()) / s;
      qy = s / 4D;
      qz = (z.y() + y.z()) / s;
    } else {
      double s = Math.sqrt(1D + m22 - m00 - m11) * 2D;
      qw = (x.y() - y.x()) / s;
      qx = (z.x() + x.z()) / s;
      qy = (z.y() + y.z()) / s;
      qz = s / 4D;
    }
    return new Quat((float) qx, (float) qy, (float) qz, (float) qw);
  }

  /**
   * The ground the area stands on, above the anchor: the most common top of the highest solid block or fluid in the
   * area's perimeter columns, or its floor where none can be read.
   */
  static double floor(Loc anchor, Vec3 offset, Vec3 size) {
    WorldRef world = anchor.world();
    int baseX = anchor.blockX();
    int baseY = anchor.blockPos().y();
    int baseZ = anchor.blockPos().z();
    int minX = baseX + (int) Math.floor(offset.x());
    int minZ = baseZ + (int) Math.floor(offset.z());
    int maxX = minX + (int) Math.ceil(size.x()) - 1;
    int maxZ = minZ + (int) Math.ceil(size.z()) - 1;
    int bottom = baseY + (int) Math.floor(offset.y());
    int top = bottom + (int) Math.ceil(size.y()) - 1;
    Map<Double, Integer> counts = new HashMap<>();
    AdaptScheduler scheduler = AdaptApi.scheduler();
    for (int x = minX; x <= maxX; x++) {
      for (int z = minZ; z <= maxZ; z++) {
        if ((x != minX && x != maxX && z != minZ && z != maxZ) || !world.isChunkLoaded(x >> 4, z >> 4)
            || !scheduler.owns(new Loc(world, x, bottom, z))) {
          continue;
        }
        for (int y = top; y >= bottom; y--) {
          BlockRef block = world.blockAt(x, y, z);
          if (block == null) {
            break;
          }
          if (block.isSolid() || block.isLiquid()) {
            counts.merge(y + (block.isSolid() ? 1D : FLUID_TOP), 1, Integer::sum);
            break;
          }
        }
      }
    }
    double best = Double.NaN;
    int bestCount = 0;
    for (Map.Entry<Double, Integer> entry : counts.entrySet()) {
      if (entry.getKey() >= top + 1D) {
        continue;
      }
      if (entry.getValue() > bestCount || (entry.getValue() == bestCount && entry.getKey() < best)) {
        best = entry.getKey();
        bestCount = entry.getValue();
      }
    }
    return Double.isNaN(best) ? offset.y() : best - baseY;
  }

  /** The box of an area as its sides, numbered from its lowest corner round +x, +z, -x and -z, from the anchor. */
  static final class Outline {
    private final double minX;
    private final double minZ;
    private final double maxX;
    private final double maxZ;
    final double floor;
    final double top;

    Outline(Vec3 offset, Vec3 size, double ground) {
      minX = offset.x();
      minZ = offset.z();
      maxX = offset.x() + size.x();
      maxZ = offset.z() + size.z();
      top = offset.y() + size.y();
      floor = ground < top && ground >= offset.y() ? ground : offset.y();
    }

    double height() {
      return top - floor;
    }

    double span(int side) {
      return (side & 1) == 0 ? maxX - minX : maxZ - minZ;
    }

    double perimeter() {
      return 2D * (maxX - minX + maxZ - minZ);
    }

    int pieces(int side, int stride) {
      return Math.max(1, (int) Math.round(span(side) / stride));
    }

    Vec3 corner(int side) {
      return switch (side) {
        case 0 -> new Vec3(minX, 0D, minZ);
        case 1 -> new Vec3(maxX, 0D, minZ);
        case 2 -> new Vec3(maxX, 0D, maxZ);
        default -> new Vec3(minX, 0D, maxZ);
      };
    }

    Vec3 along(int side) {
      return switch (side) {
        case 0 -> new Vec3(1D, 0D, 0D);
        case 1 -> new Vec3(0D, 0D, 1D);
        case 2 -> new Vec3(-1D, 0D, 0D);
        default -> new Vec3(0D, 0D, -1D);
      };
    }

    Vec3 inward(int side) {
      Vec3 along = along(side);
      return new Vec3(-along.z(), 0D, along.x());
    }

    /** The point {@code distance} along side {@code side} and {@code in} into the area, at height {@code y}. */
    Vec3 point(int side, double distance, double in, double y) {
      return corner(side).add(along(side).multiply(distance)).add(inward(side).multiply(in)).withY(y);
    }

    /** The centre of a card lying on side {@code side}, {@code depth} deep into the area, centred {@code distance} along it. */
    Vec3 flat(int side, double distance, double depth, double y) {
      return point(side, distance, depth / 2D, y);
    }

    /** The point {@code distance} round the perimeter from the lowest corner, wrapping, on the ground. */
    Vec3 round(double distance) {
      double left = ((distance % perimeter()) + perimeter()) % perimeter();
      for (int side = 0; side < 4; side++) {
        if (left <= span(side)) {
          return point(side, left, 0D, floor);
        }
        left -= span(side);
      }
      return corner(0).withY(floor);
    }

    /** A bar along all of side {@code side} at height {@code y}, centred on the side's line and overlapping its corners. */
    Transform bar(int side, double y, double width, double height) {
      return strip(corner(side).withY(y), along(side), span(side) + width / 2D, width, height, width / 2D);
    }

    /**
     * A flat box from {@code from} along the horizontal axis {@code direction} for {@code length}, starting
     * {@code back} behind it, {@code width} wide across and {@code height} tall.
     */
    Transform strip(Vec3 from, Vec3 direction, double length, double width, double height, double back) {
      Vec3 start = from.subtract(direction.multiply(back));
      Vec3 end = from.add(direction.multiply(length));
      double lowX = direction.x() == 0D ? from.x() - width / 2D : Math.min(start.x(), end.x());
      double highX = direction.x() == 0D ? from.x() + width / 2D : Math.max(start.x(), end.x());
      double lowZ = direction.z() == 0D ? from.z() - width / 2D : Math.min(start.z(), end.z());
      double highZ = direction.z() == 0D ? from.z() + width / 2D : Math.max(start.z(), end.z());
      return cube(lowX, from.y(), lowZ, highX - lowX, height, highZ - lowZ);
    }
  }

  /** What one area should look like. */
  private record Look(boolean pack, boolean focused, boolean edited, DyeColor dye, Vec3 offset, Vec3 size) {
  }

  /** The displays of one area, all standing on its anchor and changed only on the anchor's region. */
  private static final class Rig {
    private final Loc anchor;
    private final double layer;
    private final List<DisplayRef> displays = new ArrayList<>();
    private List<Part> parts = List.of();
    private Look look;
    private double floor;
    private long generation;
    private long motion;
    private volatile boolean closed;

    private Rig(Loc anchor, double layer) {
      this.anchor = anchor;
      this.layer = layer;
    }

    private boolean fits(Loc other) {
      return !closed && anchor.sameWorld(other) && anchor.blockPos().equals(other.blockPos());
    }

    private void show(PlayerRef viewer, Look wanted, int ticks, Runnable expired) {
      AdaptScheduler scheduler = AdaptApi.scheduler();
      Runnable apply = () -> {
        if (closed) {
          return;
        }
        long stamp = ++generation;
        double ground = NodeRanges.floor(anchor, wanted.offset(), wanted.size()) + layer;
        if (!wanted.equals(look) || ground != floor) {
          List<Part> next = parts(wanted.pack(), wanted.focused(), wanted.edited(), wanted.offset(), wanted.size(), ground);
          boolean restyled = look == null || look.dye() != wanted.dye() || !sameKinds(next) || displays.size() != parts.size();
          look = wanted;
          floor = ground;
          parts = next;
          if (restyled) {
            removeDisplays();
            spawn(viewer);
          } else {
            repose();
          }
          animate(++motion);
        }
        scheduler.runAt(anchor, () -> {
          if (!closed && generation == stamp) {
            expired.run();
            close();
          }
        }, Math.max(1, ticks));
      };
      if (scheduler.owns(anchor)) {
        apply.run();
      } else {
        scheduler.runAt(anchor, apply);
      }
    }

    private boolean sameKinds(List<Part> next) {
      if (next.size() != parts.size()) {
        return false;
      }
      for (int index = 0; index < next.size(); index++) {
        if (!next.get(index).sameKind(parts.get(index))) {
          return false;
        }
      }
      return true;
    }

    private void spawn(PlayerRef viewer) {
      List<DisplayRef> spawned = new ArrayList<>();
      Rgb color = color(look.dye());
      BlockStateRef concrete = AdaptApi.platform().host().items().blockState(block(false, look.dye()));
      BlockStateRef glass = AdaptApi.platform().host().items().blockState(block(true, look.dye()));
      for (Part part : parts) {
        DisplayRef display = null;
        if (part.look() != null) {
          ItemRef card = part.look().item(color, part.fade());
          display = anchor.world().spawnItemDisplay(anchor, card, (ItemDisplayRef made) -> {
            prepare(made, part.pose());
            made.setItem(card);
            made.setDisplayMode(ItemDisplayMode.FIXED);
          });
        } else {
          BlockStateRef state = part.glass() ? glass : concrete;
          if (state != null) {
            display = anchor.world().spawnBlockDisplay(anchor, state, (BlockDisplayRef made) -> {
              prepare(made, part.pose());
              made.setBlock(state);
            });
          }
        }
        if (display != null) {
          spawned.add(display);
        }
      }
      displays.addAll(spawned);
      AdaptApi.scheduler().runEntity(viewer, () -> {
        for (DisplayRef display : spawned) {
          if (!closed && display.isValid()) {
            AdaptApi.platform().viewers().showEntity(viewer, display);
          }
        }
      });
    }

    private void prepare(DisplayRef display, Transform pose) {
      display.setVisibleByDefault(false);
      display.setPersistent(false);
      display.setGravity(false);
      display.setInvulnerable(true);
      display.setSilent(true);
      Integrations.excludeFromStacking(display);
      display.setShadowRadius(0F);
      display.setBrightness(LIT);
      display.setInterpolationDuration(0);
      display.setTransform(pose);
    }

    private void repose() {
      for (int index = 0; index < displays.size() && index < parts.size(); index++) {
        move(displays.get(index), parts.get(index).pose(), GLIDE_TICKS);
      }
    }

    /** Starts the sweep and the edit band over again, dropping any lap from before the last change. */
    private void animate(long stamp) {
      List<DisplayRef> sweep = moving(Motion.SWEEP);
      if (!sweep.isEmpty()) {
        sweepLap(stamp, sweep.getFirst());
      }
      List<DisplayRef> scan = moving(Motion.SCAN);
      if (!scan.isEmpty()) {
        scanLap(stamp, scan);
      }
    }

    private List<DisplayRef> moving(Motion kind) {
      List<DisplayRef> found = new ArrayList<>();
      for (int index = 0; index < displays.size() && index < parts.size(); index++) {
        if (parts.get(index).motion() == kind) {
          found.add(displays.get(index));
        }
      }
      return found;
    }

    private void sweepLap(long stamp, DisplayRef spark) {
      Outline outline = new Outline(look.offset(), look.size(), floor);
      move(spark, spark(outline, 0D), 0);
      int at = 1;
      double travelled = 0D;
      for (int side = 0; side < 4; side++) {
        travelled += outline.span(side);
        Transform pose = spark(outline, travelled == outline.perimeter() ? outline.perimeter() - 1.0E-6D : travelled);
        int duration = Math.max(1, (int) Math.round(outline.span(side) * SWEEP_TICKS_PER_BLOCK));
        later(stamp, at, () -> move(spark, pose, duration));
        at += duration;
      }
      Transform last = spark(outline, outline.perimeter() - 1.0E-6D);
      Transform hidden = new Transform(last.translation().add(SPARK / 2D, SPARK / 2D, SPARK / 2D), Quat.IDENTITY, new Vec3(0D, 0D, 0D),
          Quat.IDENTITY);
      later(stamp, at, () -> move(spark, hidden, HIDE_TICKS));
      later(stamp, at + HIDE_TICKS + SWEEP_REST_TICKS, () -> sweepLap(stamp, spark));
    }

    private void scanLap(long stamp, List<DisplayRef> bars) {
      Outline outline = new Outline(look.offset(), look.size(), floor);
      for (int side = 0; side < bars.size(); side++) {
        move(bars.get(side), scanBar(outline, side, outline.floor), 0);
      }
      later(stamp, 1, () -> {
        for (int side = 0; side < bars.size(); side++) {
          move(bars.get(side), scanBar(outline, side, outline.top - SCAN_BAR), SCAN_TICKS);
        }
      });
      later(stamp, 1 + SCAN_TICKS, () -> scanLap(stamp, bars));
    }

    private void later(long stamp, int delay, Runnable task) {
      AdaptApi.scheduler().runAt(anchor, () -> {
        if (!closed && motion == stamp) {
          task.run();
        }
      }, Math.max(1, delay));
    }

    private static void move(DisplayRef display, Transform pose, int duration) {
      if (display.isValid()) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(duration);
        display.setTransform(pose);
      }
    }

    private void close() {
      if (closed) {
        return;
      }
      closed = true;
      AdaptScheduler scheduler = AdaptApi.scheduler();
      if (scheduler.owns(anchor)) {
        removeDisplays();
      } else if (!scheduler.runAt(anchor, this::removeDisplays)) {
        displays.clear();
      }
    }

    private void removeDisplays() {
      for (DisplayRef display : displays) {
        if (display.isValid()) {
          display.remove();
        }
      }
      displays.clear();
    }
  }
}
