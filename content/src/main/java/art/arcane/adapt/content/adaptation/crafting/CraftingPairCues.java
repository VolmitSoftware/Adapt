package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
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
  public static final Id RUNNING_BENCH = cue("running_bench");
  public static final Id NET_MAKER = cue("net_maker");
  public static final Id LEATHER_SMOULDER = cue("leather_smoulder");
  public static final Id SKULL_FORGE = cue("skull_forge");
  public static final Id RECONSTRUCT = cue("reconstruct");
  public static final Id THRIFTY_POP = cue("thrifty_pop");
  public static final Id MASTERWORK_ROLL = cue("masterwork_roll");
  public static final Id CLAY_THRIFT = cue("clay_thrift");
  public static final Id TREAT_EAT = cue("treat_eat");
  public static final Id FAMILIAR_REWIND = cue("familiar_rewind");
  public static final Id FIELD_SMELTER = cue("field_smelter");
  public static final Id GRID_SMELTER = cue("grid_smelter");
  public static final Id HOMEGROWN = cue("homegrown");
  public static final Id OSSUARY_MEND = cue("ossuary_mend");
  public static final Id PATCH_KIT = cue("patch_kit");
  public static final Id POCKET_WHETSTONE = cue("pocket_whetstone");
  public static final Id TIPPING_BATCH = cue("tipping_batch");
  public static final Id UNPICKED_RUNE = cue("unpicked_rune");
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

  private CraftingPairCues() {
  }

  public static void declare(Declarations declarations) {
    for (Id cue : ALL) {
      declarations.cue(cue, CueSource.renderer());
    }
  }

  private static Id cue(String name) {
    Id id = Id.adapt("crafting/" + name);
    ALL.add(id);
    return id;
  }
}
