package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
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
  public static final Id FROZEN_CAST = cue("frozen_cast");
  public static final Id FROZEN_END = cue("frozen_end");
  public static final Id FROZEN_FIELD = cue("frozen_field");
  public static final Id FROZEN_EDGE = cue("frozen_edge");
  public static final Id FROZEN_GRIP = cue("frozen_grip");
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
  public static final Id OVERCLOCK = cue("overclock");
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
  public static final Id TIME_LORD_RESTORED = cue("time_lord_restored");
  public static final List<Id> ALL = List.of(ACCEL, GROWTH, BOTTLE_EMPTY, BOTTLE_FULL, SAND_POUR, SLOWED, ROOT, RECALL,
      TIME_BOMB, TIME_BOMB_FIELD, TIME_BOMB_END, STASIS_CAST, STASIS_END, STASIS_BUBBLE, FREEZE,
      FROZEN_CAST, FROZEN_END, FROZEN_FIELD, FROZEN_EDGE, FROZEN_GRIP, ECHO, REWIND, REWIND_MARK, DEBT, OVERTIME, AURA, HOURGLASS,
      SLOWFALL, DEJAVU, RESTORE, ECHO_STRIKE, OVERCLOCK, RECALL_BLINK, REWOUND_COMPANION,
      SEASON_TURN, REWIND_TRAIL, REWIND_ARRIVE, REWIND_FIZZLE, REWIND_TRACE, OVERCLOCK_GOLEM, POCKET_DRIFT, OVERTIME_STRETCH,
      ECHO_TRAIL, RECALL_SHARDS, TREE_FLOURISH, FIELD_LATTICE, STASIS_SHELL, SLEEP_DAWN, SURVIVAL_MARK,
      TIME_LORD_RESTORED);

  /** The cues of the pair abilities Chronos leads, named after the ability and, for a second moment, after it. */
  public static final List<Id> PAIRS = names("aged_proof", "arrow_stop", "back_to_the_wound", "banked_blows", "borrowed_airtime", "borrowed_breath", "borrowed_makings", "borrowed_runes",
      "clockwork_crew", "clockwork_guard", "echo_throw", "echoed_deaths", "erosion", "escape_hour_trail", "foreseen_blow", "foretold_road", "frozen_prey", "golem_hourglass", "golem_hourglass_revive", "hanging_draw", "heirloom",
      "held_bleed", "held_bleed_release", "held_combo", "held_fireballs",
      "last_second_parry", "lava_hover", "lent_masonry", "overburden", "pack_in_stasis", "pack_in_stasis_free", "pearl_stasis", "petrified_bark",
      "petrified_bark_hold", "punch_interest", "recall_grip", "restore_point", "retake", "ripened_venom", "retake_edge", "retrace", "retrace_end", "return_stroke",
      "seen_this_shot", "shattered_stillness", "shield_bubble", "slow_wake", "slow_wake_mark", "standing_shade", "steeped_bomb", "steeped_bomb_pulse", "stopped_tide",
      "suspended_smash", "tide_accelerate", "unworked_iron", "unlost", "unwritten", "weathered_rock");

  private ChronosCues() {
  }

  private static final Id BRASS = Id.minecraft("gold_block");
  private static final Id ROD = Id.minecraft("lightning_rod");
  private static final Id SAND_GLASS = Id.minecraft("yellow_stained_glass");
  private static final Id SAND = Id.minecraft("sand");
  private static final Id AMETHYST = Id.minecraft("amethyst_block");
  private static final Id STILL_WATER = Id.minecraft("light_blue_stained_glass");
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 NEAR_END = new Vec3(0D, 0.5D, 0.5D);
  private static final double GONE = 0.02D;

  /** Sand grains that drift down as they fall, for viewers without cues. */
  public static ParticleSpec fallingSand() {
    return new ParticleSpec(Id.minecraft("falling_dust"), new ParticleData.Block(AdaptApi.platform().host().items().blockState(SAND)));
  }

  /**
   * For pack viewers without cues: one baked {@code look} of {@code size} blocks at {@code at}, tinted {@code tint} and
   * turned by {@code tilt}, held {@code ticks} and faded out.
   */
  public static void packCard(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint,
                              double size, Quat tilt, int ticks) {
    PackScene scene = PackScene.open(owner, at, 48D, ticks + 12, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    scene.part(look, tint, Vec3.ZERO, new Vec3(size, size, size), tilt, 0D);
    scene.show();
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
  }

  /** Crack fragments of {@code block}, for viewers without cues. */
  public static ParticleSpec crack(Id block) {
    return Particles.blockCrack(AdaptApi.platform().host().items().blockState(block));
  }

  /** For viewers without cues: a ring of sand thrown out along the ground from radius {@code from} to {@code to}. */
  public static void sandRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double from, double to) {
    GearRigs.stroke(BrushPath.CUT, owner, at, Vec3.UP, from, to, SAND, 10, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
  }

  /** For viewers without cues: amethyst shards that burst out of a broken stillness from {@code from} to {@code to}. */
  public static void shatterRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double from, double to) {
    GearRigs.stroke(BrushPath.CUT, owner, at, Vec3.UP, from, to, AMETHYST, 12, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
  }

  /** For viewers without cues: a rim of stilled water at {@code radius} that sets and slowly thins. */
  public static void tideRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius) {
    GearRigs.stroke(BrushPath.FOAM, owner, at, Vec3.UP, radius * 0.92D, radius, STILL_WATER, 18, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
  }

  /**
   * For viewers without cues: a level clock under {@code at}, its two brass hands {@code radius} long sweeping round
   * once over {@code ticks}, with the twelve hour marks set round them.
   */
  public static void clockRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius, int ticks) {
    GearRigs.stroke(BrushPath.WISP, owner, at, Vec3.UP, radius * 1.1D, radius * 1.2D, BRASS, ticks, FxKind.AESTHETIC, cause, GearRigs.FALLBACK);
    DisplayRig rig = at == null ? null
        : DisplayRig.open(owner, at, 48D, ticks + 20, FxKind.AESTHETIC, cause, PackLook::plainViewer);
    if (rig == null) {
      return;
    }
    if (PackScene.viewerNear(at, 48D)) {
      packHands(owner, at, cause, radius, ticks);
    }
    if (!PackScene.plainViewerNear(at, 48D)) {
      rig.close();
      return;
    }
    DisplayRef minute = rig.block(BRASS, hand(0D, radius, GONE), LIT);
    DisplayRef hour = rig.block(BRASS, hand(-90D, radius * 0.6D, GONE), LIT);
    int steps = Math.max(2, ticks / 3);
    rig.reveal();
    for (int step = 0; step <= steps; step++) {
      double turn = 360D * step / steps;
      double width = step == steps ? GONE : 1D;
      rig.later(2 + (step * 3), () -> {
        if (minute != null) {
          rig.pose(minute, hand(turn, radius, width), 3);
        }
        if (hour != null) {
          rig.pose(hour, hand(-90D + (turn / 12D), radius * 0.6D, width), 3);
        }
      });
    }
    rig.later(6 + (steps * 3), rig::close);
  }

  /**
   * For viewers without cues: one brass clock hand {@code radius} long lying over {@code at} that sweeps round once
   * over {@code ticks} and thins away.
   */
  public static void handRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius, int ticks) {
    if (!DisplayRig.anyViewer(at, 32D, DisplayRig::fallbackViewer)) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, at, 32D, ticks + 6, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    DisplayRef sweep = rig.block(BRASS, hand(0D, radius, GONE), LIT);
    rig.reveal();
    int steps = Math.max(2, ticks / 2);
    for (int step = 0; step <= steps; step++) {
      double turn = 360D * step / steps;
      double width = step == steps ? GONE : 1D;
      rig.later(1 + (step * 2), () -> rig.pose(sweep, hand(turn, radius, width), 2));
    }
    rig.later(4 + (steps * 2), rig::close);
  }

  /** The clock's hands for pack viewers: the long one goes round once over {@code ticks}, the short one a twelfth of that. */
  private static void packHands(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius, int ticks) {
    PackScene scene = PackScene.open(owner, at, 48D, ticks + 20, FxKind.AESTHETIC, cause, 0.3D);
    if (scene == null) {
      return;
    }
    int step = 3;
    double turn = -(Math.PI * 2D * step) / Math.max(step, ticks);
    scene.part(PackLook.TIME_HAND, null, new Vec3(0D, 0.08D, 0D), new Vec3(radius, 1D, radius), Quat.IDENTITY, turn);
    double shorter = radius * 0.6D;
    scene.part(PackLook.TIME_HAND, null, new Vec3(0D, 0.1D, 0D), new Vec3(shorter, 1D, shorter),
        Quat.axisAngle(0F, 1F, 0F, (float) (Math.PI / 2D)), turn / 12D);
    scene.start(3, step);
    scene.later(Math.max(6, ticks - 4), () -> scene.end(6, 1D));
  }

  private static Transform hand(double degrees, double length, double width) {
    double angle = Math.toRadians(degrees);
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Quat lay = DisplayRig.basis(out, Vec3.UP, new Vec3(-out.z(), 0D, out.x()));
    return DisplayRig.pinned(new Vec3(0D, 0.08D, 0D), lay, new Vec3(length * Math.max(0.3D, width), 0.04D,
        0.1D * width), NEAR_END);
  }

  /** For viewers without cues: twelve brass hour marks on the ground that run from radius {@code from} to {@code to}. */
  public static void marksRig(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, double from,
                              double to) {
    marksRig(owner, at, kind, cause, from, to, GearRigs.FALLBACK);
  }

  /** As {@link #marksRig(ContentComponent, Loc, FxKind, PlayerRef, double, double)}, for {@code audience}. */
  public static void marksRig(ContentComponent owner, Loc at, FxKind kind, @Nullable PlayerRef cause, double from,
                              double to, Predicate<PlayerRef> audience) {
    GearRigs.stroke(BrushPath.WISP, owner, at, Vec3.UP, from, to, BRASS, 10, kind, cause, audience);
  }

  /** For viewers without cues: a copper rod that shoots up from {@code at} to {@code height} and thins away. */
  public static void rodRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double height) {
    SigilRig.rod(owner, at, FxKind.AESTHETIC, cause, ROD, height, 1D, 10);
  }

  /** For viewers without cues: a thread of sand glass from {@code from} to {@code to} that thins away. */
  public static void threadRig(ContentComponent owner, Loc from, Loc to, @Nullable PlayerRef cause) {
    SigilRig.beam(owner, from, to, FxKind.AESTHETIC, cause, SAND_GLASS, 0.09D, 8);
  }

  /** For viewers without cues: a shell of sand glass at {@code radius} round {@code at} that draws in to it. */
  public static void closingRig(ContentComponent owner, Loc at, @Nullable PlayerRef cause, double radius) {
    SigilRig.dome(owner, at, FxKind.AESTHETIC, cause, SAND_GLASS, radius, 8, true);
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
