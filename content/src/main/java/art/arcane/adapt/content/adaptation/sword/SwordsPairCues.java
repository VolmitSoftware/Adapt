package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** The data cues Swords's pair abilities play beyond the skill's own. */
public final class SwordsPairCues {
  private static final List<Id> ALL = new ArrayList<>();
  public static final Id ARROW_RIPOSTE = cue("arrow_riposte");
  public static final Id BLAZE_HEIRLOOM = cue("blaze_heirloom");
  public static final Id BLEEDING_TRACK = cue("bleeding_track");
  public static final Id BLOOD_SCENT = cue("blood_scent");
  public static final Id BRINE_RIPOSTE = cue("brine_riposte");
  public static final Id COATED_EDGE = cue("coated_edge");
  public static final Id DEEP_KILL = cue("deep_kill");
  public static final Id DELVER = cue("delver");
  public static final Id DEFLECTING_EDGE = cue("deflecting_edge");
  public static final Id ECHOED_WOUNDS = cue("echoed_wounds");
  public static final Id EXCLUDED_FOE = cue("excluded_foe");
  public static final Id DUEL_NOTES = cue("duel_notes");
  public static final Id BLINDSIDE_MARK = cue("blindside_mark");
  public static final Id EXECUTION_BURST = cue("execution_burst");
  public static final Id FLOWING_SCRIPT = cue("flowing_script");
  public static final Id FLOWER_OIL = cue("flower_oil");
  public static final Id HEADSMANS_DUE = cue("headsmans_due");
  public static final Id HONED_KNUCKLES = cue("honed_knuckles");
  public static final Id KELP_MACHETE = cue("kelp_machete");
  public static final Id KILLING_STEP = cue("killing_step");
  public static final Id LAVA_STRIDE = cue("lava_stride");
  public static final Id LEARNED_WEAKNESS = cue("learned_weakness");
  public static final Id PACK_DUEL = cue("pack_duel");
  public static final Id PAIRED_LUNGE = cue("paired_lunge");
  public static final Id PENT_CUT = cue("pent_cut");
  public static final Id PICKBLADE = cue("pickblade");
  public static final Id PET_RIPOSTE = cue("pet_riposte");
  public static final Id POMMEL_STRIKE = cue("pommel_strike");
  public static final Id PULLED_SHAFTS = cue("pulled_shafts");
  public static final Id REAPING_CYCLONE = cue("reaping_cyclone");
  public static final Id REAPING_MACHETE = cue("reaping_machete");
  public static final Id RIFT_ARRIVAL = cue("rift_arrival");
  public static final Id RIPOSTE_BASH = cue("riposte_bash");
  public static final Id RIPOSTE_FOCUS = cue("riposte_focus");
  public static final Id SHATTER = cue("shatter");
  public static final Id SPLASH_CUT = cue("splash_cut");
  public static final Id STOLEN_SECOND = cue("stolen_second");
  public static final Id STOLEN_RUNES = cue("stolen_runes");
  public static final Id STRIP_THE_FALLEN = cue("strip_the_fallen");
  public static final Id TONIC_EDGE = cue("tonic_edge");
  public static final Id TRENCH_MACHETE = cue("trench_machete");
  public static final Id TROPHY_EDGE = cue("trophy_edge");
  public static final Id WEAVERS_MACHETE = cue("weavers_machete");
  public static final Id WIND_CUTTER = cue("wind_cutter");

  private SwordsPairCues() {
  }

  public static void declare(Declarations declarations) {
    for (Id cue : ALL) {
      declarations.cue(cue, CueSource.renderer());
    }
  }

  private static Id cue(String name) {
    Id id = Id.adapt("swords/" + name);
    ALL.add(id);
    return id;
  }
}
