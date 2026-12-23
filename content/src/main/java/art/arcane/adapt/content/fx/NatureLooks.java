package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Growing and living looks for herbalism and taming: a ring of sprouts, creeping ground cover, an opening flower, paw
 * prints and a collar, built from display parts out of plants, carpets and wool. Sprouts and the collar also play as
 * {@code adapt:look/*} cues for clients that draw them; the other rigs stand in for a skill's own cue.
 */
public final class NatureLooks {
  public static final Id SPROUTS = Id.adapt("look/sprouts");
  public static final Id COLLAR = Id.adapt("look/collar");
  public static final Id GRASS = Id.minecraft("short_grass");
  public static final Id MOSS = Id.minecraft("moss_carpet");

  private static final Brightness LIT = new Brightness(15, 15);
  private static final double REACH = 40D;
  private static final Vec3 BASE = new Vec3(0.5D, 0D, 0.5D);
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 INNER_EDGE = new Vec3(0.5D, 0.5D, 0D);
  private static final double GOLDEN = Math.PI * (3D - Math.sqrt(5D));

  private NatureLooks() {
  }

  /** Grass blades springing up in a ring that spreads from {@code from} to {@code radius}; {@code plant} on Bukkit. */
  public static void sprouts(ContentComponent owner, Loc center, double from, double radius, int ticks, @Nullable Rgb color,
                             Id plant, FxKind kind, @Nullable PlayerRef cause) {
    FxArgs args = args(ticks, color).number("from", from).number("radius", radius).build();
    play(owner, center, SPROUTS, args, kind, cause, (FxEmitter fx) -> sproutsRig(owner, center, from, radius, ticks, plant,
        kind, cause));
  }

  /** A collar cinching round {@code on}'s neck. */
  public static void collar(ContentComponent owner, EntityRef on, int ticks, @Nullable Rgb color, FxKind kind,
                            @Nullable PlayerRef cause) {
    Loc at = on == null ? null : on.location();
    if (at == null) {
      return;
    }
    double lift = neck(on);
    double radius = Math.max(0.2D, Math.min(0.6D, on.width() * 0.5D + 0.04D));
    FxArgs args = args(ticks, color).entity("on", on.uuid()).number("lift", lift).number("radius", radius).build();
    play(owner, at, COLLAR, args, kind, cause, (FxEmitter fx) -> collarRig(owner, at.add(0D, lift, 0D), radius, ticks, color,
        kind, cause));
  }

  /** The display form of {@link #sprouts}: plants that push up in a ring, spread and sink back. */
  public static void sproutsRig(ContentComponent owner, Loc center, double from, double radius, int ticks, Id plant,
                                FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    DisplayRig rig = open(owner, center, radius, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = Math.max(6, Math.min(24, (int) Math.round(Math.PI * 2D * radius / 0.8D)));
    List<BlockDisplayRef> plants = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      BlockDisplayRef part = rig.block(plant, plantPose(index, count, Math.max(0.1D, from), 0.05D), null);
      if (part != null) {
        plants.add(part);
      }
    }
    rig.reveal();
    int grow = Math.max(3, life * 2 / 5);
    rig.later(2, () -> {
      for (int index = 0; index < plants.size(); index++) {
        rig.pose(plants.get(index), plantPose(index, count, radius, 0.72D * SurfaceProfile.LEAVES.height(index)), grow);
      }
    });
    int fade = Math.max(3, life / 3);
    rig.later(life - fade, () -> {
      for (int index = 0; index < plants.size(); index++) {
        rig.pose(plants.get(index), plantPose(index, count, radius, 0.02D), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** Ground cover: carpet tiles laid edge to edge that run out from {@code from} to {@code radius} and thin away. */
  public static void creepRig(ContentComponent owner, Loc center, double from, double radius, int ticks, Id carpet,
                              FxKind kind, @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    DisplayRig rig = open(owner, center, radius, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = Math.max(8, Math.min(32, (int) Math.round(Math.PI * 2D * radius / 0.6D)));
    List<BlockDisplayRef> tiles = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      BlockDisplayRef tile = rig.block(carpet, carpetPose(index, count, Math.max(0.15D, from), 0.4D), null);
      if (tile != null) {
        tiles.add(tile);
      }
    }
    rig.reveal();
    int spread = Math.max(3, life * 3 / 5);
    rig.later(2, () -> {
      for (int index = 0; index < tiles.size(); index++) {
        rig.pose(tiles.get(index), carpetPose(index, count, radius, 1D), spread);
      }
    });
    int fade = Math.max(3, life / 3);
    rig.later(life - fade, () -> {
      for (int index = 0; index < tiles.size(); index++) {
        rig.pose(tiles.get(index), carpetPose(index, count, radius, 0.05D), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** A flower: petals of the wool nearest {@code color} round a honeycomb heart that lift from a bud and open flat. */
  public static void bloomRig(ContentComponent owner, Loc center, double radius, int ticks, Rgb color, FxKind kind,
                              @Nullable PlayerRef cause) {
    int life = Math.max(10, ticks);
    DisplayRig rig = open(owner, center, radius, life, kind, cause);
    if (rig == null) {
      return;
    }
    int petals = 5;
    double length = Math.max(0.2D, radius);
    Id wool = wool(color);
    List<BlockDisplayRef> parts = new ArrayList<>(petals);
    for (int index = 0; index < petals; index++) {
      BlockDisplayRef petal = rig.block(wool, petalPose(index, petals, length * 0.2D, 80D), LIT);
      if (petal != null) {
        parts.add(petal);
      }
    }
    BlockDisplayRef heart = rig.block(Id.minecraft("honeycomb_block"), DisplayRig.pinned(new Vec3(0D, 0.04D, 0D),
        Quat.IDENTITY, new Vec3(0.02D, 0.02D, 0.02D), CENTRE), LIT);
    rig.reveal();
    int opening = Math.max(4, life / 2);
    rig.later(2, () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), petalPose(index, petals, length, 12D), opening);
      }
      if (heart != null) {
        double size = Math.max(0.08D, length * 0.3D);
        rig.pose(heart, DisplayRig.pinned(new Vec3(0D, 0.04D, 0D), Quat.IDENTITY, new Vec3(size, size * 0.5D, size), CENTRE),
            opening);
      }
    });
    int fade = Math.max(3, life / 4);
    rig.later(life - fade, () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), petalPose(index, petals, length * 0.1D, -10D), fade);
      }
      if (heart != null) {
        rig.pose(heart, DisplayRig.pinned(new Vec3(0D, 0.04D, 0D), Quat.IDENTITY, new Vec3(0.02D, 0.02D, 0.02D), CENTRE),
            fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /**
   * A ring of pressed paw prints, toes out, that walk out from {@code from} to {@code radius} and fade, for viewers
   * whose client draws no cue of its own.
   */
  public static void pawsRig(ContentComponent owner, Loc center, double from, double radius, int ticks, FxKind kind,
                             @Nullable PlayerRef cause) {
    pawsRig(owner, center, from, radius, ticks, kind, cause, DisplayRig::fallbackViewer);
  }

  /** {@link #pawsRig(ContentComponent, Loc, double, double, int, FxKind, PlayerRef)} for the viewers {@code audience} takes. */
  public static void pawsRig(ContentComponent owner, Loc center, double from, double radius, int ticks, FxKind kind,
                             @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    int life = Math.max(8, ticks);
    DisplayRig rig = open(owner, center, radius, life, kind, cause, audience);
    if (rig == null) {
      return;
    }
    int prints = Math.max(4, Math.min(10, (int) Math.round(Math.PI * 2D * radius / 1.1D)));
    Id mark = Id.minecraft("brown_terracotta");
    List<BlockDisplayRef> pads = new ArrayList<>(prints * 4);
    for (int print = 0; print < prints; print++) {
      for (int toe = 0; toe < 4; toe++) {
        BlockDisplayRef part = rig.block(mark, pawPose(print, prints, toe, Math.max(0.3D, from), 0.2D), null);
        if (part != null) {
          pads.add(part);
        }
      }
    }
    rig.reveal();
    int walk = Math.max(3, life / 2);
    rig.later(2, () -> {
      for (int index = 0; index < pads.size(); index++) {
        rig.pose(pads.get(index), pawPose(index / 4, prints, index % 4, radius, 1D), walk);
      }
    });
    int fade = Math.max(3, life / 3);
    rig.later(life - fade, () -> {
      for (int index = 0; index < pads.size(); index++) {
        rig.pose(pads.get(index), pawPose(index / 4, prints, index % 4, radius, 0.05D), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** {@link #collarRig(ContentComponent, Loc, double, int, Rgb, FxKind, PlayerRef)} sized and placed for {@code on}. */
  public static void collarRig(ContentComponent owner, EntityRef on, int ticks, @Nullable Rgb color, FxKind kind,
                               @Nullable PlayerRef cause) {
    Loc at = on == null ? null : on.location();
    if (at != null) {
      collarRig(owner, at.add(0D, neck(on), 0D), Math.max(0.2D, Math.min(0.6D, on.width() * 0.5D + 0.04D)), ticks, color,
          kind, cause);
    }
  }

  /** The display form of {@link #collar}: a strap of leather segments with a gold tag that cinches in and lets go. */
  public static void collarRig(ContentComponent owner, Loc neck, double radius, int ticks, @Nullable Rgb color, FxKind kind,
                               @Nullable PlayerRef cause) {
    int life = Math.max(8, ticks);
    DisplayRig rig = open(owner, neck, radius, life, kind, cause);
    if (rig == null) {
      return;
    }
    int count = 10;
    Id leather = color == null ? Id.minecraft("brown_wool") : wool(color);
    List<BlockDisplayRef> straps = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      BlockDisplayRef strap = rig.block(leather, strapPose(index, count, radius * 1.6D, 0.2D), null);
      if (strap != null) {
        straps.add(strap);
      }
    }
    BlockDisplayRef tag = rig.block(Id.minecraft("gold_block"), tagPose(radius * 1.6D, 0.2D), LIT);
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < straps.size(); index++) {
        rig.pose(straps.get(index), strapPose(index, count, radius, 1D), 4);
      }
      if (tag != null) {
        rig.pose(tag, tagPose(radius, 1D), 4);
      }
    });
    int fade = Math.max(3, life / 3);
    rig.later(life - fade, () -> {
      for (int index = 0; index < straps.size(); index++) {
        rig.pose(straps.get(index), strapPose(index, count, radius * 1.1D, 0.05D), fade);
      }
      if (tag != null) {
        rig.pose(tag, tagPose(radius * 1.1D, 0.05D), fade);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** The wool whose dye is closest to {@code color}. */
  private static Id wool(@Nullable Rgb color) {
    String glass = Looks.glass(color).path();
    return Id.minecraft(glass.replace("_stained_glass", "_wool"));
  }

  /** The carpet whose dye is closest to {@code color}. */
  public static Id carpet(@Nullable Rgb color) {
    String glass = Looks.glass(color).path();
    return Id.minecraft(glass.replace("_stained_glass", "_carpet"));
  }

  /** Height of {@code entity}'s neck above its feet. */
  private static double neck(EntityRef entity) {
    return Math.max(0.2D, entity.height() * 0.72D);
  }

  private static @Nullable DisplayRig open(ContentComponent owner, Loc center, double radius, int life, FxKind kind,
                                           @Nullable PlayerRef cause) {
    return open(owner, center, radius, life, kind, cause, DisplayRig::fallbackViewer);
  }

  private static @Nullable DisplayRig open(ContentComponent owner, Loc center, double radius, int life, FxKind kind,
                                           @Nullable PlayerRef cause, Predicate<PlayerRef> audience) {
    if (Declarations.registered() || center == null || center.world() == null) {
      return null;
    }
    return DisplayRig.open(owner, center, REACH + Math.max(0D, radius), life + 10, kind, cause, audience);
  }

  private static void play(ContentComponent owner, Loc at, Id cue, FxArgs args, FxKind kind, @Nullable PlayerRef cause,
                           Consumer<FxEmitter> fallback) {
    if (owner == null || at == null || at.world() == null) {
      return;
    }
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.TRANSITION, kind, cause, fallback);
  }

  private static FxArgs.Builder args(int ticks, @Nullable Rgb color) {
    FxArgs.Builder args = FxArgs.builder().integer("ticks", Math.max(2, ticks));
    if (color != null) {
      args.color("color", color);
    }
    return args;
  }

  private static Quat yaw(double radians) {
    return Quat.axisAngle(0F, 1F, 0F, (float) radians);
  }

  /** Plant {@code index} of {@code count} standing at {@code radius}, turned so neighbours do not line up. */
  private static Transform plantPose(int index, int count, double radius, double size) {
    double angle = (Math.PI * 2D * index) / count;
    radius *= 0.5D + 0.5D * SurfaceProfile.LEAVES.height(index);
    Vec3 at = new Vec3(Math.cos(angle) * radius, 0D, Math.sin(angle) * radius);
    return DisplayRig.pinned(at, yaw(index * GOLDEN), new Vec3(size, size, size), BASE);
  }

  /** Carpet tile {@code index} of {@code count} with its outer edge at {@code radius}, {@code size} of full depth. */
  private static Transform carpetPose(int index, int count, double radius, double size) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    double depth = 0.5D * size;
    double arc = (Math.PI * 2D * radius) / count;
    Vec3 at = out.multiply(Math.max(0.05D, radius - (depth * 0.5D))).add(0D, 0.01D, 0D);
    Quat rotation = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
    return DisplayRig.pinned(at, rotation, new Vec3(arc * 1.06D, 1D, Math.max(0.02D, depth)), BASE);
  }

  /** Petal {@code index} of {@code petals}, {@code length} long, raised {@code lift} degrees off the ground. */
  private static Transform petalPose(int index, int petals, double length, double lift) {
    double turn = (Math.PI * 2D * index) / petals;
    Quat tilt = Quat.axisAngle(1F, 0F, 0F, (float) Math.toRadians(-lift));
    Quat rotation = DisplayRig.multiply(yaw(turn), tilt);
    Vec3 base = DisplayRig.rotate(yaw(turn), new Vec3(0D, 0.05D, 0.04D));
    return DisplayRig.pinned(base, rotation, new Vec3(Math.max(0.02D, length * 0.55D), 0.03D, Math.max(0.02D, length)),
        INNER_EDGE);
  }

  /** Pad or toe {@code part} of print {@code print}, toes pointing away from the centre at {@code radius}. */
  private static Transform pawPose(int print, int prints, int part, double radius, double size) {
    double turn = (Math.PI * 2D * print) / prints + (print % 2 == 0 ? 0.12D : -0.12D);
    Vec3 out = new Vec3(Math.sin(turn), 0D, Math.cos(turn));
    Vec3 side = new Vec3(Math.cos(turn), 0D, -Math.sin(turn));
    Vec3 offset;
    Vec3 scale;
    if (part == 0) {
      offset = Vec3.ZERO;
      scale = new Vec3(0.14D, 0.015D, 0.11D);
    } else {
      double across = (part - 2) * 0.075D;
      double ahead = part == 2 ? 0.13D : 0.105D;
      offset = side.multiply(across).add(out.multiply(ahead));
      scale = new Vec3(0.05D, 0.015D, 0.05D);
    }
    Vec3 at = out.multiply(radius).add(offset).add(0D, 0.01D, 0D);
    return DisplayRig.pinned(at, yaw(turn), scale.multiply(new Vec3(size, 1D, size)), CENTRE);
  }

  /** Strap segment {@code index} of {@code count} round the neck at {@code radius}, {@code size} of its full width. */
  private static Transform strapPose(int index, int count, double radius, double size) {
    double angle = (Math.PI * 2D * index) / count;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    double arc = (Math.PI * 2D * radius) / count;
    Quat rotation = DisplayRig.basis(along, Vec3.UP, along.cross(Vec3.UP));
    return DisplayRig.pinned(out.multiply(radius), rotation, new Vec3(arc * 1.08D * size, 0.12D * size, 0.04D), CENTRE);
  }

  private static Transform tagPose(double radius, double size) {
    double side = 0.09D * size;
    return DisplayRig.pinned(new Vec3(radius + 0.03D, -0.1D, 0D), yaw(Math.PI / 4D), new Vec3(side, side, 0.02D), CENTRE);
  }
}
