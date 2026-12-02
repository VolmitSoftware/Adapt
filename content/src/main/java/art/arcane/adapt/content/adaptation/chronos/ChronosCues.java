package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Chronos's named cues and the one call every Chronos effect goes through. */
public final class ChronosCues {
  public static final Id ACCEL = cue("accel");
  public static final Id GROWTH = cue("growth");
  public static final Id BOTTLE_EMPTY = cue("bottle_empty");
  public static final Id BOTTLE_FULL = cue("bottle_full");
  public static final Id SAND_POUR = cue("sand_pour");
  public static final Id SLOWED = cue("slowed");
  public static final Id ROOT = cue("root");
  public static final Id RECALL = cue("recall");
  public static final Id TIME_BOMB = cue("time_bomb");
  public static final Id TIME_BOMB_FIELD = cue("time_bomb_field");
  public static final Id TIME_BOMB_END = cue("time_bomb_end");
  public static final Id STASIS_CAST = cue("stasis_cast");
  public static final Id STASIS_END = cue("stasis_end");
  public static final Id STASIS_BUBBLE = cue("stasis_bubble");
  public static final Id FREEZE = cue("freeze");
  public static final Id ECHO = cue("echo");
  public static final Id REWIND = cue("rewind");
  public static final Id REWIND_MARK = cue("rewind_mark");
  public static final Id DEBT = cue("debt");
  public static final Id OVERTIME = cue("overtime");
  public static final Id AURA = cue("aura");
  public static final Id HOURGLASS = cue("hourglass");
  public static final Id SLOWFALL = cue("slowfall");
  public static final Id DEJAVU = cue("dejavu");
  public static final Id RESTORE = cue("restore");
  public static final Id ECHO_STRIKE = cue("echo_strike");
  public static final Id LONG_UNDO = cue("long_undo");
  public static final Id LONG_UNDO_BLOCK = cue("long_undo_block");
  public static final Id OVERCLOCK = cue("overclock");
  public static final Id PAUSED_POTIONS = cue("paused_potions");
  public static final Id RECALL_BLINK = cue("recall_blink");
  public static final Id REWOUND_COMPANION = cue("rewound_companion");
  public static final Id SEASON_TURN = cue("season_turn");
  public static final Id REWIND_TRAIL = cue("rewind_trail");
  public static final Id REWIND_ARRIVE = cue("rewind_arrive");
  public static final Id REWIND_FIZZLE = cue("rewind_fizzle");
  public static final Id REWIND_TRACE = cue("rewind_trace");
  public static final Id OVERCLOCK_GOLEM = cue("overclock_golem");
  public static final Id POCKET_DRIFT = cue("pocket_drift");
  public static final Id OVERTIME_STRETCH = cue("overtime_stretch");
  public static final Id ECHO_TRAIL = cue("echo_trail");
  public static final Id RECALL_SHARDS = cue("recall_shards");
  public static final Id TREE_FLOURISH = cue("tree_flourish");
  public static final Id FIELD_LATTICE = cue("field_lattice");
  public static final Id STASIS_SHELL = cue("stasis_shell");
  public static final Id SLEEP_DAWN = cue("sleep_dawn");
  public static final Id SURVIVAL_MARK = cue("survival_mark");
  public static final List<Id> ALL = List.of(ACCEL, GROWTH, BOTTLE_EMPTY, BOTTLE_FULL, SAND_POUR, SLOWED, ROOT, RECALL,
      TIME_BOMB, TIME_BOMB_FIELD, TIME_BOMB_END, STASIS_CAST, STASIS_END, STASIS_BUBBLE, FREEZE, ECHO, REWIND, REWIND_MARK, DEBT, OVERTIME, AURA, HOURGLASS,
      SLOWFALL, DEJAVU, RESTORE, ECHO_STRIKE, LONG_UNDO, LONG_UNDO_BLOCK, OVERCLOCK, PAUSED_POTIONS, RECALL_BLINK, REWOUND_COMPANION,
      SEASON_TURN, REWIND_TRAIL, REWIND_ARRIVE, REWIND_FIZZLE, REWIND_TRACE, OVERCLOCK_GOLEM, POCKET_DRIFT, OVERTIME_STRETCH,
      ECHO_TRAIL, RECALL_SHARDS, TREE_FLOURISH, FIELD_LATTICE, STASIS_SHELL, SLEEP_DAWN, SURVIVAL_MARK);

  /** The cues of the pair abilities Chronos leads, named after the ability and, for a second moment, after it. */
  public static final List<Id> PAIRS = names("arrow_stop", "back_to_the_wound", "borrowed_airtime", "borrowed_breath",
      "echoed_deaths", "escape_hour", "escape_hour_trail", "frozen_prey", "guarded_debt", "hanging_draw",
      "held_bleed", "held_bleed_release", "held_combo", "held_fireballs", "hidden_debt", "hourglass_shelter",
      "last_second_parry", "lava_hover", "mended_moment", "patina_clock", "pearl_stasis", "petrified_bark",
      "petrified_bark_sunder", "punch_interest", "recall_grip", "recall_roster", "rewound_stride", "rewound_throw",
      "second_look", "seen_this_shot", "shattered_stillness", "shield_bubble", "stalled_graves", "stopped_tide",
      "suspended_smash", "tide_accelerate", "unworn_gear", "unworn_shield");

  private ChronosCues() {
  }

  private static Id cue(String name) {
    return Id.adapt("chronos/" + name);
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

  public static void play(ContentComponent owner, Loc at, Id cue, FxArgs args, FxPriority priority, FxKind kind,
                          @Nullable PlayerRef cause, Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), priority, kind, cause, fallback);
  }

  /** As {@link #play(ContentComponent, Loc, Id, PlayerRef, Consumer)} for an effect that tells the player something. */
  public static void functional(ContentComponent owner, Loc at, Id cue, FxArgs args, @Nullable PlayerRef cause,
                                Consumer<FxEmitter> fallback) {
    Fx.cue(owner, at, new FxCue(cue, args), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause, fallback);
  }

  public static FxArgs path(Loc from, Loc to) {
    return offset(to.x() - from.x(), to.y() - from.y(), to.z() - from.z());
  }

  /** A way out from the cue's anchor as the numbers a cue definition reads: {@code dx}, {@code dy}, {@code dz}. */
  public static FxArgs offset(double dx, double dy, double dz) {
    return FxArgs.builder().number("dx", dx).number("dy", dy).number("dz", dz).build();
  }
}
