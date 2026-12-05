package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The progression cues for players who loaded the pack, drawn with its models in the skill's colour as the client mod
 * draws them: a level up opens a rune ring on the ground, lifts a pillar of light and a rune hoop through the body
 * and opens a star overhead; a learned adaptation closes two leaning rune hoops on the chest round a star; a
 * discovery runs a rune ring out along the ground under a low curtain of light.
 */
final class PackProgress {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final double REACH = 48D;
  private static final double GONE = 0.02D;
  private static final Rgb GOLD = Rgb.of(0xFFD86B);
  /** Ticks a masterwork runs. */
  static final int MASTERWORK_LIFE = 84;
  /** The tick the gathered ring strikes and the pillar opens. */
  static final int MASTERWORK_STRIKE = 20;
  /** The tick the gold hoop starts to climb. */
  static final int MASTERWORK_CROWN = 36;
  private static final Quat LEAN_A = Quat.axisAngle(0.4F, 0F, -0.9F, 0.45F);
  private static final Quat LEAN_B = Quat.axisAngle(-0.8F, 0F, 0.57F, 0.55F);

  private PackProgress() {
  }

  static void play(ContentComponent owner, PlayerRef player, Loc anchor, @Nullable Rgb color, ProgressDisplays.Look look) {
    Rgb tint = color == null ? GOLD : color;
    if (look == ProgressDisplays.LEVEL_UP) {
      levelUp(owner, player, anchor, tint);
    } else if (look == ProgressDisplays.LEARN) {
      learn(owner, player, anchor, tint);
    } else {
      discover(owner, player, anchor, tint);
    }
  }

  /**
   * A masterwork: a wide rune ring closes on the player while light gathers, the level-up figure opens at twice the
   * height with two leaning hoops closing on the chest, then a gold hoop climbs to stand over the head under a gold
   * star while a gold ring runs out along the ground.
   */
  static void masterwork(ContentComponent owner, PlayerRef player, Loc feet, @Nullable Rgb color) {
    Rgb tint = color == null ? GOLD : color;
    int life = MASTERWORK_LIFE;
    DisplayRig rig = open(owner, player, feet, life);
    if (rig == null) {
      return;
    }
    Part gather = part(rig, PackLook.RUNE_RING_WIDE, tint, flat(0.04D, 3.6D, 0D), Billboard.FIXED);
    Part ring = part(rig, PackLook.RUNE_RING, tint, flat(0.05D, GONE, 0D), Billboard.FIXED);
    Part pillar = part(rig, PackLook.LIGHT_RISE, tint, hoop(0D, 0.8D, 0.2D, 0D), Billboard.FIXED);
    Part outer = part(rig, PackLook.RUNE_HOOP, tint, leaning(LEAN_A, 2.4D, GONE, 0D), Billboard.FIXED);
    Part inner = part(rig, PackLook.RUNE_HOOP, tint, leaning(LEAN_B, 2.1D, GONE, 0D), Billboard.FIXED);
    Part crown = part(rig, PackLook.RUNE_HOOP, GOLD, hoop(0.2D, 0.7D, GONE, 0D), Billboard.FIXED);
    Part wave = part(rig, PackLook.RUNE_RING_WIDE, GOLD, flat(0.06D, GONE, 0D), Billboard.FIXED);
    Part star = part(rig, PackLook.STAR, GOLD, card(2.95D, GONE), Billboard.CENTER);
    rig.reveal();
    rig.later(2, () -> {
      pose(rig, gather, flat(0.04D, 0.9D, 1.2D), MASTERWORK_STRIKE - 2);
      pose(rig, pillar, hoop(0D, 0.8D, 1.2D, 0.3D), MASTERWORK_STRIKE - 2);
    });
    rig.later(MASTERWORK_STRIKE, () -> {
      pose(rig, ring, flat(0.05D, 1.9D, 0.5D), 8);
      pose(rig, pillar, hoop(0D, 0.9D, 5.2D, 0.8D), 12);
      pose(rig, outer, leaning(LEAN_A, 0.75D, 0.3D, 2.1D), 16);
      pose(rig, inner, leaning(LEAN_B, 0.64D, 0.26D, -2.6D), 16);
    });
    rig.later(MASTERWORK_CROWN, () -> {
      pose(rig, gather, flat(0.04D, GONE, 1.6D), 6);
      pose(rig, crown, hoop(0.3D, 0.7D, 0.3D, -0.4D), 4);
      pose(rig, wave, flat(0.06D, 5.2D, 0.9D), life - MASTERWORK_CROWN);
    });
    rig.later(MASTERWORK_CROWN + 4, () -> pose(rig, crown, hoop(2.35D, 0.55D, 0.3D, -3D), 18));
    rig.later(MASTERWORK_CROWN + 14, () -> pose(rig, star, card(2.95D, 1.5D), 8));
    rig.later(MASTERWORK_CROWN + 24, () -> {
      pose(rig, crown, hoop(2.35D, 0.55D, 0.3D, -6D), life - MASTERWORK_CROWN - 24);
      pose(rig, outer, leaning(LEAN_A, 0.7D, 0.3D, 4D), life - MASTERWORK_CROWN - 24);
      pose(rig, inner, leaning(LEAN_B, 0.6D, 0.26D, -5D), life - MASTERWORK_CROWN - 24);
      pose(rig, ring, flat(0.05D, 2.3D, 1.6D), life - MASTERWORK_CROWN - 24);
    });
    fadeOut(rig, life, ring, pillar, outer, inner, crown, wave);
    rig.later(life - 8, () -> pose(rig, star, card(2.95D, GONE), 8));
    rig.later(life + 1, rig::close);
  }

  private static void levelUp(ContentComponent owner, PlayerRef player, Loc feet, Rgb tint) {
    int life = 34;
    DisplayRig rig = open(owner, player, feet, life);
    if (rig == null) {
      return;
    }
    Part ring = part(rig, PackLook.RUNE_RING, tint, flat(0.04D, 0.8D, 0D), Billboard.FIXED);
    Part pillar = part(rig, PackLook.LIGHT_RISE, tint, hoop(0D, 0.72D, 0.2D, 0D), Billboard.FIXED);
    Part hoop = part(rig, PackLook.RUNE_HOOP, tint, hoop(0.2D, 0.62D, GONE, 0D), Billboard.FIXED);
    Part star = part(rig, PackLook.STAR, tint, card(2.55D, GONE), Billboard.CENTER);
    rig.reveal();
    rig.later(2, () -> {
      pose(rig, ring, flat(0.04D, 1.25D, 0.4D), 8);
      pose(rig, pillar, hoop(0D, 0.72D, 2.6D, 0.3D), 14);
    });
    rig.later(6, () -> pose(rig, hoop, hoop(0.25D, 0.62D, 0.28D, -0.4D), 4));
    rig.later(10, () -> {
      pose(rig, ring, flat(0.04D, 1.3D, 1.6D), life - 10);
      pose(rig, hoop, hoop(1.95D, 0.62D, 0.28D, -2D), 16);
    });
    rig.later(16, () -> {
      pose(rig, star, card(2.55D, 1D), 6);
      pose(rig, pillar, hoop(0D, 0.72D, 2.6D, 0.6D), life - 16);
    });
    fadeOut(rig, life, ring, pillar, hoop);
    rig.later(life - 8, () -> pose(rig, star, card(2.55D, GONE), 8));
    rig.later(life + 1, rig::close);
  }

  private static void learn(ContentComponent owner, PlayerRef player, Loc feet, Rgb tint) {
    int life = 30;
    DisplayRig rig = open(owner, player, feet, life);
    if (rig == null) {
      return;
    }
    Part outer = part(rig, PackLook.RUNE_HOOP, tint, leaning(LEAN_A, 1.7D, 0.26D, 0D), Billboard.FIXED);
    Part inner = part(rig, PackLook.RUNE_HOOP, tint, leaning(LEAN_B, 1.46D, 0.22D, 0D), Billboard.FIXED);
    Part star = part(rig, PackLook.STAR, tint, card(1D, GONE), Billboard.CENTER);
    rig.reveal();
    rig.later(2, () -> {
      pose(rig, outer, leaning(LEAN_A, 0.65D, 0.26D, 2.1D), 18);
      pose(rig, inner, leaning(LEAN_B, 0.56D, 0.22D, -2.6D), 18);
    });
    rig.later(14, () -> pose(rig, star, card(1D, 1.1D), 5));
    rig.later(20, () -> {
      pose(rig, outer, leaning(LEAN_A, 0.6D, 0.26D, 3D), life - 20);
      pose(rig, inner, leaning(LEAN_B, 0.52D, 0.22D, -3.6D), life - 20);
    });
    fadeOut(rig, life, outer, inner);
    rig.later(life - 8, () -> pose(rig, star, card(1D, GONE), 8));
    rig.later(life + 1, rig::close);
  }

  private static void discover(ContentComponent owner, PlayerRef player, Loc at, Rgb tint) {
    int life = 26;
    DisplayRig rig = open(owner, player, at, life);
    if (rig == null) {
      return;
    }
    Part ring = part(rig, PackLook.RUNE_RING_WIDE, tint, flat(0.04D, 0.86D, 0D), Billboard.FIXED);
    Part curtain = part(rig, PackLook.LIGHT_RISE, tint, hoop(0D, 0.45D, 0.2D, 0D), Billboard.FIXED);
    rig.reveal();
    rig.later(2, () -> {
      pose(rig, ring, flat(0.04D, 2.36D, 0.5D), 16);
      pose(rig, curtain, hoop(0D, 1.8D, 0.9D, 0D), 16);
    });
    rig.later(18, () -> {
      pose(rig, ring, flat(0.04D, 2.6D, 0.7D), life - 18);
      pose(rig, curtain, hoop(0D, 2D, 0.3D, 0D), life - 18);
    });
    fadeOut(rig, life, ring, curtain);
    rig.later(life + 1, rig::close);
  }

  private static @Nullable DisplayRig open(ContentComponent owner, PlayerRef player, Loc anchor, int life) {
    return DisplayRig.open(owner, anchor, REACH, life + 20, FxKind.AESTHETIC, player, PackLook::viewer);
  }

  /** Steps {@code parts} through their weaker copies over the last ticks of {@code life}. */
  private static void fadeOut(DisplayRig rig, int life, Part... parts) {
    for (int step = 1; step <= PackLook.FADES; step++) {
      int fade = step;
      rig.later(life - (4 * (PackLook.FADES + 1 - step)) - 1, () -> {
        for (Part part : parts) {
          ItemRef item = part == null ? null : part.look().item(part.tint(), fade);
          if (item != null && part.display().isValid()) {
            part.display().setItem(item);
          }
        }
      });
    }
  }

  private static @Nullable Part part(DisplayRig rig, PackLook look, Rgb tint, Transform pose, Billboard billboard) {
    ItemRef item = look.item(tint, 0);
    ItemDisplayRef display = item == null ? null : rig.item(item, pose, billboard, LIT);
    return display == null ? null : new Part(look, tint, display);
  }

  private static void pose(DisplayRig rig, @Nullable Part part, Transform pose, int ticks) {
    if (part != null) {
      rig.pose(part.display(), pose, ticks);
    }
  }

  /** A ring lying {@code y} above the anchor, {@code radius} to its outer edge, turned {@code turn} radians. */
  static Transform flat(double y, double radius, double turn) {
    return new Transform(new Vec3(0D, y, 0D), Quat.axisAngle(0F, 1F, 0F, (float) turn), new Vec3(radius, 1D, radius),
        Quat.IDENTITY);
  }

  /** A hoop standing on {@code base} above the anchor, {@code height} tall. */
  static Transform hoop(double base, double radius, double height, double turn) {
    return new Transform(new Vec3(0D, base + (height / 2D), 0D), Quat.axisAngle(0F, 1F, 0F, (float) turn),
        new Vec3(radius, height, radius), Quat.IDENTITY);
  }

  /** A hoop round the chest leaning by {@code lean}. */
  private static Transform leaning(Quat lean, double radius, double height, double turn) {
    return new Transform(new Vec3(0D, 1D, 0D), DisplayRig.multiply(lean, Quat.axisAngle(0F, 1F, 0F, (float) turn)),
        new Vec3(radius, height, radius), Quat.IDENTITY);
  }

  private static Transform card(double y, double size) {
    return new Transform(new Vec3(0D, y, 0D), Quat.IDENTITY, new Vec3(size, size, size), Quat.IDENTITY);
  }

  private record Part(PackLook look, Rgb tint, ItemDisplayRef display) {
  }
}
