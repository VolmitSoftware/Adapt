package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The infusion vortex as display entities: four tinted glass gems ride the vortex's arms with a smaller gem trailing
 * each, pull together at the core, where a lit heart grows, and either fuse in a ring of glass or fling apart.
 */
final class InfusionRig {
  private static final Id HEART = Id.minecraft("sea_lantern");
  private static final double HEAD = 0.32D;
  private static final double TAIL = 0.19D;
  private static final double TRAIL_TICKS = 2.5D;
  private static final int END_TICKS = 6;
  private static final String[] DYES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime",
      "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"};
  private static final int[] DYE_COLORS = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D,
      0x80C71F, 0x5E7C16, 0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};

  private final DisplayRig rig;
  private final GolemRigs.Gem[] heads;
  private final GolemRigs.Gem[] tails;
  private final GolemRigs.Gem core;
  private final GolemRigs.Gem heart;

  private InfusionRig(DisplayRig rig, GolemRigs.Gem[] heads, GolemRigs.Gem[] tails, GolemRigs.Gem core, GolemRigs.Gem heart) {
    this.rig = rig;
    this.heads = heads;
    this.tails = tails;
    this.core = core;
    this.heart = heart;
  }

  /** The vortex's gems in {@code tint}'s glass, arm by arm, all at nothing until the first swirl; null when it cannot be shown. */
  static @Nullable InfusionRig open(DisplayRig rig, InfusionTint tint) {
    GolemRigs.Gem[] heads = new GolemRigs.Gem[InfusionVortex.ARMS];
    GolemRigs.Gem[] tails = new GolemRigs.Gem[InfusionVortex.ARMS];
    for (int arm = 0; arm < InfusionVortex.ARMS; arm++) {
      Id glass = glass(tint.color(arm));
      heads[arm] = GolemRigs.Gem.of(rig, glass, GolemRigs.LIT);
      tails[arm] = GolemRigs.Gem.of(rig, glass, GolemRigs.LIT);
      if (heads[arm] == null || tails[arm] == null) {
        rig.close();
        return null;
      }
    }
    GolemRigs.Gem core = GolemRigs.Gem.of(rig, glass(tint.color()), GolemRigs.LIT);
    GolemRigs.Gem heart = GolemRigs.Gem.of(rig, HEART, GolemRigs.LIT);
    if (core == null || heart == null) {
      rig.close();
      return null;
    }
    rig.reveal();
    return new InfusionRig(rig, heads, tails, core, heart);
  }

  boolean closed() {
    return rig.closed();
  }

  /** Poses the vortex at {@code elapsed} of {@code duration} ticks. */
  void swirl(int elapsed, int duration) {
    rig.reveal();
    double progress = InfusionVortex.progress(elapsed, duration);
    double grow = Math.min(1D, (elapsed + 1D) / 8D);
    double spin = elapsed * 0.2D;
    for (int arm = 0; arm < InfusionVortex.ARMS; arm++) {
      heads[arm].pose(arm(arm, progress, InfusionVortex.angle(elapsed, duration)), HEAD * grow, spin, 1);
      double back = elapsed - TRAIL_TICKS;
      tails[arm].pose(arm(arm, InfusionVortex.progress(back, duration), InfusionVortex.angle(back, duration)),
          TAIL * grow * (back < 0D ? 0D : 1D), -spin, 1);
    }
    Vec3 middle = new Vec3(0D, InfusionVortex.CORE_HEIGHT, 0D);
    double gather = InfusionVortex.phase(progress) == InfusionVortex.Phase.COLLIDE
        ? (progress - InfusionVortex.SWIRL_END) / (1D - InfusionVortex.SWIRL_END) : 0D;
    double swell = InfusionVortex.phase(progress) == InfusionVortex.Phase.LIFT ? 0D
        : Math.min(1D, (progress - InfusionVortex.LIFT_END) / (InfusionVortex.SWIRL_END - InfusionVortex.LIFT_END));
    core.pose(middle, 0.08D + (0.14D * swell) + (0.2D * gather), spin * 0.5D, 1);
    heart.pose(middle, (0.05D * swell) + (0.12D * gather), -spin * 0.7D, 1);
  }

  /** The gems fuse into the heart, which flares and is gone, as a ring of glass runs out over the floor. */
  void fuse() {
    Vec3 middle = new Vec3(0D, InfusionVortex.CORE_HEIGHT, 0D);
    for (int arm = 0; arm < InfusionVortex.ARMS; arm++) {
      heads[arm].pose(middle, 0D, 0D, 2);
      tails[arm].pose(middle, 0D, 0D, 2);
    }
    core.pose(middle, 0.6D, 1.2D, 2);
    heart.pose(middle, 0.34D, -1.2D, 2);
    rig.later(2, () -> {
      core.pose(middle, 0D, 2.4D, END_TICKS);
      heart.pose(middle, 0D, -2.4D, END_TICKS);
    });
    rig.later(END_TICKS + 3, rig::close);
  }

  /** The gems fling out from where they were, sinking and shrinking, and the core goes out. */
  void fizzle(int elapsed, int duration) {
    double progress = InfusionVortex.progress(elapsed, duration);
    double reach = InfusionVortex.scatterRadius(InfusionVortex.radius(progress), 1D);
    double angle = InfusionVortex.angle(elapsed, duration) + 0.6D;
    double sunk = InfusionVortex.height(progress) - 0.5D;
    Vec3 middle = new Vec3(0D, InfusionVortex.CORE_HEIGHT, 0D);
    for (int arm = 0; arm < InfusionVortex.ARMS; arm++) {
      double turn = angle + (Math.PI * 0.5D * arm);
      Vec3 out = new Vec3(Math.cos(turn) * reach, sunk, Math.sin(turn) * reach);
      heads[arm].pose(out, 0D, 1.5D, InfusionVortex.FIZZLE_TICKS);
      tails[arm].pose(out.multiply(0.8D), 0D, -1.5D, InfusionVortex.FIZZLE_TICKS);
    }
    core.pose(middle.add(0D, -0.3D, 0D), 0D, 0D, END_TICKS);
    heart.pose(middle.add(0D, -0.3D, 0D), 0D, 0D, END_TICKS);
    rig.later(InfusionVortex.FIZZLE_TICKS + 1, rig::close);
  }

  void close() {
    rig.close();
  }

  private static Vec3 arm(int arm, double progress, double angle) {
    double turn = angle + (Math.PI * 0.5D * arm);
    double radius = InfusionVortex.radius(progress);
    return new Vec3(Math.cos(turn) * radius, InfusionVortex.height(progress), Math.sin(turn) * radius);
  }

  /** The stained glass nearest {@code tint}. */
  static Id glass(Rgb tint) {
    int best = 0;
    double bestDistance = Double.MAX_VALUE;
    for (int index = 0; index < DYE_COLORS.length; index++) {
      Rgb dye = Rgb.of(DYE_COLORS[index]);
      double r = dye.red() - tint.red();
      double g = dye.green() - tint.green();
      double b = dye.blue() - tint.blue();
      double distance = (2D * r * r) + (4D * g * g) + (3D * b * b);
      if (distance < bestDistance) {
        bestDistance = distance;
        best = index;
      }
    }
    return Id.minecraft(DYES[best] + "_stained_glass");
  }
}
