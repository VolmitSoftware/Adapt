package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** The cues Hunter's pair abilities play beyond the skill's own: coded unless declared as data. */
public final class HunterPairCues {
  private static final List<Id> CODED = new ArrayList<>();
  private static final List<Id> DATA = new ArrayList<>();
  public static final Id TRAIL_CLOSER = cue("trail_closer");
  public static final Id HUNTED_BLINK = data("hunted_blink");
  public static final Id EMBER_SNARE = cue("ember_snare");
  public static final Id FIELD_DRESSING = cue("field_dressing");
  public static final Id STOOPING_STRIKE = cue("stooping_strike");
  public static final Id RUN_THROUGH = cue("run_through");
  public static final Id IRON_ADRENALINE = cue("iron_adrenaline");
  public static final Id NETHER_TROPHIES = cue("nether_trophies");
  public static final Id HUNTERS_LARDER = cue("hunters_larder");
  public static final Id SHADOW_MEND = cue("shadow_mend");
  public static final Id WOUNDED_CHARGE = cue("wounded_charge");
  public static final Id DESPERATE_BLEED = cue("desperate_bleed");
  public static final Id ENCHANTED_QUARRY = cue("enchanted_quarry");
  public static final Id FIRE_BLOODED = cue("fire_blooded");
  public static final Id HONED_FOCUS = cue("honed_focus");
  public static final Id LONG_GAME = cue("long_game");
  public static final Id LUCKY_CRAFT = cue("lucky_craft");
  public static final Id TRIPPING_GROUND = cue("tripping_ground");
  public static final Id SEA_TROPHIES = cue("sea_trophies");
  public static final Id SPAWNER_HUNT = cue("spawner_hunt");
  public static final Id TRAIL_POUNCE = cue("trail_pounce");
  public static final Id TROPHY_BONES = cue("trophy_bones");
  public static final Id MARKED_DOSE = cue("marked_dose");
  public static final Id REFLEX_READY = cue("reflex_ready");
  public static final Id BITTER_BLOOD = cue("bitter_blood");
  public static final Id TROPHY_TOME = cue("trophy_tome");
  public static final Id CLEAN_FIST = cue("clean_fist");
  public static final Id BRACED_FURY = cue("braced_fury");
  public static final Id SNARING_WALL = cue("snaring_wall");
  public static final Id AMBUSH = cue("ambush");
  public static final Id BRAMBLE_GROUND = cue("bramble_ground");
  public static final Id BLEEDING_SNARE = cue("bleeding_snare");
  public static final Id FIRST_TROPHY = cue("first_trophy");
  public static final Id GO_TO_GROUND = cue("go_to_ground");
  public static final Id GO_TO_GROUND_BURST = cue("go_to_ground_burst");
  public static final Id GRIT_BLIND = cue("grit_blind");
  public static final Id WOUND_CLOCK = cue("wound_clock");
  public static final Id REPRISE = cue("reprise");
  public static final Id SLOW_BLOOD = cue("slow_blood");
  public static final Id ROUSE = cue("rouse");
  public static final Id PEARL_ARRIVE = cue("pearl_arrive");
  public static final Id PEARL_TAG = cue("pearl_tag");
  public static final Id SNARE_ALARM = cue("snare_alarm");
  public static final Id PATIENT_FINISH = cue("patient_finish");
  public static final Id SHARED_INSTINCT = cue("shared_instinct");
  public static final Id SPOOKED_SHOT = cue("spooked_shot");
  public static final Id SPOOKED_PIN = cue("spooked_pin");
  public static final Id SNARE_RIFT = cue("snare_rift");
  public static final Id SKYFANG_DIVE = cue("skyfang_dive");
  public static final Id SKYFANG_STRIKE = cue("skyfang_strike");
  public static final Id RUN_DOWN = cue("run_down");
  public static final Id RUN_DOWN_CARRY = cue("run_down_carry");
  public static final Id NEAR_MISS = cue("near_miss");
  public static final Id SNAP_COVER = cue("snap_cover");
  public static final Id KILLING_PEN = cue("killing_pen");
  public static final Id SITE_WATCH = cue("site_watch");
  public static final Id DEADFALL = cue("deadfall");
  public static final Id MARKING_THROW = cue("marking_throw");
  public static final Id WILD_TURN = cue("wild_turn");

  private HunterPairCues() {
  }

  public static void declare(Declarations declarations) {
    for (Id cue : CODED) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : DATA) {
      declarations.cue(cue, CueSource.data());
    }
  }

  private static Id cue(String name) {
    Id id = Id.adapt("hunter/" + name);
    CODED.add(id);
    return id;
  }

  private static Id data(String name) {
    Id id = Id.adapt("hunter/" + name);
    DATA.add(id);
    return id;
  }
}
