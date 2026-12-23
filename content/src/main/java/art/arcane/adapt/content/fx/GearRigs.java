package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.platform.entity.EntityRef;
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
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Display-entity shapes for the axes, blocking, brewing, swords and ranged effects: shock rings, crowns, streaks,
 * crescents, halos, orbits, chains, clocks and shields, each posed over a few ticks and gone after.
 */
public final class GearRigs {
  /** Every nearby player, for effects that have no cue of their own. */
  public static final Predicate<PlayerRef> EVERYONE = (PlayerRef viewer) -> true;
  /** Players whose client does not draw the effect's cue. */
  public static final Predicate<PlayerRef> FALLBACK = DisplayRig::fallbackViewer;
  private static final Brightness LIT = new Brightness(15, 15);
  public static final Id STEEL = Id.minecraft("white_stained_glass");
  public static final Id DUST = Id.minecraft("smooth_stone");
  public static final Id CLOUD = Id.minecraft("white_concrete_powder");
  public static final Id FIRE = Id.minecraft("fire");
  public static final Id SOUL_FIRE = Id.minecraft("soul_fire");
  public static final Id WATER = Id.minecraft("light_blue_stained_glass");
  public static final Id ROD = Id.minecraft("end_rod");
  public static final Id IRON = Id.minecraft("iron_block");
  public static final Id VOID = Id.minecraft("purple_stained_glass");
  public static final Id WITCH = Id.minecraft("magenta_stained_glass");
  public static final Id LEAVES = Id.minecraft("oak_leaves");
  public static final Id WARD = Id.minecraft("light_blue_stained_glass");
  public static final Id SHIELD = Id.minecraft("shield");
  private static final double REACH = 48D;
  private static final double WARD_SPREAD = 36D;
  private static final double WARD_AHEAD = 0.95D;
  private static final double WARD_FOOT = 0.2D;
  private static final double WARD_WIDE = 0.56D;
  private static final double WARD_TALL = 0.95D;
  private static final double WARD_THICK = 0.05D;
  private static final double WARD_RIM = 0.06D;
  private static final Vec3 UP = new Vec3(0D, 1D, 0D);
  private static final Vec3 FOOT = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 MIDDLE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final String[] DYES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime",
      "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"};
  private static final int[] DYE_RGB = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D,
      0x80C71F, 0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};

  private GearRigs() {
  }

  /**
   * Who a display is for: {@link #FALLBACK} when clients with the mod already draw the look themselves, {@link #EVERYONE}
   * when nothing does. On a mod server they always do.
   */
  public static Predicate<PlayerRef> audience(boolean drawn) {
    return drawn || Declarations.registered() ? FALLBACK : EVERYONE;
  }

  /** The stained glass nearest {@code color}. */
  public static Id glass(Rgb color) {
    return Id.minecraft(dye(color) + "_stained_glass");
  }

  /** The concrete nearest {@code color}. */
  public static Id concrete(Rgb color) {
    return Id.minecraft(dye(color) + "_concrete");
  }

  /** The solid block under {@code at}, else {@code fallback}. */
  public static Id ground(Loc at, Id fallback) {
    Loc top = floor(at);
    if (top == null) {
      return fallback;
    }
    try {
      BlockRef below = at.world().blockAt(top.blockX(), (int) Math.floor(top.y() - 0.5D), top.blockZ());
      if (below != null && below.isSolid() && AdaptApi.platform().host().items().blockState(below.type()) != null) {
        return below.type();
      }
    } catch (RuntimeException ignored) {
      return fallback;
    }
    return fallback;
  }

  /** Slabs of {@code block} heaving up round {@code at} that run out from {@code from} to {@code to} and sink flat. */
  public static void shock(ContentComponent owner, Loc at, double from, double to, Id block, int ticks, FxKind kind,
                           @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Loc base = settle(at);
    RigTimeline motion = motion(owner, base, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    int count = Math.max(8, Math.min(28, (int) Math.round(Math.PI * 2D * to / 0.8D)));
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      double relief = SurfaceProfile.EARTH.height(index);
      block(motion, block, (double share) -> {
        double radius = from + ((to - from) * Ease.OUT_QUAD.apply(share));
        double height = 0.5D * relief * Math.sin(Math.PI * Math.min(1D, share * 1.15D));
        return ringPose(angle, radius, count, height, 0.16D, UP);
      }, null);
    }
    motion.start();
  }

  /** Parts of {@code block} standing round {@code at}, widening from {@code from} to {@code to}, rising then sinking. */
  public static void crown(ContentComponent owner, Loc at, double from, double to, double height, Id block, int ticks,
                           FxKind kind, @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Loc base = settle(at);
    RigTimeline motion = motion(owner, base, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    int count = Math.max(6, Math.min(24, (int) Math.round(Math.PI * 2D * to / 0.7D)));
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      double relief = SurfaceProfile.FLAME.height(index);
      block(motion, block, (double share) -> {
        double radius = from + ((to - from) * Ease.OUT_QUAD.apply(share));
        double tall = height * relief * Math.sin(Math.PI * Math.min(1D, share * 1.1D));
        double arc = (Math.PI * 2D * radius) / count;
        Vec3 outward = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
        Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
        return DisplayRig.pinned(outward.multiply(radius), DisplayRig.basis(along, UP, along.cross(UP)),
            new Vec3(Math.max(0.05D, arc * (1 - SurfaceProfile.FLAME.gap())), Math.max(0.01D, tall), Math.max(0.05D, arc * 0.6D)), FOOT);
      }, LIT);
    }
    motion.start();
  }

  /**
   * A standing ring of {@code block} round {@code at}, {@code height} tall, that rises over its first ticks, holds for
   * {@code ticks} and sinks away at the end, its parts slowly drifting round.
   */
  public static void fence(ContentComponent owner, Loc at, double radius, double height, Id block, int ticks, FxKind kind,
                           @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Loc base = settle(at);
    RigTimeline motion = motion(owner, base, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    int count = Math.max(8, Math.min(24, (int) Math.round(Math.PI * 2D * radius / 0.6D)));
    double edge = Math.min(8D, ticks / 3D);
    for (int index = 0; index < count; index++) {
      double start = (Math.PI * 2D * index) / count;
      double jitter = 0.75D + (0.25D * Math.sin(index * 2.3D));
      block(motion, block, (double share) -> {
        double stand = Math.max(0.01D, Math.min(1D, Math.min(share * ticks / edge, (1D - share) * ticks / edge)));
        double angle = start + (share * 0.6D);
        double arc = (Math.PI * 2D * radius) / count;
        Vec3 outward = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
        Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
        return DisplayRig.pinned(outward.multiply(radius), DisplayRig.basis(along, UP, along.cross(UP)),
            new Vec3(arc * 0.9D, Math.max(0.01D, height * jitter * stand), arc * 0.5D), FOOT);
      }, LIT);
    }
    motion.start();
  }

  /** A thin bar of {@code block} shooting from {@code from} to {@code to} and thinning away. */
  public static void streak(ContentComponent owner, Loc from, Vec3 to, Id block, double thickness, int ticks, FxKind kind,
                            @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Vec3 along = to.subtract(from.position());
    double length = along.length();
    if (length < 0.05D) {
      return;
    }
    RigTimeline motion = motion(owner, from, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    Quat orient = upTo(along.multiply(1D / length));
    block(motion, block, (double share) -> {
      double head = Math.min(1D, share * 2.2D);
      double tail = Math.max(0D, (share * 1.6D) - 0.6D);
      double thick = thickness * (share < 0.5D ? 1D : Math.max(0.05D, 2D * (1D - share)));
      return DisplayRig.pinned(along.multiply(tail), orient, new Vec3(thick, Math.max(0.01D, length * (head - tail)), thick), FOOT);
    }, LIT);
    motion.start();
  }

  /**
   * A crescent of thin {@code block} panels {@code span} degrees wide round {@code axis} at {@code at}, centred on
   * {@code facing}, that swings {@code travel} degrees and thins away.
   */
  public static void slash(ContentComponent owner, Loc at, Vec3 axis, Vec3 facing, double radius, double span, double travel,
                           Id block, int ticks, FxKind kind, @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    Vec3 normal = unit(axis, UP);
    Vec3 ahead = unit(facing.subtract(normal.multiply(facing.dot(normal))), perpendicular(normal));
    Vec3 side = normal.cross(ahead);
    int panels = 7;
    double width = Math.toRadians(span);
    for (int index = 0; index < panels; index++) {
      double place = (index + 0.5D) / panels;
      double theta = (-width / 2D) + (width * place);
      double profile = Math.pow(Math.sin(Math.PI * place), 0.7D) * (0.4D + (0.6D * place));
      block(motion, block, (double share) -> {
        double swing = Math.toRadians(travel) * (Ease.SMOOTH.apply(share) - 0.5D);
        double angle = theta + swing;
        Vec3 out = ahead.multiply(Math.cos(angle)).add(side.multiply(Math.sin(angle)));
        Vec3 tangent = normal.cross(out);
        double fade = share < 0.55D ? 1D : Math.max(0.03D, (1D - share) / 0.45D);
        double across = radius * 0.42D * profile * fade;
        return DisplayRig.pinned(out.multiply(radius - (across / 2D)), DisplayRig.basis(tangent, normal, tangent.cross(normal)),
            new Vec3((radius * width / panels) * 1.12D, 0.04D, Math.max(0.01D, across)), MIDDLE);
      }, LIT);
    }
    motion.start();
  }

  /** An open, tapered stroke, in the plane of the hit or rising with a vapour trail. */
  public static void stroke(BrushPath path, ContentComponent owner, Loc at, Vec3 normal, double from, double to,
                            Id material, int ticks, FxKind kind, @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    Vec3 up = unit(normal, UP);
    Vec3 side = perpendicular(up);
    Vec3 across = side.cross(up);
    int pieces = 7;
    for (int i = 0; i < pieces; i++) {
      int index = i;
      block(motion, material, share -> {
        double radius = from + (to - from) * Ease.OUT_QUAD.apply(share);
        double head = 0.38 + 0.62 * Ease.SMOOTH.apply(share * 1.55);
        double tail = 0.68 * Ease.SMOOTH.apply((share - 0.42) / 0.58);
        double step = (head - tail) / pieces;
        Vec3 start = path.at(tail + step * index);
        Vec3 end = path.at(tail + step * (index + 1));
        Vec3 local = start.add(end).multiply(radius * 0.5);
        Vec3 tip = end.subtract(start).multiply(radius);
        Vec3 middle = side.multiply(local.x()).add(up.multiply(local.y())).add(across.multiply(local.z()));
        Vec3 along = side.multiply(tip.x()).add(up.multiply(tip.y())).add(across.multiply(tip.z()));
        double taper = Math.sin(Math.PI * (index + 0.5) / pieces);
        double width = Math.max(0.001, 0.065 * taper * Math.sin(share * Math.PI));
        return DisplayRig.pinned(middle, upTo(along), new Vec3(width, along.length() * 1.06, width), MIDDLE);
      }, LIT);
    }
    motion.start();
  }

  /** A flat ring of {@code block} round {@code at} across {@code normal}, going from radius {@code from} to {@code to}. */
  public static void halo(ContentComponent owner, Loc at, Vec3 normal, double from, double to, Id block, int ticks, FxKind kind,
                          @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    Vec3 axis = unit(normal, UP);
    int count = Math.max(8, Math.min(20, (int) Math.round(Math.PI * 2D * Math.max(from, to) / 0.3D)));
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      block(motion, block, (double share) -> {
        double radius = from + ((to - from) * Ease.OUT_QUAD.apply(share));
        double band = 0.1D * Math.sin(Math.PI * Math.min(1D, (share * 1.1D) + 0.08D));
        return ringPose(angle, radius, count, 0.035D, Math.max(0.01D, band), axis);
      }, LIT);
    }
    motion.start();
  }

  /**
   * A level ring of {@code block} round the middle of {@code bearer} that widens from {@code from} to {@code to} and goes
   * where the bearer goes.
   */
  public static void girdle(ContentComponent owner, EntityRef bearer, double from, double to, Id block, int ticks, FxKind kind,
                            @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Loc at = bearer.location();
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    int count = Math.max(8, Math.min(20, (int) Math.round(Math.PI * 2D * Math.max(from, to) / 0.3D)));
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      block(motion, block, (double share) -> {
        double radius = from + ((to - from) * Ease.OUT_QUAD.apply(share));
        double band = 0.12D * Math.min(1D, Math.min(share * 5D + 0.2D, (1D - share) * 3D));
        Transform pose = ringPose(angle, radius, count, 0.1D, Math.max(0.01D, band), UP);
        Vec3 moved = bearer.location().position().subtract(at.position()).add(0D, bearer.height() * 0.55D, 0D);
        return pose.withTranslation(pose.translation().add(moved));
      }, LIT);
    }
    motion.follow(bearer).start();
  }

  /** {@code count} copies of {@code item} round {@code at}, turning from radius {@code from} to {@code to} while rising. */
  public static void orbit(ContentComponent owner, Loc at, Id item, int count, double from, double to, double rise, double size,
                           int ticks, FxKind kind, @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    ItemRef shown = item(item);
    RigTimeline motion = shown == null ? null : motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    for (int index = 0; index < count; index++) {
      double start = (Math.PI * 2D * index) / count;
      item(motion, shown, (double share) -> {
        double angle = start + (share * Math.PI * 1.5D);
        double radius = from + ((to - from) * Ease.SMOOTH.apply(share));
        double scale = size * Math.min(1D, Math.min(share * 5D + 0.1D, (1D - share) * 3D + 0.05D));
        Vec3 spot = new Vec3(Math.cos(angle) * radius, rise * share, Math.sin(angle) * radius);
        return new Transform(spot, Quat.axisAngle(0F, 1F, 0F, (float) (-angle)), new Vec3(scale, scale, scale), Quat.IDENTITY);
      });
    }
    motion.start();
  }

  /** One {@code item} at {@code at} facing {@code facing} that pops up to {@code size}, holds and shrinks away. */
  public static void pop(ContentComponent owner, Loc at, Vec3 facing, Id item, double size, int ticks, FxKind kind,
                         @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    ItemRef shown = item(item);
    RigTimeline motion = shown == null ? null : motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    Vec3 flat = unit(new Vec3(facing.x(), 0D, facing.z()), new Vec3(0D, 0D, 1D));
    float yaw = (float) Math.atan2(flat.x(), flat.z());
    item(motion, shown, (double share) -> {
      double scale = size * Math.min(1D, Math.min(0.3D + share * 4D, (1D - share) * 3.5D + 0.02D));
      return new Transform(Vec3.ZERO, Quat.axisAngle(0F, 1F, 0F, yaw), new Vec3(scale, scale, scale), Quat.IDENTITY);
    });
    motion.start();
  }

  /** {@code at} dropped onto the ground when it is no more than four blocks above it. */
  private static Loc settle(Loc at) {
    Loc top = floor(at);
    return top == null || top.y() > at.y() + 0.01D ? at : top;
  }

  /** The top of the first solid block at or below {@code at}, within four blocks, else null. */
  public static @Nullable Loc floor(Loc at) {
    if (at == null || at.world() == null) {
      return null;
    }
    try {
      int x = at.blockX();
      int z = at.blockZ();
      int top = (int) Math.floor(at.y() + 0.5D);
      for (int y = top; y >= top - 4; y--) {
        BlockRef block = at.world().blockAt(x, y, z);
        if (block != null && block.isSolid()) {
          return new Loc(at.world(), at.x(), y + 1D, at.z(), 0F, 0F);
        }
      }
    } catch (RuntimeException ignored) {
      return null;
    }
    return null;
  }

  /**
   * A stain of thin {@code block} plates lying on the ground at {@code at}: a ragged pool up to {@code radius} and a few
   * drops round it, splashing out, holding, then shrinking away over {@code ticks}.
   */
  public static void splat(ContentComponent owner, Loc at, Id block, double radius, int ticks, FxKind kind,
                           @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    int pieces = 5;
    for (int index = 0; index < pieces; index++) {
      boolean pool = index < 2;
      double angle = random.nextDouble() * Math.PI * 2D;
      double distance = pool ? radius * 0.25D * index : radius * (0.75D + random.nextDouble() * 0.6D);
      double size = pool ? radius * (index == 0 ? 1.3D : 0.9D) : radius * (0.18D + random.nextDouble() * 0.16D);
      Vec3 spot = new Vec3(Math.cos(angle) * distance, 0.012D + (index * 0.003D), Math.sin(angle) * distance);
      float yaw = (float) (random.nextDouble() * Math.PI / 2D);
      int delay = pool ? 0 : 1 + index;
      block(motion, block, (double share) -> {
        double grow = Math.min(1D, Math.max(0.02D, (share * ticks - delay) / 3D));
        double soak = share < 0.65D ? 1D : Math.max(0.02D, (1D - share) / 0.35D);
        double side = Math.max(0.01D, size * grow * soak);
        return DisplayRig.pinned(spot, Quat.axisAngle(0F, 1F, 0F, yaw), new Vec3(side, 0.01D, side * 0.85D), FOOT);
      }, null);
    }
    motion.start();
  }

  /**
   * A coated blade's mark on {@code target}: a cut of {@code edge} drawn across it along {@code facing} and a stain of
   * {@code stain} splashed on the ground under it.
   */
  public static void wound(ContentComponent owner, Loc target, Vec3 facing, Id edge, Id stain, double size,
                           @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Vec3 ahead = unit(new Vec3(facing.x(), 0D, facing.z()), new Vec3(0D, 0D, 1D));
    Vec3 across = new Vec3(-ahead.z(), 0D, ahead.x()).multiply(0.3D);
    Loc chest = target.add(ahead.multiply(-0.35D)).add(across).add(0D, 0.2D, 0D);
    streak(owner, chest, chest.position().subtract(across.multiply(2D)).add(0D, -0.4D, 0D), edge, 0.06D, 6, FxKind.AESTHETIC, cause,
        audience);
    Loc ground = floor(target.add(across.multiply(1.6D)).add(ahead.multiply(-0.3D)));
    if (ground != null) {
      splat(owner, ground, stain, size, 44, FxKind.AESTHETIC, cause, audience);
    }
  }

  /** A shell of {@code block} panels round {@code at} that grows, turns slowly for {@code ticks}, then shrinks away. */
  public static void dome(ContentComponent owner, Loc at, double radius, Id block, int ticks, FxKind kind, @Nullable PlayerRef cause,
                          Predicate<PlayerRef> audience) {
    DisplayRig rig = at == null ? null : DisplayRig.open(owner, at, REACH, ticks + 12, kind, cause, audience);
    if (rig == null) {
      return;
    }
    ShellRig shell = new ShellRig(rig, radius, 0.05D);
    int group = shell.group(UP, Math.toRadians(4D));
    shell.facets(block, 0.06D, group, null, null, null);
    shell.start(6, 10);
    rig.later(Math.max(8, ticks - 8), () -> shell.collapse(8));
  }

  /**
   * Three upright panes of {@code block} with a {@code rim} along the top, held below eye level before {@code bearer}: they
   * rise, move and turn with it for {@code ticks}, then sink away.
   */
  public static void ward(ContentComponent owner, EntityRef bearer, Id block, Id rim, int ticks, FxKind kind,
                          @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Loc at = bearer.location();
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    if (motion == null) {
      return;
    }
    for (int index = -1; index <= 1; index++) {
      double turn = Math.toRadians(WARD_SPREAD * index);
      block(motion, block, (double share) -> pane(bearer, at, turn, 0D, WARD_TALL * stand(share, ticks), WARD_THICK), LIT);
      block(motion, rim, (double share) -> pane(bearer, at, turn, WARD_TALL * stand(share, ticks), WARD_RIM, WARD_THICK * 1.6D), LIT);
    }
    motion.follow(bearer).start();
  }

  /** One pane of a {@link #ward}, {@code turn} radians off the way {@code bearer} faces and {@code lift} above its foot. */
  private static Transform pane(EntityRef bearer, Loc anchor, double turn, double lift, double tall, double thick) {
    Loc stands = bearer.location();
    double angle = Math.toRadians(stands.yaw() + 90D) + turn;
    Vec3 outward = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    Vec3 at = stands.position().subtract(anchor.position()).add(outward.multiply(WARD_AHEAD)).add(0D, WARD_FOOT + lift, 0D);
    return DisplayRig.pinned(at, DisplayRig.basis(along, UP, along.cross(UP)), new Vec3(WARD_WIDE, Math.max(0.01D, tall), thick), FOOT);
  }

  /** How far something shown for {@code ticks} stands up at {@code share} of them: up in four ticks, down in six. */
  private static double stand(double share, int ticks) {
    return Math.max(0D, Math.min(1D, Math.min(share * ticks / 4D, (1D - share) * ticks / 6D)));
  }

  /** A clock face over a gold ring, turning a quarter round and shrinking away, at {@code at}. */
  public static void clock(ContentComponent owner, Loc at, double radius, int ticks, FxKind kind, @Nullable PlayerRef cause,
                           Predicate<PlayerRef> audience) {
    RigTimeline motion = motion(owner, at, ticks, kind, cause, audience);
    ItemRef face = item(Id.minecraft("clock"));
    if (motion == null) {
      return;
    }
    int count = Math.max(10, Math.min(20, (int) Math.round(Math.PI * 2D * radius / 0.3D)));
    for (int index = 0; index < count; index++) {
      double angle = (Math.PI * 2D * index) / count;
      boolean mark = index % Math.max(1, count / 4) == 0;
      block(motion, mark ? Id.minecraft("gold_block") : Id.minecraft("yellow_stained_glass"), (double share) -> {
        double swell = Math.min(1D, Math.min(share * 4D + 0.1D, (1D - share) * 3D + 0.02D));
        return ringPose(angle + (share * 0.5D), radius * (0.7D + (0.3D * swell)), count, 0.05D, (mark ? 0.14D : 0.08D) * swell, UP);
      }, LIT);
    }
    if (face != null) {
      item(motion, face, (double share) -> {
        double swell = radius * 1.1D * Math.min(1D, Math.min(share * 4D + 0.1D, (1D - share) * 3D + 0.02D));
        return new Transform(Vec3.ZERO, DisplayRig.multiply(Quat.axisAngle(0F, 1F, 0F, (float) (share * Math.PI)),
            Quat.axisAngle(1F, 0F, 0F, (float) (-Math.PI / 2D))), new Vec3(swell, swell, swell), Quat.IDENTITY);
      });
    }
    motion.start();
  }

  /**
   * A chain from {@code at} to wherever {@code end} is, re-laid each tick for {@code ticks}, then drawn in to the anchor.
   * Returns null when it cannot be shown.
   */
  public static @Nullable Chain chain(ContentComponent owner, Loc at, Supplier<Vec3> end, int ticks, FxKind kind,
                                      @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    Id link = firstBlock(Id.minecraft("iron_chain"), Id.minecraft("chain"));
    DisplayRig rig = link == null ? null : DisplayRig.open(owner, at, REACH, ticks + 12, kind, cause, audience);
    if (rig == null) {
      return null;
    }
    Chain chain = new Chain(rig, link, end);
    chain.start(ticks);
    return chain;
  }

  /** A chain of links between a rig's anchor and a moving end. */
  public static final class Chain {
    private static final int LINKS = 12;
    private final DisplayRig rig;
    private final Supplier<Vec3> end;
    private final List<DisplayRef> links = new ArrayList<>();
    private boolean ending;

    private Chain(DisplayRig rig, Id link, Supplier<Vec3> end) {
      this.rig = rig;
      this.end = end;
      Vec3 reach = reach();
      for (int index = 0; index < LINKS; index++) {
        DisplayRef part = rig.block(link, linkPose(index, reach, 0.05D), LIT);
        if (part != null) {
          links.add(part);
        }
      }
    }

    private void start(int ticks) {
      rig.reveal();
      for (int tick = 1; tick <= ticks; tick++) {
        rig.later(tick, () -> lay(1D, 1));
      }
      rig.later(ticks + 1, this::reel);
    }

    /** Draws the chain into its anchor and removes it. */
    public void reel() {
      if (ending || rig.closed()) {
        return;
      }
      ending = true;
      Vec3 reach = reach();
      for (int index = 0; index < links.size(); index++) {
        rig.pose(links.get(index), linkPose(index, reach.multiply(0.02D), 0.02D), 4);
      }
      rig.later(5, rig::close);
    }

    private void lay(double width, int ticks) {
      if (ending) {
        return;
      }
      Vec3 reach = reach();
      for (int index = 0; index < links.size(); index++) {
        rig.pose(links.get(index), linkPose(index, reach, width), ticks);
      }
    }

    private Vec3 reach() {
      Vec3 to = end.get();
      return to == null ? Vec3.ZERO : to.subtract(rig.anchor().position());
    }

    private Transform linkPose(int index, Vec3 reach, double width) {
      double length = reach.length();
      if (length < 1.0E-3D) {
        return new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(0.01D, 0.01D, 0.01D), Quat.IDENTITY);
      }
      Vec3 along = reach.multiply(1D / length);
      double piece = length / LINKS;
      Quat orient = DisplayRig.multiply(upTo(along), Quat.axisAngle(0F, 1F, 0F, (float) ((index % 2) * Math.PI / 2D)));
      return DisplayRig.pinned(along.multiply(piece * index), orient, new Vec3(width, piece * 1.02D, width), FOOT);
    }
  }

  private static Transform ringPose(double angle, double radius, int count, double height, double thickness, Vec3 axis) {
    Vec3 first = perpendicular(axis);
    Vec3 second = axis.cross(first);
    Vec3 outward = first.multiply(Math.cos(angle)).add(second.multiply(Math.sin(angle)));
    Vec3 along = axis.cross(outward);
    double arc = Math.max(0.02D, ((Math.PI * 2D * radius) / count) * 1.06D);
    return DisplayRig.pinned(outward.multiply(radius), DisplayRig.basis(along, axis, along.cross(axis)),
        new Vec3(arc, Math.max(0.01D, height), Math.max(0.01D, thickness)), FOOT);
  }

  /** The rotation taking the up axis onto {@code direction}. */
  private static Quat upTo(Vec3 direction) {
    Vec3 y = unit(direction, UP);
    Vec3 x = perpendicular(y);
    return DisplayRig.basis(x, y, x.cross(y));
  }

  private static Vec3 perpendicular(Vec3 axis) {
    Vec3 level = new Vec3(-axis.z(), 0D, axis.x());
    return level.lengthSquared() > 1.0E-6D ? level.normalize() : new Vec3(1D, 0D, 0D);
  }

  private static Vec3 unit(Vec3 vector, Vec3 fallback) {
    double length = vector == null ? 0D : vector.length();
    return length < 1.0E-6D ? fallback : vector.multiply(1D / length);
  }

  private static String dye(Rgb color) {
    int best = 0;
    long bestDistance = Long.MAX_VALUE;
    for (int index = 0; index < DYE_RGB.length; index++) {
      int rgb = DYE_RGB[index];
      long dr = ((rgb >> 16) & 0xFF) - color.red();
      long dg = ((rgb >> 8) & 0xFF) - color.green();
      long db = (rgb & 0xFF) - color.blue();
      long distance = (dr * dr * 3) + (dg * dg * 4) + (db * db * 2);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = index;
      }
    }
    return DYES[best];
  }

  private static @Nullable Id firstBlock(Id... blocks) {
    for (Id block : blocks) {
      try {
        if (AdaptApi.platform().host().items().blockState(block) != null) {
          return block;
        }
      } catch (RuntimeException ignored) {
        // Not a block on this version.
      }
    }
    return null;
  }

  private static @Nullable ItemRef item(Id type) {
    try {
      ItemRef item = AdaptApi.platform().host().items().create(type, 1);
      return item == null || item.isEmpty() ? null : item;
    } catch (RuntimeException error) {
      return null;
    }
  }

  private static @Nullable RigTimeline motion(ContentComponent owner, Loc at, int ticks, FxKind kind,
                                              @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    int length = Math.max(RigTimeline.STEP, ticks);
    DisplayRig rig = at == null ? null : DisplayRig.open(owner, at, REACH, length + 12, kind, cause, audience);
    return rig == null ? null : RigTimeline.on(rig).length(length);
  }

  private static void block(RigTimeline motion, Id block, DoubleFunction<Transform> pose, @Nullable Brightness light) {
    motion.motion(motion.rig().block(block, pose.apply(0D), light), RigTimeline.Pose.share(motion.length(), pose));
  }

  private static void item(RigTimeline motion, ItemRef item, DoubleFunction<Transform> pose) {
    motion.motion(motion.rig().item(item, pose.apply(0D), Billboard.FIXED, LIT), RigTimeline.Pose.share(motion.length(), pose));
  }
}
