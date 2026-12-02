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
  public static final Id CLEARING_CUT = cue("clearing_cut");
  public static final Id COATED_EDGE = cue("coated_edge");
  public static final Id CRESCENT_MEND = cue("crescent_mend");
  public static final Id DEEP_KILL = cue("deep_kill");
  public static final Id DEFLECTING_EDGE = cue("deflecting_edge");
  public static final Id EXCLUDED_FOE = cue("excluded_foe");
  public static final Id DUEL_NOTES = cue("duel_notes");
  public static final Id DUELISTS_DRAUGHT = cue("duelists_draught");
  public static final Id FLOWER_OIL = cue("flower_oil");
  public static final Id FOCUSED_PLATING = cue("focused_plating");
  public static final Id HEADSMANS_DUE = cue("headsmans_due");
  public static final Id HERB_CUTTER = cue("herb_cutter");
  public static final Id HEWN_GUARD = cue("hewn_guard");
  public static final Id HONED_KNUCKLES = cue("honed_knuckles");
  public static final Id JUNGLE_PATH = cue("jungle_path");
  public static final Id KELP_MACHETE = cue("kelp_machete");
  public static final Id KILLING_STEP = cue("killing_step");
  public static final Id LAVA_STRIDE = cue("lava_stride");
  public static final Id PAIRED_LUNGE = cue("paired_lunge");
  public static final Id PET_RIPOSTE = cue("pet_riposte");
  public static final Id POMMEL_STRIKE = cue("pommel_strike");
  public static final Id PULLED_SHAFTS = cue("pulled_shafts");
  public static final Id REAPING_CYCLONE = cue("reaping_cyclone");
  public static final Id REAPING_MACHETE = cue("reaping_machete");
  public static final Id RIFT_ARRIVAL = cue("rift_arrival");
  public static final Id RIPOSTE_FOCUS = cue("riposte_focus");
  public static final Id RISING_LUNGE = cue("rising_lunge");
  public static final Id ROOTING_HAMSTRING = cue("rooting_hamstring");
  public static final Id RUIN_WHETSTONE = cue("ruin_whetstone");
  public static final Id SKY_REFILL = cue("sky_refill");
  public static final Id STOLEN_SECOND = cue("stolen_second");
  public static final Id STONE_SPLITTER = cue("stone_splitter");
  public static final Id STORIED_BLADE = cue("storied_blade");
  public static final Id STRIP_THE_FALLEN = cue("strip_the_fallen");
  public static final Id TRENCH_MACHETE = cue("trench_machete");
  public static final Id TROPHY_EDGE = cue("trophy_edge");
  public static final Id WEAVERS_MACHETE = cue("weavers_machete");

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
