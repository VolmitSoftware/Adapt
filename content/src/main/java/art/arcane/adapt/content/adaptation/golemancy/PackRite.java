package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.golem.GolemRings;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.reveal.RevealService;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * The statue closing round a golem as Stasis packs it, built from display entities every client eases between keys.
 * Four side plates and a lid of the body's block gather round the golem, pull out and slam into one cube on its
 * footprint; the golem goes inside it, the cube settles and stays shut until the pack is saved, then shrinks and flies
 * to the owner, and the packed item enters their inventory as it reaches them. An interrupted gather or a
 * failed save drops the plates away from the golem instead.
 *
 * <p>Each phase is its own timeline on one rig. A part that must change at once, the plates for the cube, is snapped
 * between two timelines, so no eased pose is ever sent for it on the same tick.
 */
final class PackRite implements PackShow {
  private static final double REACH = 48D;
  private static final double DELIVER_REACH = 24D;
  private static final int HOLD_CAP = 200;
  private static final int SEAL_GUARD = 40;
  private static final int STEP = PackBeats.STEP;
  private static final Vec3 CENTRE = new Vec3(0D, 0.5D, 0D);
  private static final Vec3 LIFTED = new Vec3(0D, 0.9D, 0D);
  static final Vec3 STAMPED = new Vec3(1.1D, 1.1D, 1.1D);
  private static final Vec3 SQUASHED = new Vec3(1.07D, 0.86D, 1.07D);
  private static final Vec3 WHOLE = new Vec3(1D, 1D, 1D);
  private static final Ease SETTLE_BACK = Ease.outBack(2.7D);
  private static final double LIFTED_SIZE = 0.6D;
  static final double CARRIED = 0.2D;
  static final int VANISH = 3;
  private static final double ARC_HEIGHT = 0.6D;
  private static final double AHEAD = 0.6D;
  private static final double BELOW_EYES = 0.4D;
  private static final double RISE_HEIGHT = 3D;

  enum Ending {
    /** The item flies to the owner standing by. */
    CARRY,
    /** The cube rises out of sight; the owner recalled the golem from afar. */
    RECALL,
    /** The cube rises out of sight with no item to hand over; the golem has moved on inside it. */
    DEPART
  }

  private enum Stage {
    READY, GATHER, COMMITTED, SEALED, OPENING, DONE
  }

  private final ContentComponent owner;
  private final PlayerRef player;
  private final MobRef golem;
  private final GolemBody body;
  private final PackBeats beats;
  private final Ending ending;
  private final Loc anchor;
  private final DisplayRig rig;
  private final DisplayRef[] sides;
  private final DisplayRef lid;
  private final DisplayRef cube;
  private final Quat facing;
  private final int ownerSide;
  private final Id plate;
  private final StasisRings rings;
  private final CompletableFuture<Void> sealed = new CompletableFuture<>();
  private volatile boolean committed;
  private volatile Stage stage = Stage.READY;
  private volatile @Nullable Runnable next;
  private @Nullable RigTimeline closing;
  private @Nullable RigTimeline settle;

  private PackRite(ContentComponent owner, PlayerRef player, MobRef golem, GolemBody body, PackBeats beats, Ending ending,
                   Loc anchor, DisplayRig rig, DisplayRef[] sides, DisplayRef lid, DisplayRef cube, Quat facing,
                   int ownerSide, Id plate, int lifetime) {
    this.owner = owner;
    this.player = player;
    this.golem = golem;
    this.body = body;
    this.beats = beats;
    this.ending = ending;
    this.anchor = anchor;
    this.rig = rig;
    this.sides = sides;
    this.lid = lid;
    this.cube = cube;
    this.facing = facing;
    this.ownerSide = ownerSide;
    this.plate = plate;
    this.rings = StasisRings.ground(owner, golem, anchor, player, beats, lifetime, () -> committed);
  }

  /** The statue for {@code golem}, or the bare pack when the server or the owner shows no effects. */
  static PackShow open(ContentComponent owner, PlayerRef player, MobRef golem, GolemBody body, PackBeats beats, Ending ending) {
    Loc at = golem.location();
    Id plate = GolemItems.dormantBlock(body, golem.weatheringStage(), false);
    if (!StasisFx.displaysAllowed()) {
      return new BarePack(owner, player, at, plate);
    }
    Loc anchor = at.withRotation(0F, 0F);
    int lifetime = lifetime(beats);
    DisplayRig rig = DisplayRig.open(owner, anchor, REACH, lifetime, FxKind.AESTHETIC, player, GolemRigs::everyone);
    if (rig == null) {
      return new BarePack(owner, player, at, plate);
    }
    double towardOwner = -yawTo(at, player.location());
    int ownerSide = Math.floorMod((int) Math.round(towardOwner / 90D), 4);
    DisplayRef[] sides = new DisplayRef[4];
    for (int face = 0; face < sides.length; face++) {
      sides[face] = rig.block(plate, PackPlates.side(face, PackPlates.gatherSide(beats, face, 0, face == ownerSide)), null);
    }
    DisplayRef lid = rig.block(plate, PackPlates.lid(PackPlates.gatherLid(beats, 0)), null);
    Quat facing = PackPlates.facing(towardOwner);
    DisplayRef cube = rig.block(cubeBlock(plate), PackPlates.hidden(), null);
    if (cube == null) {
      cube = rig.block(plate, PackPlates.hidden(), null);
    }
    if (lid == null || cube == null || sides[0] == null || sides[1] == null || sides[2] == null || sides[3] == null) {
      rig.close();
      return new BarePack(owner, player, at, plate);
    }
    return new PackRite(owner, player, golem, body, beats, ending, anchor, rig, sides, lid, cube, facing, ownerSide, plate,
        lifetime);
  }

  /** Ticks the rig may live: the close, the settle, the longest save it waits for, and the way out. */
  static int lifetime(PackBeats beats) {
    return beats.swap() + PackBeats.SETTLE + 1 + HOLD_CAP + Math.max(PackBeats.LIFT + PackBeats.ARC, PackBeats.RISE) + STEP + 10;
  }

  /** The statue block of the body where the platform registers it, so its face shows; the plain block elsewhere. */
  static Id cubeBlock(Id plate) {
    if (!Declarations.registered()) {
      return plate;
    }
    CustomBlock.Definition<CustomBlock.Plain> statue = GolemancyDeclarations.statueOf(plate);
    return statue == null ? plate : statue.id();
  }

  /** Minecraft's yaw from {@code from} looking at {@code to}. */
  static double yawTo(Loc from, @Nullable Loc to) {
    if (to == null || !from.sameWorld(to)) {
      return from.yaw();
    }
    return Math.toDegrees(Math.atan2(-(to.x() - from.x()), to.z() - from.z()));
  }

  @Override
  public void start() {
    if (stage != Stage.READY) {
      return;
    }
    stage = Stage.GATHER;
    StasisFx.sound(owner, anchor, player, Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.6D, 0.8D);
    RigTimeline gather = RigTimeline.on(rig, STEP).length(beats.swap()).follow(golem);
    for (int face = 0; face < sides.length; face++) {
      int side = face;
      boolean rises = face == ownerSide;
      gather.motion(sides[face], (int tick) -> PackPlates.side(side, PackPlates.gatherSide(beats, side, tick, rises)));
    }
    gather.motion(lid, (int tick) -> PackPlates.lid(PackPlates.gatherLid(beats, tick)));
    if (beats.channelled()) {
      gather.hold(beats.commit(), () -> committed);
    }
    for (int face = 0; face < sides.length; face++) {
      double pitch = 0.9D + (0.4D * face / (sides.length - 1));
      int landed = beats.channelled() ? Math.min(beats.landed(face), beats.commit()) : beats.landed(face);
      boolean first = face == 0;
      gather.at(landed, () -> {
        StasisFx.sound(owner, anchor, player, StasisFx.place(body), 0.8D, pitch);
        if (first) {
          GolemancyRuntime.reveal().ifPresent((RevealService reveal) -> reveal.veil(golem.uuid(), player));
        }
      });
    }
    gather.at(beats.swap(), this::seal);
    closing = gather;
    rings.start();
    gather.start();
  }

  @Override
  public void commit() {
    committed = true;
    if (stage != Stage.GATHER) {
      return;
    }
    stage = Stage.COMMITTED;
    int guard = beats.swap() - beats.commit() + SEAL_GUARD;
    if (!AdaptApi.scheduler().runAt(anchor, () -> sealed.complete(null), guard)) {
      sealed.complete(null);
    }
  }

  @Override
  public CompletionStage<Void> sealed() {
    return sealed;
  }

  @Override
  public void abort() {
    StasisFx.onRegion(anchor, () -> {
      if (stage == Stage.GATHER || stage == Stage.READY) {
        dropGather();
      }
      unveil();
      sealed.complete(null);
    }, () -> sealed.complete(null));
  }

  /** The gather breaks where it stands: the ring widens away and the plates fall from the golem. */
  private void dropGather() {
    stage = Stage.DONE;
    int tick = closing == null ? 0 : closing.tick();
    rings.abort(tick);
    StasisFx.sound(owner, anchor, player, Sounds.BLOCK_AMETHYST_BLOCK_BREAK, 0.4D, 0.7D);
    PackPlates.Slab[] from = new PackPlates.Slab[sides.length];
    for (int face = 0; face < sides.length; face++) {
      from[face] = PackPlates.gatherSide(beats, face, tick, face == ownerSide);
    }
    fall(closing, from, PackPlates.gatherLid(beats, tick));
  }

  @Override
  public void packed(Runnable deliver) {
    StasisFx.onRegion(anchor, () -> {
      if (stage != Stage.SEALED || rig.closed() || !reachable()) {
        handOver(deliver);
        return;
      }
      stage = Stage.DONE;
      next = () -> handOff(flight(deliver));
    }, () -> {
      StasisFx.pickup(owner, player);
      deliver.run();
    });
  }

  @Override
  public void failed() {
    StasisFx.onRegion(anchor, () -> {
      sealed.complete(null);
      unveil();
      if (golem.isValid()) {
        StasisFx.onEntity(golem, () -> golem.setInvisible(false));
      }
      if (stage == Stage.GATHER || stage == Stage.COMMITTED || stage == Stage.READY) {
        dropGather();
        return;
      }
      if (stage == Stage.SEALED) {
        stage = Stage.OPENING;
        next = this::openUp;
      }
    }, () -> sealed.complete(null));
  }

  /** The plates meet: they become one cube with the golem hidden inside, which squashes and settles. */
  private void seal() {
    if (stage != Stage.COMMITTED && stage != Stage.GATHER) {
      return;
    }
    stage = Stage.SEALED;
    for (DisplayRef side : sides) {
      rig.pose(side, PackPlates.hidden(), 0);
    }
    rig.pose(lid, PackPlates.hidden(), 0);
    rig.pose(cube, PackPlates.cube(STAMPED, facing, 0D), 0);
    if (golem.isValid()) {
      StasisFx.onEntity(golem, () -> golem.setInvisible(true));
    }
    StasisFx.sound(owner, anchor, player, StasisFx.place(body), 1D, 0.7D);
    StasisFx.sound(owner, anchor, player, Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.5D, 1.4D);
    StasisFx.crack(owner, anchor, player, plate);
    rings.sealed();
    GolemRings.edge(owner, anchor, player);
    RigTimeline shut = RigTimeline.on(rig, STEP).length(PackBeats.SETTLE + 1);
    shut.motion(cube, (int tick) -> PackPlates.cube(settled(tick), facing, 0D));
    shut.hold(PackBeats.SETTLE, () -> next != null);
    shut.at(PackBeats.SETTLE + 1, () -> {
      Runnable go = next;
      if (go != null) {
        go.run();
      }
    });
    settle = shut;
    if (closing != null) {
      closing.cancelInto(shut);
    } else {
      shut.start();
    }
    sealed.complete(null);
  }

  /** The cube's size at {@code tick} of the settle: stamped a touch large by the slam, a quick squash and a springy return. */
  static Vec3 settled(int tick) {
    if (tick <= PackBeats.SQUASH) {
      return lerp(STAMPED, SQUASHED, Ease.OUT_QUAD.apply(tick / (double) PackBeats.SQUASH));
    }
    double share = (tick - PackBeats.SQUASH) / (double) (PackBeats.SETTLE - PackBeats.SQUASH);
    return lerp(SQUASHED, WHOLE, SETTLE_BACK.curve(Math.min(1D, share)));
  }

  /**
   * The cube lifts and shrinks, then arcs to a point just in front of and below the owner's eyes, shrinking to the size
   * of an item on the way so it never looks larger than it stood, and is gone over the last ticks as it arrives.
   */
  private RigTimeline flight(Runnable deliver) {
    int arrive = PackBeats.LIFT + PackBeats.ARC;
    Vec3[] target = {inFront(LIFTED)};
    RigTimeline flight = RigTimeline.on(rig, 1).length(arrive);
    flight.motion(cube, (int tick) -> {
      if (tick <= PackBeats.LIFT) {
        double share = Ease.OUT_CUBIC.apply(tick / (double) PackBeats.LIFT);
        return PackPlates.held(lerp(CENTRE, LIFTED, share), 1D + ((LIFTED_SIZE - 1D) * share), facing, 0D);
      }
      if (reachable()) {
        target[0] = inFront(target[0]);
      }
      double share = Math.min(1D, (tick - PackBeats.LIFT) / (double) PackBeats.ARC);
      Vec3 at = lerp(LIFTED, target[0], Ease.IN_QUAD.apply(share)).add(0D, ARC_HEIGHT * Math.sin(Math.PI * share), 0D);
      return PackPlates.held(at, carried(share) * Math.min(1D, (arrive - tick) / (double) VANISH), facing, 0D);
    });
    flight.at(arrive, () -> {
      StasisFx.pickup(owner, player);
      deliver.run();
    });
    return flight;
  }

  /** The cube's size {@code share} of the way along its arc: down to an item's size by two thirds of the way. */
  static double carried(double share) {
    return LIFTED_SIZE + ((CARRIED - LIFTED_SIZE) * Ease.OUT_QUAD.apply(Math.min(1D, share * 1.5D)));
  }

  /** The owner cannot watch the item come: it arrives at once and the closed cube rises away by itself. */
  private void handOver(Runnable deliver) {
    try {
      if (ending != Ending.DEPART) {
        StasisFx.pickup(owner, player);
      }
    } finally {
      deliver.run();
    }
    if (stage == Stage.SEALED && !rig.closed()) {
      stage = Stage.DONE;
      next = () -> {
        RigTimeline away = RigTimeline.on(rig, 1).length(PackBeats.RISE + STEP);
        away.motion(cube, (int tick) -> {
          double share = Math.min(1D, tick / (double) PackBeats.RISE);
          Vec3 at = CENTRE.add(0D, RISE_HEIGHT * Ease.IN_OUT_SINE.apply(share), 0D);
          return PackPlates.held(at, 1D - Ease.IN_QUAD.apply(share), facing, 180D * share);
        });
        handOff(away);
      };
    } else if (stage != Stage.OPENING) {
      stage = Stage.DONE;
    }
  }

  /** The save failed: the cube is plates again and they fall away from the restored golem. */
  private void openUp() {
    rig.pose(cube, PackPlates.hidden(), 0);
    PackPlates.Slab[] from = new PackPlates.Slab[sides.length];
    for (int face = 0; face < sides.length; face++) {
      from[face] = new PackPlates.Slab(PackPlates.FACE, 0D, 0D, 0D, 1D);
      rig.pose(sides[face], PackPlates.side(face, from[face]), 0);
    }
    PackPlates.Slab top = new PackPlates.Slab(0D, PackPlates.TOP, 0D, 0D, 1D);
    rig.pose(lid, PackPlates.lid(top), 0);
    StasisFx.sound(owner, anchor, player, Sounds.BLOCK_AMETHYST_BLOCK_BREAK, 0.4D, 0.7D);
    stage = Stage.DONE;
    fall(settle, from, top);
  }

  /** The plates tip outward and shrink, last arrived first, one tick apart. */
  private void fall(@Nullable RigTimeline from, PackPlates.Slab[] slabs, PackPlates.Slab top) {
    int last = sides.length;
    RigTimeline fall = RigTimeline.on(rig, STEP).length(last + PackPlates.ABORT_TICKS);
    for (int face = 0; face < sides.length; face++) {
      int side = face;
      int delay = sides.length - 1 - face;
      PackPlates.Slab slab = slabs[face];
      fall.motion(sides[face], (int tick) -> PackPlates.side(side, PackPlates.abort(slab, delay, tick)));
    }
    fall.motion(lid, (int tick) -> PackPlates.lid(PackPlates.abort(top, last, tick)));
    if (from != null) {
      from.cancelInto(fall);
    } else {
      fall.start();
    }
  }

  private void unveil() {
    GolemancyRuntime.reveal().ifPresent((RevealService reveal) -> reveal.unveil(golem.uuid(), player));
  }

  private void handOff(RigTimeline out) {
    if (settle != null) {
      settle.cancelInto(out);
    } else {
      out.start();
    }
  }

  private boolean reachable() {
    if (ending != Ending.CARRY || !player.isOnline() || !player.isValid()) {
      return false;
    }
    Loc at = player.location();
    return at != null && anchor.sameWorld(at) && at.distanceSquared(anchor) <= DELIVER_REACH * DELIVER_REACH;
  }

  /**
   * Where the item ends, from the anchor: a little in front of the owner's eyes toward the statue and below them, or
   * {@code last} once they cannot be read.
   */
  private Vec3 inFront(Vec3 last) {
    Loc eyes = player.isOnline() ? player.eyeLocation() : null;
    if (eyes == null || !anchor.sameWorld(eyes)) {
      return last;
    }
    double dx = anchor.x() - eyes.x();
    double dz = anchor.z() - eyes.z();
    double across = Math.sqrt((dx * dx) + (dz * dz));
    if (across < AHEAD) {
      double yaw = Math.toRadians(eyes.yaw());
      dx = -Math.sin(yaw);
      dz = Math.cos(yaw);
      across = 1D;
    }
    Vec3 ahead = new Vec3(dx / across, 0D, dz / across).multiply(AHEAD);
    return eyes.position().add(ahead).add(0D, -BELOW_EYES, 0D).subtract(anchor.position());
  }

  private static Vec3 lerp(Vec3 from, Vec3 to, double share) {
    return from.add(to.subtract(from).multiply(share));
  }
}
