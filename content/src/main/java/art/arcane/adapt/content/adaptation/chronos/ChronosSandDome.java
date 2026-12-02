package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.fx.ShellRig;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * The Time Bomb's field as display entities, for players whose client does not draw it: a dome of amber glass under
 * hoops of sand strata that turn against each other, over a brass dial on the ground with two sweeping hands.
 */
final class ChronosSandDome {
  private static final int GROW_TICKS = 6;
  private static final int STEP_TICKS = 8;
  private static final double DEGREES_PER_STEP = 7D;
  private static final Id SANDSTONE = Id.minecraft("smooth_sandstone");
  private static final Id SAND = Id.minecraft("sand");
  private static final Id BRASS = Id.minecraft("gold_block");
  private static final Id GLASS = Id.minecraft("yellow_stained_glass");
  private static final Brightness SAND_LIGHT = new Brightness(12, 15);
  private static final Brightness BRASS_LIGHT = new Brightness(15, 15);
  private static final Vec3 CENTRED = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 INNER_END = new Vec3(0D, 0.5D, 0.5D);
  /** Each hoop's elevation in degrees, panel count and height in bands; odd hoops stand in the dial's rig. */
  private static final double[] HOOP_DEGREES = {5D, 21D, 37D, 52D, 66D, 79D};
  private static final int[] HOOP_PANELS = {14, 12, 10, 8, 5, 5};
  private static final double[] HOOP_HEIGHTS = {1D, 0.55D, 0.85D, 0.5D, 0.7D, 0.45D};
  private static final int HOURS = 12;
  /** Ticks the long hand takes to go round, and the short one. */
  private static final double LONG_HAND_TICKS = 60D;
  private static final double SHORT_HAND_TICKS = 720D;
  private static final int PACK_STEP_TICKS = 10;
  private static final Quat INNER_LEAN = Quat.axisAngle(0.48F, 0F, -0.88F, (float) Math.toRadians(14D));

  private final ShellRig strata;
  private final @Nullable ShellRig dial;

  private ChronosSandDome(ShellRig strata, @Nullable ShellRig dial) {
    this.strata = strata;
    this.dial = dial;
  }

  /** The dome at {@code center} for {@code audience}; null when it cannot be shown. */
  static @Nullable ChronosSandDome open(ContentComponent owner, Loc center, double radius, int lifetimeTicks,
                                        Predicate<PlayerRef> audience) {
    Predicate<PlayerRef> plain = (PlayerRef viewer) -> !PackLook.loaded(viewer) && audience.test(viewer);
    DisplayRig shell = DisplayRig.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null, plain);
    if (shell == null) {
      return null;
    }
    ShellRig strata = new ShellRig(shell, radius, 0.05D);
    int skin = strata.group(Vec3.UP, Math.toRadians(DEGREES_PER_STEP) * 0.3D);
    strata.facets(GLASS, 0.05D, skin, SAND_LIGHT, null, null);
    hoops(strata, radius, 0, -1D);
    DisplayRig floor = DisplayRig.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null, plain);
    ShellRig dial = floor == null ? null : dial(floor, radius);
    if (dial != null) {
      hoops(dial, radius, 1, 0.7D);
    }
    strata.twin(sandShells(owner, center, radius, lifetimeTicks, audience), PACK_STEP_TICKS, 0.15D);
    strata.start(GROW_TICKS, STEP_TICKS);
    if (dial != null) {
      dial.start(GROW_TICKS, STEP_TICKS);
    }
    return new ChronosSandDome(strata, dial);
  }

  /**
   * The dome for pack viewers: a shell of sand strata turning one way, a leaning inner one turning the other, and a
   * dial on the ground whose two hands sweep at different rates.
   */
  private static @Nullable PackScene sandShells(ContentComponent owner, Loc center, double radius, int lifetimeTicks,
                                                Predicate<PlayerRef> audience) {
    PackScene scene = PackScene.open(owner, center, radius + 48D, lifetimeTicks, FxKind.FUNCTIONAL, null, 0.6D, audience);
    if (scene == null) {
      return null;
    }
    PackLook sand = PackLook.sized(PackLook.SAND_SMALL, PackLook.SAND, PackLook.SAND_LARGE, radius);
    scene.part(sand, null, Vec3.ZERO, new Vec3(radius, radius, radius), Quat.IDENTITY, Math.toRadians(5D));
    double inner = radius * 0.93D;
    scene.part(sand, null, Vec3.ZERO, new Vec3(inner, inner, inner), INNER_LEAN, Math.toRadians(-3.5D));
    double dial = radius * 0.98D;
    scene.part(PackLook.TIME_DIAL, null, new Vec3(0D, 0.06D, 0D), new Vec3(dial, 1D, dial), Quat.IDENTITY, 0D);
    double longHand = radius * 0.78D;
    scene.part(PackLook.TIME_HAND, null, new Vec3(0D, 0.08D, 0D), new Vec3(longHand, 1D, longHand), Quat.IDENTITY,
        -(Math.PI * 2D * PACK_STEP_TICKS) / LONG_HAND_TICKS);
    double shortHand = radius * 0.5D;
    scene.part(PackLook.TIME_HAND, null, new Vec3(0D, 0.1D, 0D), new Vec3(shortHand, 1D, shortHand), Quat.IDENTITY,
        -(Math.PI * 2D * PACK_STEP_TICKS) / SHORT_HAND_TICKS);
    return scene;
  }

  /** Draws the sand in to the centre over {@code ticks}, then removes it. */
  void collapse(int ticks) {
    strata.collapse(ticks);
    if (dial != null) {
      dial.collapse(ticks);
    }
  }

  void close() {
    strata.close();
    if (dial != null) {
      dial.close();
    }
  }

  /** The hoops of {@code parity} (0 even, 1 odd) on {@code dome}, turning at {@code rate} steps; the even set carries the cap. */
  private static void hoops(ShellRig dome, double radius, int parity, double rate) {
    int turn = dome.group(Vec3.UP, Math.toRadians(DEGREES_PER_STEP) * rate);
    double band = Math.min(1.2D, Math.max(0.35D, radius * 0.11D));
    for (int hoop = parity; hoop < HOOP_DEGREES.length; hoop += 2) {
      double elevation = Math.toRadians(HOOP_DEGREES[hoop]);
      double level = Math.cos(elevation);
      double rise = Math.sin(elevation);
      int panels = HOOP_PANELS[hoop];
      double arc = (Math.PI * 2D * radius * 1.02D * level) / panels;
      Vec3 slab = new Vec3(arc * 1.03D, band * HOOP_HEIGHTS[hoop], 0.12D);
      for (int panel = 0; panel < panels; panel++) {
        double angle = ((Math.PI * 2D * panel) / panels) + (hoop * 0.4D);
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        Vec3 out = new Vec3(level * cos, rise, level * sin);
        Vec3 along = new Vec3(-sin, 0D, cos);
        Vec3 down = new Vec3(rise * cos, -level, rise * sin);
        dome.block(parity == 0 ? SANDSTONE : SAND, out.multiply(1.02D), DisplayRig.basis(along, down, out), slab, CENTRED,
            turn, SAND_LIGHT);
      }
    }
    if (parity == 0) {
      double cap = Math.max(0.4D, radius * 0.16D);
      dome.block(SANDSTONE, Vec3.UP.multiply(1.02D), Quat.IDENTITY, new Vec3(cap, 0.12D, cap), CENTRED, turn, SAND_LIGHT);
    }
  }

  private static ShellRig dial(DisplayRig rig, double radius) {
    ShellRig dial = new ShellRig(rig, radius, 0.05D);
    int still = dial.group(Vec3.UP, 0D);
    int longHand = dial.group(Vec3.UP, -(Math.PI * 2D * STEP_TICKS) / LONG_HAND_TICKS);
    int shortHand = dial.group(Vec3.UP, -(Math.PI * 2D * STEP_TICKS) / SHORT_HAND_TICKS);
    double lift = 0.07D / radius;
    for (int hour = 0; hour < HOURS; hour++) {
      double angle = (Math.PI * 2D * hour) / HOURS;
      Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
      Vec3 across = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
      boolean quarter = hour % 3 == 0;
      Vec3 mark = new Vec3(radius * (quarter ? 0.2D : 0.12D), 0.05D, quarter ? 0.2D : 0.12D);
      dial.block(BRASS, out.multiply(quarter ? 0.86D : 0.9D).add(0D, lift, 0D), DisplayRig.basis(out, Vec3.UP, across),
          mark, CENTRED, still, BRASS_LIGHT);
    }
    Vec3 east = new Vec3(1D, 0D, 0D);
    Vec3 north = new Vec3(0D, 0D, -1D);
    dial.block(BRASS, east.multiply(0.06D).add(0D, lift * 1.6D, 0D), Quat.IDENTITY,
        new Vec3(radius * 0.72D, 0.06D, 0.14D), INNER_END, longHand, BRASS_LIGHT);
    dial.block(BRASS, north.multiply(0.06D).add(0D, lift * 2.2D, 0D), DisplayRig.basis(north, Vec3.UP, east),
        new Vec3(radius * 0.46D, 0.06D, 0.2D), INNER_END, shortHand, BRASS_LIGHT);
    double hub = Math.max(0.3D, radius * 0.06D);
    dial.block(BRASS, new Vec3(0D, lift, 0D), Quat.IDENTITY, new Vec3(hub, 0.16D, hub), new Vec3(0.5D, 0D, 0.5D), still,
        BRASS_LIGHT);
    return dial;
  }
}
