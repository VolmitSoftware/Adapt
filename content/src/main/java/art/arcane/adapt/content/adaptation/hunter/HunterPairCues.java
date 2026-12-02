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
  public static final Id GHOST_SLIDE = data("ghost_slide");
  public static final Id TRAIL_CLOSER = cue("trail_closer");
  public static final Id HUNTED_BLINK = data("hunted_blink");
  public static final Id EMBER_SNARE = cue("ember_snare");
  public static final Id FIELD_DRESSING = cue("field_dressing");
  public static final Id BARK_MEND = cue("bark_mend");
  public static final Id BIG_GAME_BREACH = cue("big_game_breach");
  public static final Id BIG_GAME_SUNDER = cue("big_game_sunder");
  public static final Id IRON_ADRENALINE = cue("iron_adrenaline");
  public static final Id NETHER_TROPHIES = cue("nether_trophies");
  public static final Id ROOTED_STAND = cue("rooted_stand");
  public static final Id SHADOW_MEND = cue("shadow_mend");
  public static final Id WOUNDED_CHARGE = cue("wounded_charge");
  public static final Id WOUNDED_SWING = cue("wounded_swing");
  public static final Id DESPERATE_BLEED = cue("desperate_bleed");
  public static final Id ENCHANTED_QUARRY = cue("enchanted_quarry");
  public static final Id FIRE_BLOODED = cue("fire_blooded");
  public static final Id HONED_FOCUS = cue("honed_focus");
  public static final Id LONG_GAME = cue("long_game");
  public static final Id LUCKY_CRAFT = cue("lucky_craft");
  public static final Id LUCKY_SIFTING = cue("lucky_sifting");
  public static final Id SEA_TROPHIES = cue("sea_trophies");
  public static final Id SPAWNER_HUNT = cue("spawner_hunt");
  public static final Id TRAIL_POUNCE = cue("trail_pounce");
  public static final Id TROPHY_BONES = cue("trophy_bones");
  public static final Id TROPHY_REAGENTS = cue("trophy_reagents");
  public static final Id TROPHY_TOME = cue("trophy_tome");
  public static final Id CLEAN_FIST = cue("clean_fist");
  public static final Id RUNNING_KILL = cue("running_kill");
  public static final Id TUSK_GUARD = cue("tusk_guard");
  public static final Id AMBUSH = cue("ambush");
  public static final Id BAIT_SET = cue("bait_set");
  public static final Id BAIT_TAKE = cue("bait_take");
  public static final Id BLEEDING_SNARE = cue("bleeding_snare");
  public static final Id FIRST_TROPHY = cue("first_trophy");
  public static final Id GO_TO_GROUND = cue("go_to_ground");
  public static final Id HUNTED_MARK = cue("hunted_mark");
  public static final Id ROUSE = cue("rouse");
  public static final Id PEARL_ARRIVE = cue("pearl_arrive");
  public static final Id PEARL_TAG = cue("pearl_tag");
  public static final Id SNARE_ALARM = cue("snare_alarm");
  public static final Id PATIENT_FINISH = cue("patient_finish");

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
