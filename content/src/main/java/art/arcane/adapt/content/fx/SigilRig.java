package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Short flourishes of display entities for players whose client does not draw an effect's cue: rings, domes, beams,
 * rods and coils that grow out of nothing, move and thin away. Call them from a cue's fallback.
 */
public final class SigilRig {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final double REACH = 48D;
  private static final double GONE = 0.02D;
  private static final Vec3 CENTRED = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 NEAR_END = new Vec3(0D, 0.5D, 0.5D);
  private static final Vec3 FOOT = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 GROUND = new Vec3(0D, 0.06D, 0D);
  private static final Map<Id, Rgb> TINTS = tints();

  private SigilRig() {
  }

  /**
   * A level ring of {@code count} thin slabs of {@code block} round {@code at} that opens at radius {@code from} and
   * runs to {@code to} over {@code ticks}, thinning away as it arrives.
   */
  public static void ring(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, Id block, int count,
                          double from, double to, int ticks) {
    ring(owner, at, kind, cause, block, count, from, to, ticks, false);
  }

  /** As {@link #ring}, with each slab laid as a spoke: the hour marks of a clock face. */
  public static void marks(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, Id block, int count,
                           double from, double to, int ticks) {
    ring(owner, at, kind, cause, block, count, from, to, ticks, true);
  }

  private static void ring(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, Id block, int count,
                           double from, double to, int ticks, boolean spokes) {
    DisplayRig rig = route(owner, at, kind, cause, ticks, block, (PackScene scene, Rgb tint) -> {
      PackLook look = spokes ? PackLook.TIME_DIAL : ringLook(block);
      double start = Math.max(0.2D, from);
      int part = scene.part(look, tint, GROUND, new Vec3(start, 1D, start), Quat.IDENTITY, 0D);
      scene.show();
      scene.later(2, () -> {
        scene.move(part, GROUND, new Vec3(to, 1D, to), ticks);
        scene.end(ticks, 1D);
      });
    });
    if (rig == null) {
      return;
    }
    int slabs = Math.max(3, Math.min(24, count));
    List<DisplayRef> parts = new ArrayList<>(slabs);
    for (int index = 0; index < slabs; index++) {
      DisplayRef part = rig.block(block, slab(index, slabs, from, GONE, spokes), LIT);
      if (part != null) {
        parts.add(part);
      }
    }
    int open = Math.max(2, ticks / 3);
    int close = Math.max(2, ticks - open);
    double middle = from + ((to - from) * 0.4D);
    rig.reveal();
    rig.later(2, () -> poseAll(rig, parts, (Integer index) -> slab(index, slabs, middle, 1D, spokes), open));
    rig.later(2 + open, () -> poseAll(rig, parts, (Integer index) -> slab(index, slabs, to, GONE, spokes), close));
    rig.later(3 + open + close, rig::close);
  }

  /**
   * A faceted dome of {@code panel} round {@code at}: with {@code closing} it starts at {@code radius} and draws in to
   * the centre over {@code ticks}, else it swells out to {@code radius} and then draws back in.
   */
  public static void dome(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, Id panel,
                          double radius, int ticks, boolean closing) {
    int swell = closing ? 1 : Math.max(2, ticks / 3);
    DisplayRig rig = route(owner, at, kind, cause, ticks, panel, (PackScene scene, Rgb tint) -> {
      PackLook veil = PackLook.sized(PackLook.VEIL_SMALL, PackLook.VEIL, PackLook.VEIL_LARGE, radius);
      scene.part(veil, tint, Vec3.ZERO, new Vec3(radius, radius, radius), Quat.IDENTITY, Math.toRadians(20D));
      scene.start(swell, 10);
      scene.later(2 + swell, () -> scene.end(Math.max(2, ticks - swell), 0.05D));
    }, closing ? 1D : 0.05D);
    if (rig == null) {
      return;
    }
    ShellRig dome = new ShellRig(rig, radius, closing ? 1D : 0.05D);
    int turn = dome.group(Vec3.UP, Math.toRadians(6D));
    dome.facets(panel, 0.05D, turn, LIT, null, null);
    int grow = closing ? 1 : Math.max(2, ticks / 3);
    dome.start(grow, 4);
    rig.later(2 + grow, () -> dome.collapse(Math.max(2, ticks - grow)));
  }

  /** A bar of {@code block} from {@code from} to {@code to}, {@code thickness} wide, that thins away over {@code ticks}. */
  public static void beam(ContentComponent owner, Loc from, Loc to, FxKind kind, @Nullable PlayerRef cause, Id block,
                          double thickness, int ticks) {
    if (from == null || to == null || !from.sameWorld(to)) {
      return;
    }
    Vec3 span = new Vec3(to.x() - from.x(), to.y() - from.y(), to.z() - from.z());
    double length = span.length();
    if (length < 0.2D) {
      return;
    }
    Vec3 x = span.normalize();
    Vec3 level = new Vec3(-x.z(), 0D, x.x());
    Vec3 z = level.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : level.normalize();
    Quat aim = DisplayRig.basis(x, z.cross(x), z);
    DisplayRig rig = route(owner, from, kind, cause, ticks, block, (PackScene scene, Rgb tint) -> {
      double width = Math.max(1D, thickness * 10D);
      Quat along = DisplayRig.basis(z, x, z.cross(x));
      int part = scene.part(PackLook.BEAM, tint, span.multiply(0.5D), new Vec3(GONE, length, GONE), along, 0D);
      scene.show();
      scene.later(2, () -> {
        scene.move(part, span.multiply(0.5D), new Vec3(width, length, width), 2);
        scene.later(2, () -> scene.end(Math.max(2, ticks - 2), 1D));
      });
    });
    if (rig == null) {
      return;
    }
    DisplayRef bar = rig.block(block, DisplayRig.pinned(Vec3.ZERO, aim, new Vec3(length, GONE, GONE), NEAR_END), LIT);
    if (bar == null) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(2, () -> rig.pose(bar, DisplayRig.pinned(Vec3.ZERO, aim, new Vec3(length, thickness, thickness), NEAR_END), 2));
    rig.later(4, () -> rig.pose(bar, DisplayRig.pinned(Vec3.ZERO, aim, new Vec3(length, GONE, GONE), NEAR_END),
        Math.max(2, ticks - 2)));
    rig.later(5 + Math.max(2, ticks - 2), rig::close);
  }

  /** A rod of {@code block} standing on {@code at} that shoots up to {@code height} and thins away over {@code ticks}. */
  public static void rod(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, Id block, double height,
                         double width, int ticks) {
    int climb = Math.max(2, ticks / 3);
    DisplayRig rig = route(owner, at, kind, cause, ticks, block, (PackScene scene, Rgb tint) -> {
      double reach = Math.max(0.3D, width * 0.6D);
      int part = scene.part(PackLook.LIGHT_RISE, tint, new Vec3(0D, 0.05D, 0D), new Vec3(reach, 0.1D, reach), Quat.IDENTITY, 0D);
      scene.show();
      scene.later(2, () -> scene.move(part, new Vec3(0D, height / 2D, 0D), new Vec3(reach, height, reach), climb));
      scene.later(2 + climb, () -> scene.end(Math.max(2, ticks - climb), 1D));
    });
    if (rig == null) {
      return;
    }
    DisplayRef rod = rig.block(block, DisplayRig.pinned(Vec3.ZERO, Quat.IDENTITY, new Vec3(width, GONE, width), FOOT), LIT);
    if (rod == null) {
      rig.close();
      return;
    }
    int rise = Math.max(2, ticks / 3);
    int fade = Math.max(2, ticks - rise);
    rig.reveal();
    rig.later(2, () -> rig.pose(rod, DisplayRig.pinned(Vec3.ZERO, Quat.IDENTITY, new Vec3(width, height, width), FOOT), rise));
    rig.later(2 + rise, () -> rig.pose(rod, DisplayRig.pinned(new Vec3(0D, height * 0.5D, 0D), Quat.IDENTITY,
        new Vec3(GONE, height * 0.6D, GONE), FOOT), fade));
    rig.later(3 + rise + fade, rig::close);
  }

  /**
   * {@code count} copies of {@code item} that wind up round {@code at} from the ground to {@code height} at
   * {@code radius} over {@code ticks}, turning as they climb.
   */
  public static void coil(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, Id item, int count,
                          double radius, double height, int ticks) {
    ItemRef shown = AdaptApi.platform().host().items().create(item, 1);
    DisplayRig rig = shown == null || shown.isEmpty() ? null : open(owner, at, kind, cause, ticks);
    if (rig == null) {
      return;
    }
    int items = Math.max(2, Math.min(12, count));
    List<DisplayRef> parts = new ArrayList<>(items);
    for (int index = 0; index < items; index++) {
      DisplayRef part = rig.item(shown, wound(index, items, radius, 0D, 0D, GONE), Billboard.CENTER, LIT);
      if (part != null) {
        parts.add(part);
      }
    }
    int steps = Math.max(2, ticks / 2);
    rig.reveal();
    for (int step = 1; step <= steps; step++) {
      double progress = (double) step / steps;
      double size = step == steps ? GONE : 0.3D;
      rig.later(step * 2, () -> poseAll(rig, parts,
          (Integer index) -> wound(index, items, radius, height * progress, progress * Math.PI, size), 2));
    }
    rig.later((steps * 2) + 3, rig::close);
  }

  private static @Nullable DisplayRig route(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause,
                                            int ticks, Id block, BiConsumer<PackScene, Rgb> packed) {
    return route(owner, at, kind, cause, ticks, block, packed, 1D);
  }

  /**
   * Opens the block rig at {@code at}, and for pack viewers near it draws {@code packed} in the colour of
   * {@code block} on a scene starting at {@code startSize}; null when no block rig is wanted. A block with no
   * colour here keeps the block rig for everyone.
   */
  private static @Nullable DisplayRig route(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause,
                                            int ticks, Id block, BiConsumer<PackScene, Rgb> packed, double startSize) {
    Rgb tint = at == null ? null : TINTS.get(block);
    if (tint == null) {
      return open(owner, at, kind, cause, ticks);
    }
    DisplayRig rig = DisplayRig.open(owner, at, REACH, ticks + 20, kind, cause, PackLook::plainViewer);
    if (rig == null) {
      return null;
    }
    if (PackScene.viewerNear(at, REACH)) {
      PackScene scene = PackScene.open(owner, at, REACH, ticks + 20, kind, cause, startSize);
      if (scene != null) {
        packed.accept(scene, tint);
      }
    }
    if (!PackScene.plainViewerNear(at, REACH)) {
      rig.close();
      return null;
    }
    return rig;
  }

  /** The ring a block's flourish becomes: dust for loose ground, a ripple for glass, a hard rim for crystal. */
  private static PackLook ringLook(Id block) {
    String name = block.path();
    if (name.endsWith("_glass")) {
      return PackLook.WAVE_RING;
    }
    return name.contains("sand") || name.contains("dirt") ? PackLook.SHOCK_RING : PackLook.EDGE_RING;
  }

  private static Map<Id, Rgb> tints() {
    Map<Id, Rgb> tints = new HashMap<>();
    tints.put(Id.minecraft("sand"), Rgb.of(0xE9DCA6));
    tints.put(Id.minecraft("coarse_dirt"), Rgb.of(0x9A7350));
    tints.put(Id.minecraft("smooth_stone"), Rgb.of(0xB4B4B4));
    tints.put(Id.minecraft("gold_block"), Rgb.of(0xF6D04D));
    tints.put(Id.minecraft("lightning_rod"), Rgb.of(0xF2B36B));
    tints.put(Id.minecraft("amethyst_block"), Rgb.of(0xB58CF2));
    tints.put(Id.minecraft("crying_obsidian"), Rgb.of(0x8A3FE0));
    tints.put(Id.minecraft("yellow_stained_glass"), Rgb.of(0xF0D060));
    tints.put(Id.minecraft("orange_stained_glass"), Rgb.of(0xF09A3C));
    tints.put(Id.minecraft("light_blue_stained_glass"), Rgb.of(0x7CC4F2));
    tints.put(Id.minecraft("purple_stained_glass"), Rgb.of(0x9A55E8));
    tints.put(Id.minecraft("magenta_stained_glass"), Rgb.of(0xD860D8));
    tints.put(Id.minecraft("red_stained_glass"), Rgb.of(0xD23A3A));
    return Map.copyOf(tints);
  }

  private static @Nullable DisplayRig open(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause,
                                           int ticks) {
    return at == null ? null : DisplayRig.open(owner, at, REACH, ticks + 20, kind, cause, DisplayRig::fallbackViewer);
  }

  private static void poseAll(DisplayRig rig, List<DisplayRef> parts, Function<Integer, Transform> pose,
                              int ticks) {
    for (int index = 0; index < parts.size(); index++) {
      rig.pose(parts.get(index), pose.apply(index), ticks);
    }
  }

  private static Transform slab(int index, int count, double radius, double size, boolean spoke) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    double reach = Math.max(0.05D, radius);
    if (spoke) {
      Vec3 scale = new Vec3(Math.max(0.16D, reach * 0.22D) * size, 0.05D, 0.09D * Math.max(0.3D, size));
      return DisplayRig.pinned(out.multiply(reach).add(0D, 0.06D, 0D), DisplayRig.basis(out, Vec3.UP, along), scale, CENTRED);
    }
    double arc = ((Math.PI * 2D * reach) / count) * 0.74D;
    Vec3 scale = new Vec3(0.2D * Math.max(0.2D, size), 0.06D, arc * size);
    return DisplayRig.pinned(out.multiply(reach).add(0D, 0.06D, 0D), DisplayRig.basis(out, Vec3.UP, along), scale, CENTRED);
  }

  private static Transform wound(int index, int count, double radius, double height, double turn, double size) {
    double share = (double) index / count;
    double angle = (Math.PI * 2D * share) + turn;
    Vec3 at = new Vec3(Math.cos(angle) * radius, 0.2D + (height * (0.35D + (0.65D * share))), Math.sin(angle) * radius);
    return new Transform(at, Quat.IDENTITY, new Vec3(size, size, size), Quat.IDENTITY);
  }
}
