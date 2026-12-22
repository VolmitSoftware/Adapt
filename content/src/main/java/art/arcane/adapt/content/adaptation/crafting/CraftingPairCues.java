package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** The coded cues Crafting's adaptations and pair abilities play beyond the skill's declared ones. */
public final class CraftingPairCues {
  private static final List<Id> ALL = new ArrayList<>();
  public static final Id XP_MOTES = cue("xp_motes");
  public static final Id BULK_SPARKS = cue("bulk_sparks");
  public static final Id TINKER_GLYPHS = cue("tinker_glyphs");
  public static final Id PROVISIONER_CRUMBS = cue("provisioner_crumbs");
  public static final Id AIR_RATIONS = cue("air_rations");
  public static final Id DEEP_MASTERWORK = cue("deep_masterwork");
  public static final Id HUNTERS_RATIONS = cue("hunters_rations");
  public static final Id MENDED_EDGE = cue("mended_edge");
  public static final Id RIFT_ARTISAN = cue("rift_artisan");
  public static final Id CUT_FOR_MOTION = cue("cut_for_motion");
  public static final Id CATWALK = cue("catwalk");
  public static final Id WOUND_SPRING = cue("wound_spring");
  public static final Id SPARE_STRAP = cue("spare_strap");
  public static final Id TOWER_BRACE = cue("tower_brace");
  public static final Id RIM_THROW = cue("rim_throw");
  public static final Id NET_MAKER = cue("net_maker");
  public static final Id LEATHER_SMOULDER = cue("leather_smoulder");
  public static final Id SKULL_FORGE = cue("skull_forge");
  public static final Id RECONSTRUCT = cue("reconstruct");
  public static final Id THRIFTY_POP = cue("thrifty_pop");
  public static final Id MASTERWORK_ROLL = cue("masterwork_roll");
  public static final Id TREAT_EAT = cue("treat_eat");
  public static final Id UNEXPLODED = cue("unexploded");
  public static final Id FIELD_SMELTER = cue("field_smelter");
  public static final Id GRID_SMELTER = cue("grid_smelter");
  public static final Id HOMEGROWN = cue("homegrown");
  public static final Id OSSUARY_MEND = cue("ossuary_mend");
  public static final Id POCKET_WHETSTONE = cue("pocket_whetstone");
  public static final Id TIPPING_BATCH = cue("tipping_batch");
  public static final Id UNPICKED_RUNE = cue("unpicked_rune");
  public static final Id ETCHED_REFORGE = cue("etched_reforge");
  public static final Id SCRIBED_LIBRARY = cue("scribed_library");
  public static final Id BLADESMITH = cue("bladesmith");
  public static final Id REWRAP = cue("rewrap");
  public static final Id BACKPACK_CINCH = cue("backpack_cinch");
  public static final Id SHEARS_BREAK = cue("shears_break");
  public static final Id SHEARS_WORN = cue("shears_worn");
  public static final Id LEATHER_REFUSED = cue("leather_refused");
  public static final Id STATION_HUNGRY = cue("station_hungry");
  public static final Id FITTED_TACK = cue("fitted_tack");
  public static final Id CRAFT_SPARK = cue("craft_spark");
  public static final Id FURNACE_PUFF = cue("furnace_puff");
  public static final Id SURVEYORS_REACH = cue("surveyors_reach");
  public static final Id BILL_OF_MATERIALS = cue("bill_of_materials");
  public static final Id AXE_VOLLEY = cue("axe_volley");
  public static final Id BALANCED_HAFT = cue("balanced_haft");
  public static final Id UNMAKING_BLOW = cue("unmaking_blow");
  public static final Id CLOCKWORK_DOUBLE = cue("clockwork_double");
  public static final Id PRACTICED_HANDS = cue("practiced_hands");
  public static final Id STUDIED_PLATE = cue("studied_plate");
  public static final Id SEAM_FINDER = cue("seam_finder");
  public static final Id RELIC_SETTINGS = cue("relic_settings");
  public static final Id TROPHY_FORGED = cue("trophy_forged");
  public static final Id HELLFORGED_SHRUG = cue("hellforged_shrug");
  public static final Id HELLFORGED_TAKE = cue("hellforged_take");
  public static final Id BOWSTRING_SNAP = cue("bowstring_snap");
  public static final Id BOWSTRING_FORGED = cue("bowstring_forged");
  public static final Id STITCHED_COMBO = cue("stitched_combo");
  public static final Id COLLAR_CALL = cue("collar_call");
  public static final Id BREWED_RATIONS = cue("brewed_rations");
  public static final Id LACED_STEEL = cue("laced_steel");
  public static final Id STEEPED_LINING = cue("steeped_lining");
  public static final Id STONEBITER = cue("stonebiter");
  public static final Id EARTHWORK = cue("earthwork");
  public static final Id PACKED_EARTH = cue("packed_earth");
  public static final Id FELT_LINING = cue("felt_lining");
  public static final Id SMOKE_HEM = cue("smoke_hem");
  public static final Id SKULL_MASK = cue("skull_mask");
  public static final Id GOLEM_ARMORY = cue("golem_armory");
  public static final Id FIELD_ASSEMBLY = cue("field_assembly");
  public static final Id FUEL_SURGE = cue("fuel_surge");

  private CraftingPairCues() {
  }

  public static void declare(Declarations declarations) {
    for (Id cue : ALL) {
      declarations.cue(cue, CueSource.renderer());
    }
  }

  /**
   * Plays {@code cue} on {@code player}'s own client alone for {@code ticks}; false when no client of theirs can, so
   * the caller sends its fallback {@code .only(player)}.
   */
  public static boolean playOwn(ContentComponent owner, PlayerRef player, FxCue cue, int ticks) {
    FxAttach attach = Fx.attachOwn(owner, player, cue, FxKind.AESTHETIC);
    if (!attach.active()) {
      return false;
    }
    AdaptApi.scheduler().runEntity(player, attach::end, ticks);
    return true;
  }

  private static Id cue(String name) {
    Id id = Id.adapt("crafting/" + name);
    ALL.add(id);
    return id;
  }
}
