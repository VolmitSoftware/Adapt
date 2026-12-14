package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.golem.GolemRings;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A placed Dormant Golem opening: the closed statue stands in the cell the block was placed in from the tick the
 * placement is cancelled, lands, rattles twice and bursts into plates that fly out and fall away from the golem, which
 * has stood inside it at its full size all along. A void core rattles once and caves in on nothing.
 */
final class DeployRite {
  private static final double REACH = 48D;
  private static final int STEP = PackBeats.STEP;
  private static final int LIFETIME = 60;
  private static final Vec3 WHOLE = new Vec3(1D, 1D, 1D);
  private static final Vec3 LANDED = new Vec3(1.04D, 0.92D, 1.04D);
  private static final int LANDING = 2;
  private static final int LANDED_BACK = 4;
  private static final int ROCK_A = 6;
  private static final int ROCK_B = 8;
  private static final int REST = 10;
  private static final int VOID_REST = 8;
  private static final double ROCK = 4D;
  static final int BURST = 4;
  static final int FALL = 12;
  static final int CHIME = 8;
  private static final int CAVE = 8;
  private static final int CAVE_BREAK = 3;
  private static final PackPlates.Slab INSET_SIDE = new PackPlates.Slab(0.42D, 0.04D, 0D, 0D, 0.84D);
  private static final PackPlates.Slab INSET_LID = new PackPlates.Slab(0D, 0.85D, 0D, 0D, 0.84D);
  private static final Id DEEPSLATE_BREAK = Id.minecraft("block.deepslate.break");
  private static final double BURST_OUT = 1.1D;
  private static final double BURST_TIP = 35D;
  private static final double BURST_LIFT = 0.15D;
  private static final double FALLEN_TIP = 55D;
  private static final double FALLEN_LIFT = -0.25D;
  private static final double LID_FLIGHT = 1.45D;
  private static final double CAVED_OUT = 0.15D;
  private static final double CAVED_TIP = -80D;
  private static final double CAVED_LID = 0.3D;

  private final ContentComponent owner;
  private final PlayerRef player;
  private final GolemBody body;
  private final Loc cell;
  private final Id plate;
  private final @Nullable DisplayRig rig;
  private final DisplayRef[] sides;
  private final @Nullable DisplayRef lid;
  private final @Nullable DisplayRef cube;
  private final Quat facing;

  private DeployRite(ContentComponent owner, PlayerRef player, GolemBody body, Loc cell, Id plate, @Nullable DisplayRig rig,
                     DisplayRef[] sides, @Nullable DisplayRef lid, @Nullable DisplayRef cube, Quat facing) {
    this.owner = owner;
    this.player = player;
    this.body = body;
    this.cell = cell;
    this.plate = plate;
    this.rig = rig;
    this.sides = sides;
    this.lid = lid;
    this.cube = cube;
    this.facing = facing;
  }

  /** The closed statue standing in {@code cell} at once, facing the way {@code yaw} looks; shows nothing when effects are off. */
  static DeployRite open(ContentComponent owner, PlayerRef player, GolemBody body, Id plate, Loc cell, double yaw) {
    Loc anchor = cell.withRotation(0F, 0F);
    Quat facing = PackPlates.facing(-yaw);
    DisplayRig rig = StasisFx.displaysAllowed()
        ? DisplayRig.open(owner, anchor, REACH, LIFETIME, FxKind.AESTHETIC, player, GolemRigs::everyone) : null;
    DisplayRef[] sides = new DisplayRef[4];
    if (rig == null) {
      return new DeployRite(owner, player, body, anchor, plate, null, sides, null, null, facing);
    }
    DisplayRef cube = rig.block(PackRite.cubeBlock(plate), PackPlates.cube(facing), null);
    if (cube == null) {
      cube = rig.block(plate, PackPlates.cube(facing), null);
    }
    for (int face = 0; face < sides.length; face++) {
      sides[face] = rig.block(plate, PackPlates.side(face, INSET_SIDE), null);
    }
    DisplayRef lid = rig.block(plate, PackPlates.lid(INSET_LID), null);
    if (cube == null || lid == null || sides[0] == null || sides[1] == null || sides[2] == null || sides[3] == null) {
      rig.close();
      return new DeployRite(owner, player, body, anchor, plate, null, new DisplayRef[4], null, null, facing);
    }
    rig.reveal();
    return new DeployRite(owner, player, body, anchor, plate, rig, sides, lid, cube, facing);
  }

  /** The awakened golem inside: the statue lands, rattles and bursts open round it; its AI resumes at the burst. */
  void wake(MobRef golem) {
    if (rig == null) {
      StasisFx.sound(owner, cell, player, Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.6D, 1.2D);
      return;
    }
    boolean aware = golem.isAware();
    golem.setAware(false);
    // The statue's parts reach players a tick after they spawn; the golem stays seen until the cube stands round it.
    rig.later(1, () -> {
      if (golem.isValid()) {
        StasisFx.onEntity(golem, () -> golem.setInvisible(true));
      }
    });
    RigTimeline shut = landing(REST);
    shut.at(ROCK_A + STEP, () -> StasisFx.sound(owner, cell, player, StasisFx.hit(body), 0.7D, 1.2D));
    shut.at(ROCK_B + STEP, () -> StasisFx.sound(owner, cell, player, StasisFx.hit(body), 0.7D, 1.4D));
    shut.at(REST + STEP, () -> burst(shut, golem, aware));
    shut.start();
  }

  /** The core held nothing: the statue lands, rattles once and caves in, smoking. */
  void crumble() {
    if (rig == null) {
      smoke();
      StasisFx.sound(owner, cell, player, DEEPSLATE_BREAK, 0.4D, 1.5D);
      return;
    }
    RigTimeline shut = landing(VOID_REST);
    shut.at(ROCK_A + STEP, () -> StasisFx.sound(owner, cell, player, StasisFx.hit(body), 0.7D, 1.0D));
    shut.at(VOID_REST + STEP, () -> cave(shut));
    shut.start();
  }

  /** Removes the statue at once, for an awakening that failed before the golem stood. */
  void cancel() {
    if (rig != null) {
      rig.close();
    }
  }

  /** The cube landing and rocking; {@code rest} is where it settles, with one rock for a void core and two otherwise. */
  private RigTimeline landing(int rest) {
    boolean twice = rest > ROCK_B;
    RigTimeline shut = RigTimeline.on(rig, STEP).length(rest + STEP);
    shut.motion(cube, (int tick) -> PackPlates.cube(landed(tick), facing, rock(tick, twice)));
    return shut;
  }

  static Vec3 landed(int tick) {
    if (tick <= LANDING) {
      return lerp(WHOLE, LANDED, Ease.OUT_QUAD.apply(tick / (double) LANDING));
    }
    return lerp(LANDED, WHOLE, Ease.OUT_QUAD.apply((tick - LANDING) / (double) (LANDED_BACK - LANDING)));
  }

  static double rock(int tick, boolean twice) {
    if (tick <= LANDED_BACK) {
      return 0D;
    }
    if (tick <= ROCK_A) {
      return ROCK * Ease.IN_OUT_SINE.apply((tick - LANDED_BACK) / (double) (ROCK_A - LANDED_BACK));
    }
    if (!twice) {
      return ROCK * (1D - Ease.IN_OUT_SINE.apply((tick - ROCK_A) / (double) (VOID_REST - ROCK_A)));
    }
    if (tick <= ROCK_B) {
      return ROCK - (2D * ROCK * Ease.IN_OUT_SINE.apply((tick - ROCK_A) / (double) (ROCK_B - ROCK_A)));
    }
    return -ROCK * (1D - Ease.IN_OUT_SINE.apply((tick - ROCK_B) / (double) (REST - ROCK_B)));
  }

  private void burst(RigTimeline shut, MobRef golem, boolean aware) {
    breakOut(burstSide(STEP), burstLid(STEP));
    if (golem.isValid()) {
      golem.setInvisible(false);
      golem.setAware(aware);
      Loc eyes = player.isOnline() ? player.eyeLocation() : null;
      if (eyes != null && eyes.sameWorld(golem.location())) {
        golem.lookAt(eyes);
      }
    }
    StasisFx.sound(owner, cell, player, Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.6D, 1.2D);
    GolemRings.edge(owner, cell, player);
    RigTimeline open = RigTimeline.on(rig, STEP).length(FALL - STEP);
    for (int face = 0; face < sides.length; face++) {
      int side = face;
      open.motion(sides[face], (int tick) -> PackPlates.side(side, burstSide(tick + STEP)));
    }
    open.motion(lid, (int tick) -> PackPlates.lid(burstLid(tick + STEP)));
    open.at(CHIME - STEP, () -> StasisFx.sound(owner, cell, player, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6D, 1.0D));
    shut.cancelInto(open);
  }

  static PackPlates.Slab burstSide(int tick) {
    if (tick <= BURST) {
      double share = Ease.OUT_CUBIC.apply(tick / (double) BURST);
      return new PackPlates.Slab(PackPlates.FACE + ((BURST_OUT - PackPlates.FACE) * share), BURST_LIFT * share, 0D,
          BURST_TIP * share, 1D);
    }
    double share = Ease.IN_QUAD.apply((tick - BURST) / (double) (FALL - BURST));
    return new PackPlates.Slab(BURST_OUT, BURST_LIFT + ((FALLEN_LIFT - BURST_LIFT) * share), 0D,
        BURST_TIP + ((FALLEN_TIP - BURST_TIP) * share), 1D - share);
  }

  static PackPlates.Slab burstLid(int tick) {
    if (tick <= BURST) {
      double share = Ease.OUT_CUBIC.apply(tick / (double) BURST);
      return new PackPlates.Slab(0D, PackPlates.TOP + ((LID_FLIGHT - PackPlates.TOP) * share), 0D, BURST_TIP * share, 1D);
    }
    double share = Ease.IN_QUAD.apply((tick - BURST) / (double) (FALL - BURST));
    return new PackPlates.Slab(0D, LID_FLIGHT + ((FALLEN_LIFT - LID_FLIGHT) * share), 0D,
        BURST_TIP + ((FALLEN_TIP - BURST_TIP) * share), 1D - share);
  }

  private void cave(RigTimeline shut) {
    breakOut(caveSide(STEP), caveLid(STEP));
    smoke();
    RigTimeline in = RigTimeline.on(rig, STEP).length(CAVE - STEP);
    for (int face = 0; face < sides.length; face++) {
      int side = face;
      in.motion(sides[face], (int tick) -> PackPlates.side(side, caveSide(tick + STEP)));
    }
    in.motion(lid, (int tick) -> PackPlates.lid(caveLid(tick + STEP)));
    in.at(CAVE_BREAK - STEP, () -> StasisFx.sound(owner, cell, player, DEEPSLATE_BREAK, 0.4D, 1.5D));
    shut.cancelInto(in);
  }

  static PackPlates.Slab caveSide(int tick) {
    double share = Ease.IN_QUAD.apply(tick / (double) CAVE);
    return new PackPlates.Slab(PackPlates.FACE + ((CAVED_OUT - PackPlates.FACE) * share), 0D, 0D, CAVED_TIP * share,
        1D - share);
  }

  static PackPlates.Slab caveLid(int tick) {
    double share = Ease.IN_QUAD.apply(tick / (double) CAVE);
    return new PackPlates.Slab(0D, PackPlates.TOP + ((CAVED_LID - PackPlates.TOP) * share), 0D, 0D, 1D - share);
  }

  /**
   * The cube vanishes off the plates that waited inside it, small enough that its rocking never shows them, and they
   * start out on this very tick. A part posed on two ticks in a row can have both reach a client at once, so the
   * plates are never snapped here, only eased.
   */
  private void breakOut(PackPlates.Slab side, PackPlates.Slab top) {
    rig.pose(cube, PackPlates.hidden(), 0);
    for (int face = 0; face < sides.length; face++) {
      rig.pose(sides[face], PackPlates.side(face, side), STEP);
    }
    rig.pose(lid, PackPlates.lid(top), STEP);
  }

  private void smoke() {
    Fx.now(owner, cell.add(0D, 0.5D, 0D), FxPriority.AMBIENT, FxKind.FUNCTIONAL, player)
        .particle(Particles.SMOKE, 6, 0D, 0D, 0D, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.5F, 1.4F);
  }

  private static Vec3 lerp(Vec3 from, Vec3 to, double share) {
    return from.add(to.subtract(from).multiply(share));
  }
}
