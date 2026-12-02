package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Rift's named cues, its two own particles, and the one call every Rift effect goes through. */
public final class RiftCues {
  public static final Id VOID_SHELL = cue("void_shell");
  public static final Id ACCESS_TEAR = cue("access_tear");
  public static final Id POCKET = cue("pocket");
  public static final Id GATE = cue("gate");
  public static final Id GATE_CHANNEL = cue("gate_channel");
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
  public static final List<Id> ALL = List.of(VOID_SHELL, ACCESS_TEAR, POCKET, GATE, GATE_CHANNEL, BLINK, BLINK_FIZZLE,
      ARRIVAL, TETHER, MAGNET, VOID_ESCAPE, CONDUIT, TEAR, DESCENT, VISAGE, PEARL_BANK, ANCHOR, CHORUS_ORCHARD,
      WAYSTONE, TAGLOCK_MARK, TAGLOCK_BIND, TAGLOCK_SHOCK, ACCESS_BIND, ACCESS_OPEN, DESCENT_WAKE, GLASS_SHATTER,
      CRYSTAL_BREAK);

  public static final ParticleSpec RIFT_SHARD = ParticleSpec.of(Id.adapt("rift_shard"));
  public static final ParticleSpec VOID_MOTE = ParticleSpec.of(Id.adapt("void_mote"));

  public static final Id GATE_LAYER = Id.adapt("screen/gate_channel");
  public static final Id ANCHOR_CHANNEL = Id.adapt("rift/anchors");

  /** The cues of the pair abilities Rift leads, one per ability, named after it. */
  public static final List<Id> PAIRS = names("anchor_rift", "anchor_rift_dive", "arrival_splash", "axe_anchor",
      "bleeding_pull", "blink_bulwark", "blink_bulwark_trail", "blink_burrow", "blink_draw", "blink_jab",
      "blink_jab_punch", "burrowing_pearl", "chorus_escape", "conduit_crafter", "conduit_supply", "cornered_void",
      "crater_clod", "crater_landing", "deep_blink", "earthbound_pearl", "frozen_arrival", "gate_sprint",
      "landing_pad", "lapis_rift", "molten_rebound", "orb_rift", "ore_taglock", "pack_step", "panic_room",
      "parting_cut", "pet_anchor", "petrified_escape", "phase_dodge", "predator_blink", "quick_gate",
      "rebound_splash", "remote_cargo", "retinue_rift", "salvage_portkey", "servant_gate", "shortcut_through_hell",
      "slingshot_blink", "splitting_arrival", "surface_shift", "surface_shift_breach", "taglock_swap", "through_cut",
      "trail_pearl", "tree_taglock", "void_fade", "void_kip", "void_rations");

  private RiftCues() {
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
