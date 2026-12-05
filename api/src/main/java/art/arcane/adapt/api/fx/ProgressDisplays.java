package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The display-entity forms of the progression cues, for clients that do not draw them: a flat ring of stained-glass
 * runes on the ground that opens out and thins away, and a band of thin glass slivers rising through it, both in the
 * skill's colour. Nothing turns and no item is shown.
 */
final class ProgressDisplays {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final double REACH = 48D;
  private static final int TICKS = 26;
  private static final int STEP = 2;
  private static final int RUNES = 12;
  private static final int GLYPHS = 6;
  private static final int SLIVERS = 10;
  private static final double THIN = 0.02D;
  private static final double GONE = 0.01D;
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 FOOT = new Vec3(0.5D, 0D, 0.5D);
  static final Look LEVEL_UP = new Look(1.1D, 0.55D, 0.5D, 2.1D);
  static final Look LEARN = new Look(0.8D, 0.45D, 0.4D, 1.6D);
  static final Look DISCOVER = new Look(0.5D, 0.3D, 0.25D, 0.9D);
  static final Look MASTERWORK_RISE = new Look(2.1D, 0.8D, 0.9D, 4.2D);
  static final Look MASTERWORK_CROWN = new Look(3.6D, 0.6D, 0.5D, 2.9D);
  /** The tick the second, taller figure of a masterwork opens. */
  static final int MASTERWORK_RISE_TICK = 14;
  /** The tick the widest, gold figure of a masterwork opens. */
  static final int MASTERWORK_CROWN_TICK = 30;
  private static final Rgb GOLD = Rgb.of(0xFFD86B);
  private static final Glass[] HUES = {
      new Glass("red", 4D),
      new Glass("orange", 27D),
      new Glass("yellow", 47D),
      new Glass("lime", 85D),
      new Glass("cyan", 180D),
      new Glass("light_blue", 195D),
      new Glass("blue", 235D),
      new Glass("purple", 278D),
      new Glass("magenta", 306D),
      new Glass("pink", 342D)
  };


  private ProgressDisplays() {
  }

  /** The full-size rune ring and light band at the player's feet. */
  static void levelUp(ContentComponent owner, PlayerRef player, Rgb color) {
    Loc feet = player.location();
    if (feet != null) {
      play(owner, player, feet, color, LEVEL_UP);
    }
  }

  /** A smaller ring and band at the player's feet. */
  static void learn(ContentComponent owner, PlayerRef player, Rgb color) {
    Loc feet = player.location();
    if (feet != null) {
      play(owner, player, feet, color, LEARN);
    }
  }

  /** A small ring and short band where the thing was found. */
  static void discover(ContentComponent owner, PlayerRef player, Loc at, Rgb color) {
    play(owner, player, at, color, DISCOVER);
  }

  /**
   * The level-up figure three times over at the player's feet, each wider and taller than the last: the skill's
   * colour, the skill's colour again reaching well past the head, then gold out to the edge.
   */
  static void masterwork(ContentComponent owner, PlayerRef player, Rgb color) {
    Loc feet = player.location();
    if (feet == null) {
      return;
    }
    if (DisplayRig.anyViewer(feet, REACH, PackLook::viewer)) {
      PackProgress.masterwork(owner, player, feet, color);
    }
    if (!DisplayRig.anyViewer(feet, REACH, PackLook::plainViewer)) {
      return;
    }
    DisplayRig clock = DisplayRig.open(owner, feet, REACH, MASTERWORK_CROWN_TICK + 20, FxKind.AESTHETIC, player,
        PackLook::plainViewer);
    if (clock == null) {
      return;
    }
    plain(owner, player, feet, color, LEVEL_UP);
    clock.later(MASTERWORK_RISE_TICK, () -> plain(owner, player, feet, color, MASTERWORK_RISE));
    clock.later(MASTERWORK_CROWN_TICK, () -> {
      plain(owner, player, feet, GOLD, MASTERWORK_CROWN);
      clock.close();
    });
  }

  private static void play(ContentComponent owner, PlayerRef player, Loc anchor, Rgb color, Look look) {
    if (DisplayRig.anyViewer(anchor, REACH, PackLook::viewer)) {
      PackProgress.play(owner, player, anchor, color, look);
    }
    plain(owner, player, anchor, color, look);
  }

  private static void plain(ContentComponent owner, PlayerRef player, Loc anchor, Rgb color, Look look) {
    if (!DisplayRig.anyViewer(anchor, REACH, PackLook::plainViewer)) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, anchor, REACH, TICKS + 20, FxKind.AESTHETIC, player,
        PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    Id glass = glass(color);
    List<BlockDisplayRef> runes = new ArrayList<>(RUNES);
    for (int index = 0; index < RUNES; index++) {
      add(runes, rig.block(glass, rune(look, index, 0D), LIT));
    }
    List<BlockDisplayRef> glyphs = new ArrayList<>(GLYPHS);
    for (int index = 0; index < GLYPHS; index++) {
      add(glyphs, rig.block(glass, glyph(look, index, 0D), LIT));
    }
    List<BlockDisplayRef> slivers = new ArrayList<>(SLIVERS);
    for (int index = 0; index < SLIVERS; index++) {
      add(slivers, rig.block(glass, sliver(look, index, 0D), LIT));
    }
    rig.reveal();
    for (int tick = STEP; tick <= TICKS; tick += STEP) {
      double progress = tick / (double) TICKS;
      rig.later(tick, () -> {
        for (int index = 0; index < runes.size(); index++) {
          rig.pose(runes.get(index), rune(look, index, progress), STEP);
        }
        for (int index = 0; index < glyphs.size(); index++) {
          rig.pose(glyphs.get(index), glyph(look, index, progress), STEP);
        }
        for (int index = 0; index < slivers.size(); index++) {
          rig.pose(slivers.get(index), sliver(look, index, progress), STEP);
        }
      });
    }
    rig.later(TICKS + STEP + 1, rig::close);
  }

  /** Outer ring dash {@code index}: opens out from the feet, holds, then widens and thins away. */
  static Transform rune(Look look, int index, double progress) {
    double radius = look.ring() * ringReach(progress);
    double angle = (Math.PI * 2D * index) / RUNES;
    double length = (Math.PI * 2D * radius / RUNES) * 0.7D * fade(progress, 0.15D, 0.6D);
    double depth = 0.09D * look.ring() * fade(progress, 0.15D, 0.6D);
    return flat(angle, radius, 0.03D, new Vec3(Math.max(GONE, length), THIN, Math.max(GONE, depth)));
  }

  /** Inner diamond {@code index}, between the dashes and the band. */
  static Transform glyph(Look look, int index, double progress) {
    double radius = look.ring() * 0.62D * ringReach(progress);
    double angle = ((Math.PI * 2D * index) / GLYPHS) + (Math.PI / GLYPHS);
    double size = 0.11D * look.ring() * fade(progress, 0.2D, 0.55D);
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) (-angle + (Math.PI / 4D)));
    Vec3 at = new Vec3(Math.cos(angle) * radius, 0.035D, Math.sin(angle) * radius);
    return DisplayRig.pinned(at, turn, new Vec3(Math.max(GONE, size), THIN, Math.max(GONE, size)), CENTRE);
  }

  /** Band sliver {@code index}: a thin upright pane that grows, rises past the head and flattens away. */
  static Transform sliver(Look look, int index, double progress) {
    double angle = (Math.PI * 2D * index) / SLIVERS;
    double eased = 1D - Math.pow(1D - progress, 2D);
    double lift = 0.05D + (look.rise() * eased);
    double height = look.band() * fade(progress, 0.2D, 0.65D);
    double width = (Math.PI * 2D * look.bandRadius() / SLIVERS) * 0.85D;
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) -(angle + (Math.PI / 2D)));
    Vec3 at = new Vec3(Math.cos(angle) * look.bandRadius(), lift, Math.sin(angle) * look.bandRadius());
    return DisplayRig.pinned(at, turn, new Vec3(width, Math.max(GONE, height), THIN), FOOT);
  }

  /** The stained glass closest in hue to {@code color}; greys by brightness when it has little colour. */
  static Id glass(Rgb color) {
    if (color == null) {
      return Id.minecraft("white_stained_glass");
    }
    double red = color.red() / 255D;
    double green = color.green() / 255D;
    double blue = color.blue() / 255D;
    double max = Math.max(red, Math.max(green, blue));
    double min = Math.min(red, Math.min(green, blue));
    double chroma = max - min;
    if (max <= 0D || chroma / max < 0.2D) {
      String grey = max > 0.8D ? "white" : max > 0.5D ? "light_gray" : max > 0.2D ? "gray" : "black";
      return Id.minecraft(grey + "_stained_glass");
    }
    double hue;
    if (max == red) {
      hue = 60D * (((green - blue) / chroma) % 6D);
    } else if (max == green) {
      hue = 60D * (((blue - red) / chroma) + 2D);
    } else {
      hue = 60D * (((red - green) / chroma) + 4D);
    }
    hue = (hue + 360D) % 360D;
    Glass best = HUES[0];
    double bestDistance = Double.MAX_VALUE;
    for (Glass candidate : HUES) {
      double distance = Math.abs(candidate.hue() - hue);
      distance = Math.min(distance, 360D - distance);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = candidate;
      }
    }
    return Id.minecraft(best.name() + "_stained_glass");
  }

  private static Transform flat(double angle, double radius, double y, Vec3 scale) {
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) -(angle + (Math.PI / 2D)));
    Vec3 at = new Vec3(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
    return DisplayRig.pinned(at, turn, scale, CENTRE);
  }

  /** How far out the ring stands: 55% at the start, full after a quarter, then 40% wider as it fades. */
  private static double ringReach(double progress) {
    if (progress < 0.25D) {
      double opening = progress / 0.25D;
      return 0.55D + (0.45D * (1D - Math.pow(1D - opening, 2D)));
    }
    return progress <= 0.6D ? 1D : 1D + (0.4D * ((progress - 0.6D) / 0.4D));
  }

  /** Grows over the first {@code in} of the run, holds, and shrinks to nothing after {@code out}. */
  private static double fade(double progress, double in, double out) {
    if (progress < in) {
      return Math.max(0.05D, progress / in);
    }
    if (progress > out) {
      return Math.max(0D, (1D - progress) / (1D - out));
    }
    return 1D;
  }

  private static void add(List<BlockDisplayRef> parts, BlockDisplayRef part) {
    if (part != null) {
      parts.add(part);
    }
  }

  /** Sizes of one variant: ring radius, band radius, sliver height and how far the band rises. */
  record Look(double ring, double bandRadius, double band, double rise) {
  }

  private record Glass(String name, double hue) {
  }
}
