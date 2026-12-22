package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.fx.SigilRig;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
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
import java.util.function.Function;

/** Rift's named cues, its two own particles, and the one call every Rift effect goes through. */
public final class RiftCues {
  public static final Id VOID_SHELL = cue("void_shell");
  public static final Id ACCESS_TEAR = cue("access_tear");
  public static final Id POCKET = cue("pocket");
  public static final Id GATE = cue("gate");
  public static final Id GATE_CHANNEL = cue("gate_channel");
  public static final Id GATE_CHARGE = cue("gate_charge");
  public static final Id GATE_CHARGE_END = cue("gate_charge_end");
  public static final Id GATE_FLOOR = cue("gate_floor");
  public static final Id BLINK = cue("blink");
  public static final Id BLINK_FIZZLE = cue("blink_fizzle");
  public static final Id ARRIVAL = cue("arrival");
  public static final Id TETHER = cue("tether");
  public static final Id MAGNET = cue("magnet");
  public static final Id VOID_ESCAPE = cue("void_escape");
  public static final Id CONDUIT = cue("conduit");
  public static final Id TEAR = cue("tear");
  public static final Id DESCENT = cue("descent");
  public static final Id VISAGE = cue("visage");
  public static final Id PEARL_BANK = cue("pearl_bank");
  public static final Id ANCHOR = cue("anchor");
  public static final Id CHORUS_ORCHARD = cue("chorus_orchard");
  public static final Id WAYSTONE = cue("waystone");
  public static final Id TAGLOCK_MARK = cue("taglock_mark");
  public static final Id TAGLOCK_BIND = cue("taglock_bind");
  public static final Id TAGLOCK_SHOCK = cue("taglock_shock");
  public static final Id ACCESS_BIND = cue("access_bind");
  public static final Id ACCESS_OPEN = cue("access_open");
  public static final Id DESCENT_WAKE = cue("descent_wake");
  public static final Id GLASS_SHATTER = cue("glass_shatter");
  public static final Id CRYSTAL_BREAK = cue("crystal_break");
  public static final Id BLINKSTRIDER = cue("blinkstrider");
  public static final List<Id> ALL = List.of(VOID_SHELL, ACCESS_TEAR, POCKET, GATE, GATE_CHANNEL, GATE_CHARGE, GATE_CHARGE_END,
      GATE_FLOOR, BLINK, BLINK_FIZZLE,
      ARRIVAL, TETHER, MAGNET, VOID_ESCAPE, CONDUIT, TEAR, DESCENT, VISAGE, PEARL_BANK, ANCHOR, CHORUS_ORCHARD,
      WAYSTONE, TAGLOCK_MARK, TAGLOCK_BIND, TAGLOCK_SHOCK, ACCESS_BIND, ACCESS_OPEN, DESCENT_WAKE, GLASS_SHATTER,
      CRYSTAL_BREAK, BLINKSTRIDER);

  public static final ParticleSpec RIFT_SHARD = ParticleSpec.of(Id.adapt("rift_shard"));
  public static final ParticleSpec VOID_MOTE = ParticleSpec.of(Id.adapt("void_mote"));

  public static final Id GATE_LAYER = Id.adapt("screen/gate_channel");
  public static final Id ANCHOR_CHANNEL = Id.adapt("rift/anchors");

  /** The cues of the pair abilities Rift leads, one per ability, named after it. */
  public static final List<Id> PAIRS = names("anchor_rift", "anchor_rift_dive",
      "beat_the_bounds", "bleeding_pull", "blink_bulwark", "blink_bulwark_trail", "blink_burrow", "blink_draw", "blink_jab",
      "blink_jab_punch", "burrowing_pearl", "chorus_escape", "conduit_crafter", "cornered_void",
      "crater_clod", "crater_landing", "deep_blink", "earthbound_pearl", "far_glance", "hatchet_door", "horizon_leap",
      "lapis_rift", "left_behind", "molten_rebound", "mortar_mark", "next_in_line", "orb_rift", "ore_taglock", "ore_taglock_strike", "pack_step",
      "parting_cut", "pet_anchor", "petrified_escape", "phase_dodge", "predator_blink",
      "remote_cargo", "retinue_rift", "rift_wall", "running_blink", "salvage_portkey", "second_hand", "servant_gate", "shortcut_through_hell",
      "sky_footing", "skywalk", "slingshot_blink", "slip_through", "slow_drip", "splitting_arrival", "stepping_between", "surface_shift", "surface_shift_breach", "taglock_swap", "taken_back", "through_cut",
      "trail_pearl", "true_pour", "void_fade", "void_fade_reveal", "void_rations", "waystone_arrival");

  private static final Id SHARD_BLOCK = Id.minecraft("crying_obsidian");
  private static final Id VOID_GLASS = Id.minecraft("purple_stained_glass");
  private static final Id TEAR_EDGE = Id.minecraft("amethyst_block");
  private static final Id DIRT = Id.minecraft("coarse_dirt");
  private static final Rgb PACK_SHARD = Rgb.of(0xA45CF0);
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 CENTRED = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Vec3 NEAR_END = new Vec3(0D, 0.5D, 0.5D);
  private static final double GONE = 0.02D;
  private static final double REACH = 48D;
  /** Torn edges in fractions of height and width, followed by vertical and horizontal offsets. */
  private static final double[][] TEAR_ROWS = {
      {0.14D, 0.14D, 0.43D, 0.09D}, {0.22D, 0.56D, 0.25D, 0.035D}, {0.28D, 1D, 0D, 0D},
      {0.22D, 0.59D, -0.25D, -0.06D}, {0.14D, 0.14D, -0.43D, -0.03D}};

  private RiftCues() {
  }

  /** For viewers without cues: a ground ring of crying obsidian shards that runs from radius {@code from} to {@code to}. */
  public static void ringRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double from, double to) {
    GearRigs.stroke(BrushPath.TEAR, owner, at, Vec3.UP, from, to, SHARD_BLOCK, 10, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
  }

  /** For viewers without cues: a shell of void glass that swells round {@code at} and draws back in. */
  public static void shellRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius) {
    SigilRig.dome(owner, at, FxKind.AESTHETIC, cause, VOID_GLASS, radius, 12, false);
  }

  /** For viewers without cues: a thread of void glass from {@code from} to {@code to} that thins away. */
  public static void threadRig(ContentComponent owner, Loc from, Loc to, @Nullable PlayerRef cause) {
    SigilRig.beam(owner, from, to, FxKind.AESTHETIC, cause, VOID_GLASS, 0.09D, 8);
  }

  /** For viewers without cues: a ground ring of coarse dirt heaved out from radius {@code from} to {@code to}. */
  public static void dirtRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double from, double to) {
    GearRigs.stroke(BrushPath.CUT, owner, at, Vec3.UP, from, to, DIRT, 10, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
  }

  /** For viewers without cues: a clod of coarse dirt hurled from {@code from} to {@code to}. */
  public static void clodRig(ContentComponent owner, Loc from, Loc to, @Nullable PlayerRef cause) {
    SigilRig.beam(owner, from, to, FxKind.AESTHETIC, cause, DIRT, 0.16D, 8);
  }

  /** For viewers without cues: a rod of void glass that shoots up from {@code at} to {@code height}. */
  public static void riseRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double height) {
    SigilRig.rod(owner, at, FxKind.AESTHETIC, cause, VOID_GLASS, height, 0.22D, 10);
  }

  /**
   * For viewers without cues: an upright tear {@code height} tall at {@code center} seen from {@code facing}: an
   * obsidian slit with void-glass lips that opens to {@code width}, holds and pinches shut over {@code ticks}.
   */
  public static void tearRig(ContentComponent owner, Loc center, Vec3 facing, @Nullable PlayerRef cause, double height,
                             double width, int ticks) {
    DisplayRig rig = center == null ? null
        : DisplayRig.open(owner, center, REACH, ticks + 20, FxKind.AESTHETIC, cause, PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    Vec3 level = new Vec3(facing.x(), 0D, facing.z());
    Vec3 forward = level.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : level.normalize();
    Vec3 across = new Vec3(forward.z(), 0D, -forward.x());
    Quat face = DisplayRig.basis(across, Vec3.UP, forward);
    if (PackScene.viewerNear(center, REACH)) {
      packTear(owner, center, face, cause, height, width, ticks);
    }
    if (!PackScene.plainViewerNear(center, REACH)) {
      rig.close();
      return;
    }
    List<DisplayRef> parts = new ArrayList<>(TEAR_ROWS.length * 3);
    for (double[] row : TEAR_ROWS) {
      parts.add(rig.block(SHARD_BLOCK, tearPart(face, across, row, 0, height, width, GONE), LIT));
      parts.add(rig.block(TEAR_EDGE, tearPart(face, across, row, -1, height, width, GONE), LIT));
      parts.add(rig.block(TEAR_EDGE, tearPart(face, across, row, 1, height, width, GONE), LIT));
    }
    int open = Math.max(2, ticks / 3);
    int shut = Math.max(2, ticks / 3);
    int hold = Math.max(0, ticks - open - shut);
    rig.reveal();
    rig.later(2, () -> poseTear(rig, parts, face, across, height, width, 1D, open));
    rig.later(2 + open + hold, () -> poseTear(rig, parts, face, across, height, width, GONE, shut));
    rig.later(3 + open + hold + shut, rig::close);
  }

  /**
   * For viewers without cues: {@code count} cracks of crying obsidian that split out flat from {@code at} to
   * {@code radius}, hold, and close up over {@code ticks}.
   */
  public static void crackRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius, int count,
                              int ticks) {
    DisplayRig rig = at == null ? null
        : DisplayRig.open(owner, at, REACH, ticks + 20, FxKind.AESTHETIC, cause, PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    if (PackScene.viewerNear(at, REACH)) {
      packCrack(owner, at, cause, radius, ticks);
    }
    if (!PackScene.plainViewerNear(at, REACH)) {
      rig.close();
      return;
    }
    int cracks = Math.max(3, Math.min(10, count));
    List<DisplayRef> parts = new ArrayList<>(cracks);
    for (int index = 0; index < cracks; index++) {
      parts.add(rig.block(SHARD_BLOCK, crack(index, cracks, radius, GONE, 1D), LIT));
    }
    int run = 3;
    int close = Math.max(4, ticks / 2);
    int hold = Math.max(0, ticks - run - close);
    rig.reveal();
    rig.later(2, () -> poseAll(rig, parts, (Integer index) -> crack(index, cracks, radius, 1D, 1D), run));
    rig.later(2 + run + hold, () -> poseAll(rig, parts, (Integer index) -> crack(index, cracks, radius, 1D, GONE), close));
    rig.later(3 + run + hold + close, rig::close);
  }

  /** The tear for pack viewers: a recessed core and a bright rim that opens sideways, holds and fades shut. */
  private static void packTear(ContentComponent owner, Loc center, Quat face, @Nullable PlayerRef cause, double height,
                               double width, int ticks) {
    PackScene scene = PackScene.open(owner, center, REACH, ticks + 20, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    int open = Math.max(2, ticks / 3);
    int part = scene.part(PackLook.RIFT_TEAR, null, Vec3.ZERO, new Vec3(GONE, height * 0.6D, 1D), face, 0D);
    Vec3 depth = DisplayRig.rotate(face, new Vec3(0, 0, -Math.min(width * 0.24D, height * 0.08D)));
    Vec3 closed = new Vec3(GONE, height * 0.6D, 1D);
    int core = scene.part(PackLook.RIFT_TEAR, Rgb.of(0x562C91), Vec3.ZERO, closed, face, 0D);
    int left = scene.part(PackLook.SEAM, Rgb.of(0xC88BFF), Vec3.ZERO, closed, face, 0D);
    int right = scene.part(PackLook.SEAM, Rgb.of(0x9062EB), Vec3.ZERO, closed, face, 0D);
    Vec3 lip = new Vec3(width * 0.12D, height * 0.72D, width * 0.08D);
    Vec3 side = DisplayRig.rotate(face, new Vec3(width * 0.48D, 0, width * 0.12D));
    scene.show();
    scene.later(2, () -> {
      scene.move(left, side.multiply(-1), lip, open);
      scene.move(right, side, lip, open);
      scene.move(part, Vec3.ZERO, new Vec3(width * 2D, height, 1D), open);
      scene.move(core, depth, new Vec3(width * 1.64D, height * 0.88D, 1D), open);
    });
    scene.later(2 + Math.max(open, ticks - open), () -> {
      scene.move(part, Vec3.ZERO, closed, open);
      scene.move(core, Vec3.ZERO, closed, open);
      scene.move(left, Vec3.ZERO, closed, open);
      scene.move(right, Vec3.ZERO, closed, open);
      scene.end(open, 1D);
    });
  }

  /** The cracks for pack viewers: one flat decal of cracks that runs out to {@code radius} and fades. */
  private static void packCrack(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius, int ticks) {
    PackScene scene = PackScene.open(owner, at, REACH, ticks + 20, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    Vec3 ground = new Vec3(0D, 0.03D, 0D);
    int part = scene.part(PackLook.CRACK, PACK_SHARD, ground, new Vec3(radius * 0.3D, 1D, radius * 0.3D), Quat.IDENTITY, 0D);
    int close = Math.max(4, ticks / 2);
    scene.show();
    scene.later(2, () -> scene.move(part, ground, new Vec3(radius, 1D, radius), 3));
    scene.later(Math.max(6, ticks - close), () -> scene.end(close, 1D));
  }

  private static void poseTear(DisplayRig rig, List<DisplayRef> parts, Quat face, Vec3 across, double height,
                               double width, double open, int ticks) {
    for (int index = 0; index < parts.size(); index++) {
      DisplayRef part = parts.get(index);
      if (part != null) {
        rig.pose(part, tearPart(face, across, TEAR_ROWS[index / 3], (index % 3 == 0) ? 0 : (index % 3 == 1 ? -1 : 1),
            height, width, open), ticks);
      }
    }
  }

  private static Transform tearPart(Quat face, Vec3 across, double[] row, int side, double height, double width,
                                    double open) {
    double rowWidth = Math.max(GONE, width * row[1] * open);
    double rowHeight = height * row[0] * (0.4D + (0.6D * Math.min(1D, open)));
    Vec3 middle = across.multiply(width * row[3] * open).add(0D, height * row[2] * Math.min(1D, open), 0D);
    if (side == 0) {
      Vec3 depth = DisplayRig.rotate(face, new Vec3(0, 0, -Math.min(width * 0.24D, height * 0.08D) * open));
      return DisplayRig.pinned(middle.add(depth), face, new Vec3(rowWidth, rowHeight, 0.04D), CENTRED);
    }
    double lip = Math.max(GONE, 0.1D * Math.min(1D, open * 1.5D));
    return DisplayRig.pinned(middle.add(across.multiply(side * rowWidth * 0.5D)), face,
        new Vec3(lip, rowHeight * 0.95D, lip), CENTRED);
  }

  private static Transform crack(int index, int count, double radius, double grown, double width) {
    double angle = (Math.PI * 2D * index / count) + (0.35D * Math.sin(index * 2.3D));
    double length = radius * (index % 2 == 0 ? 1D : 0.7D) * grown;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Quat lay = DisplayRig.basis(out, Vec3.UP, new Vec3(-out.z(), 0D, out.x()));
    return DisplayRig.pinned(out.multiply(0.2D).add(0D, 0.03D, 0D), lay,
        new Vec3(Math.max(GONE, length), 0.03D, Math.max(GONE, 0.14D * width)), NEAR_END);
  }

  private static void poseAll(DisplayRig rig, List<DisplayRef> parts, Function<Integer, Transform> pose,
                              int ticks) {
    for (int index = 0; index < parts.size(); index++) {
      if (parts.get(index) != null) {
        rig.pose(parts.get(index), pose.apply(index), ticks);
      }
    }
  }

  /** For viewers without cues: ender pearls that wind up from {@code at} to {@code height}. */
  public static void coilRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius, double height) {
    GearRigs.stroke(BrushPath.WISP, owner, at, Vec3.UP, radius, height * 0.7, VOID_GLASS, 10, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
  }

  private static Id cue(String name) {
    return Id.adapt("rift/" + name);
  }

  private static List<Id> names(String... names) {
    List<Id> ids = new ArrayList<>(names.length);
    for (String name : names) {
      ids.add(cue(name));
    }
    return List.copyOf(ids);
  }

  /** Plays {@code cue} at {@code at}; {@code fallback} draws it for every viewer whose client does not know it. */
  public static void play(ContentComponent owner, Loc at, Id cue, @Nullable PlayerRef cause,
                          Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, FxCue.of(cue), FxPriority.TRANSITION, FxKind.AESTHETIC, cause, fallback);
  }

  /** As the effect it replaces: the same priority and kind, so the fallback is exactly what was drawn before. */
  public static void play(ContentComponent owner, Loc at, Id cue, FxPriority priority, FxKind kind,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, FxCue.of(cue), priority, kind, cause, fallback);
  }

  public static void play(ContentComponent owner, EntityRef at, Id cue, FxPriority priority, FxKind kind,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, FxCue.of(cue), priority, kind, cause, fallback);
  }

  public static void play(ContentComponent owner, Loc at, Id cue, FxArgs args, @Nullable PlayerRef cause,
                          Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.TRANSITION, FxKind.AESTHETIC, cause, fallback);
  }

  public static void play(ContentComponent owner, EntityRef at, Id cue, FxArgs args, @Nullable PlayerRef cause,
                          Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.TRANSITION, FxKind.AESTHETIC, cause, fallback);
  }

  /**
   * The arguments of a cue that runs from {@code from} to {@code to}, such as a streak or a tether: the offset and its
   * {@code length}, so a trail step reaches the end and draws nothing when no path was passed.
   */
  public static FxArgs path(Loc from, Loc to) {
    return path(FxArgs.builder(), from, to).build();
  }

  /** Adds the {@link #path(Loc, Loc)} numbers to {@code args}, beside the arguments it already holds. */
  public static FxArgs.Builder path(FxArgs.Builder args, Loc from, Loc to) {
    double dx = to.x() - from.x();
    double dy = to.y() - from.y();
    double dz = to.z() - from.z();
    return args.number("dx", dx).number("dy", dy).number("dz", dz)
        .number("length", Math.sqrt((dx * dx) + (dy * dy) + (dz * dz)));
  }

  /** The way an upright cue such as a tear faces, read as {@code direction}; a cue at a point has no look of its own. */
  public static FxArgs facing(Vec3 direction) {
    return FxArgs.builder().vector("direction", direction).build();
  }

  /** The fizzle of a refused rift, for a caller that anchors it at the eyes instead of the feet. */
  public static FxCue fizzleAtEye() {
    return new FxCue(BLINK_FIZZLE, FxArgs.builder().number("lift", -0.6D).build());
  }

  /** A cue whose size follows the effect, read as {@code radius}. */
  public static FxArgs radius(double radius) {
    return FxArgs.builder().number("radius", radius).build();
  }

  /**
   * Plays {@code cue} where registered content is live, since every client there plays cues; elsewhere runs
   * {@code otherwise}, the multi-tick effect vanilla viewers saw, which a one-tick fallback cannot hold.
   */
  public static void playOr(ContentComponent owner, Loc at, FxCue cue, FxPriority priority, FxKind kind,
                            @Nullable PlayerRef cause, Runnable otherwise) {
    if (Declarations.registered()) {
      Fx.cue(owner, at, cue, priority, kind, cause, (FxEmitter unused) -> {
      });
    } else {
      otherwise.run();
    }
  }

  public static void playOr(ContentComponent owner, EntityRef at, FxCue cue, FxPriority priority, FxKind kind,
                            @Nullable PlayerRef cause, Runnable otherwise) {
    if (Declarations.registered()) {
      Fx.cue(owner, at, cue, priority, kind, cause, (FxEmitter unused) -> {
      });
    } else {
      otherwise.run();
    }
  }

  /** A way out from the cue's anchor as the numbers a cue definition reads: {@code dx}, {@code dy}, {@code dz}. */
  public static FxArgs offset(double dx, double dy, double dz) {
    return FxArgs.builder().number("dx", dx).number("dy", dy).number("dz", dz).build();
  }
}
