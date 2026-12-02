package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The cues Ranged's pair abilities play beyond the skill's own; most are coded, a few stay data. */
public final class RangedPairCues {
  private static final List<Id> ALL = new ArrayList<>();
  public static final Id ANCHOR_LODGE = cue("anchor_lodge");
  public static final Id AVENGING_SHOT = cue("avenging_shot");
  public static final Id BANK_SHOT_WALLS = cue("bank_shot_walls");
  public static final Id BARBED_ARROWS = cue("barbed_arrows");
  public static final Id BARE_DRAW = cue("bare_draw");
  public static final Id BASH_LIFT = cue("bash_lift");
  public static final Id BASH_SHOT = cue("bash_shot");
  public static final Id BRAMBLE_ARROW = cue("bramble_arrow");
  public static final Id BRUSH_SHOT = cue("brush_shot");
  public static final Id BUNDLED_VOLLEY = cue("bundled_volley");
  public static final Id DIGGING_SHOT = cue("digging_shot");
  public static final Id DISARMING_SHOT = cue("disarming_shot");
  public static final Id GOLDEN_CATCH = cue("golden_catch");
  public static final Id GOLDEN_SHOT = cue("golden_shot");
  public static final Id GOLEM_RICOCHET = cue("golem_ricochet");
  public static final Id HAMSTRING_SHOT = cue("hamstring_shot");
  public static final Id HORSE_ARCHER = cue("horse_archer");
  public static final Id HOT_RICOCHET = cue("hot_ricochet");
  public static final Id JUGGLING_SHOT = cue("juggling_shot");
  public static final Id KEPT_TIPS = cue("kept_tips");
  public static final Id LOFTED_DOSE = cue("lofted_dose");
  public static final Id MARKING_SHOT = cue("marking_shot");
  public static final Id MARROW_ARROWS = cue("marrow_arrows");
  public static final Id MARROW_LOOSE = cue("marrow_loose");
  public static final Id MINING_ARROW = cue("mining_arrow");
  public static final Id NAILED_DOWN = cue("nailed_down");
  public static final Id POLLEN_GROW = cue("pollen_grow");
  public static final Id QUIVER_CRAFT = cue("quiver_craft");
  public static final Id REROLL_SHOT = cue("reroll_shot");
  public static final Id RIFT_FETCH = cue("rift_fetch");
  public static final Id RIFT_SIDE = cue("rift_side");
  public static final Id RUNNING_RELEASE = cue("running_release");
  public static final Id SCARECROW_STANCE = cue("scarecrow_stance");
  public static final Id SILENT_SHOT = cue("silent_shot");
  public static final Id SINKER_ARROWS = cue("sinker_arrows");
  public static final Id SKIPPING_SHOT = cue("skipping_shot");
  public static final Id SKULL_ARROW = cue("skull_arrow");
  public static final Id SOFT_LANDING_RECOVERY = cue("soft_landing_recovery");
  public static final Id SOFTENING_SHOT = cue("softening_shot");
  public static final Id SPLITTING_ARROWS = cue("splitting_arrows");
  public static final Id SPOTTED_PIN = cue("spotted_pin");
  public static final Id SPRAY_RICOCHET = cue("spray_ricochet");
  public static final Id STEADY_AIM = cue("steady_aim");
  public static final Id STONE_RECOVERY = cue("stone_recovery");
  public static final Id TRIP_SHOT = cue("trip_shot");
  public static final Id UNSPENT_QUIVER = cue("unspent_quiver");
  public static final Id VIAL_ARROW = cue("vial_arrow");
  public static final Id WARD_BREAKER = cue("ward_breaker");
  public static final Id WEAK_SPOT = cue("weak_spot");
  public static final Id WET_FLETCHING = cue("wet_fletching");
  public static final Id PEARL_NOCK = cue("pearl_nock");
  public static final Id PEARL_FIZZLE = cue("pearl_fizzle");
  public static final Id SKULL_NOCK = cue("skull_nock");
  public static final Id VIAL_NOCK = cue("vial_nock");
  public static final Id PAVISE_BRACE = cue("pavise_brace");
  public static final Id TRIP_DISARM = cue("trip_disarm");
  private static final Set<Id> DATA = Set.of(BRAMBLE_ARROW, LOFTED_DOSE, REROLL_SHOT);

  private RangedPairCues() {
  }

  public static void declare(Declarations declarations) {
    for (Id cue : ALL) {
      declarations.cue(cue, DATA.contains(cue) ? CueSource.data() : CueSource.renderer());
    }
  }

  private static Id cue(String name) {
    Id id = Id.adapt("ranged/" + name);
    ALL.add(id);
    return id;
  }
}
