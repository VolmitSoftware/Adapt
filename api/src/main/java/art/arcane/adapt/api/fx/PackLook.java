package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.PackLookViewers;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * An effect model of the Adapt resource pack, shown by an item display to players whose client loaded the pack: the
 * client mod's shells, rings, hoops, cards and beams over the same textures, and the curtain, edge and corner cards
 * a work area is drawn with. Every model is one block in radius or height, so the display's scale sizes it; a ring or shell is
 * centred on the display, a hoop, card or beam stands half a block either side of it. {@link #item} tints it.
 * A player without the pack sees nothing of these, so route by {@link #viewer} and keep a block rig for the rest.
 */
@ApiStatus.Experimental
public enum PackLook {
  STASIS_SMALL("stasis_t2"), STASIS("stasis_t4"), STASIS_LARGE("stasis_t8"),
  SAND_SMALL("sand_t2"), SAND("sand_t4"), SAND_LARGE("sand_t8"),
  BLOOD_SMALL("blood_t2"), BLOOD("blood_t4"), BLOOD_LARGE("blood_t8"),
  VEIL_SMALL("veil_t2"), VEIL("veil_t4"), VEIL_LARGE("veil_t8"),
  WARD("ward_t2"), HOUR_CAGE("hour_cage"),
  RUNE_RING("rune_ring"), RUNE_RING_WIDE("rune_ring_wide"), GLYPH_RING("glyph_ring"), TIME_DIAL("time_dial"),
  TIME_HAND("time_hand"), HOUR_DIAL("hour_dial"), HOUR_HAND("hour_hand"), EDGE_RING("edge_ring"), WAVE_RING("wave_ring"),
  GATE_RING("gate_ring"), BLUEPRINT_RING("blueprint_ring"), EMBER_RING("ember_ring"), FOAM_RING("foam_ring"),
  GUST_RING("gust_ring"), SHOCK_RING("shock_ring"),
  LIGHT_RISE("light_rise"), RUNE_HOOP("rune_hoop"), GLYPH_HOOP("glyph_hoop"), GATE_COIL("gate_coil"),
  FLAME_HOOP("flame_hoop"), SOUL_HOOP("soul_hoop"), SPLASH_HOOP("splash_hoop"), SWIRL_HOOP("swirl_hoop"),
  HOUR_RIBS("hour_ribs"),
  STAR("star"), IMPACT("impact"), GLYPH("glyph"), RIFT_TEAR("rift_tear"), RIFT_CRACK("rift_crack"), FRACTURE("fracture"),
  BEAM("beam"), BOLT("bolt"), TETHER("tether"), STREAK("streak"), STRAND("strand"), RIFT_THREAD("rift_thread"),
  FLAME("flame"), SOUL_FLAME("soul_flame"), RIPPLE("ripple"), CRACK("crack"),
  RANGE_CURTAIN("range_curtain"), RANGE_EDGE("range_edge"), RANGE_CORNER("range_corner"),
  FLIGHT_AGILITY("flight_agility"),
  FLIGHT_ARCHITECT("flight_architect"),
  FLIGHT_AXES("flight_axes"),
  FLIGHT_BLOCKING("flight_blocking"),
  FLIGHT_BREWING("flight_brewing"),
  FLIGHT_CHRONOS("flight_chronos"),
  FLIGHT_CRAFTING("flight_crafting"),
  FLIGHT_DISCOVERY("flight_discovery"),
  FLIGHT_ENCHANTING("flight_enchanting"),
  FLIGHT_EXCAVATION("flight_excavation"),
  FLIGHT_GOLEMANCY("flight_golemancy"),
  FLIGHT_HERBALISM("flight_herbalism"),
  FLIGHT_HUNTER("flight_hunter"),
  FLIGHT_KINETICS("flight_kinetics"),
  FLIGHT_NETHER("flight_nether"),
  FLIGHT_PICKAXE("flight_pickaxe"),
  FLIGHT_RANGED("flight_ranged"),
  FLIGHT_RIFT("flight_rift"),
  FLIGHT_SEABORNE("flight_seaborne"),
  FLIGHT_STEALTH("flight_stealth"),
  FLIGHT_SWORDS("flight_swords"),
  FLIGHT_TAMING("flight_taming"),
  FLIGHT_TRAGOUL("flight_tragoul"),
  FLIGHT_UNARMED("flight_unarmed"),
  FRAGMENT("fragment"), PLATE("plate"), SHARD("shard"), SEAM("seam"), STRUT("strut");

  /** How many weaker copies every model has, for fading out in steps. */
  public static final int FADES = 2;
  private static final Id CARRIER = Id.minecraft("firework_star");
  private static final double TILE_BLOCKS = 4D;

  private final String model;

  PackLook(String model) {
    this.model = model;
  }

  /** The model's name in the pack, under {@code adapt:fx/}. */
  public String modelName() {
    return model;
  }

  /** The item model at {@code fade}: 0 full, up to {@link #FADES} weakest. */
  public Id model(int fade) {
    int step = Math.max(0, Math.min(FADES, fade));
    return Id.adapt("fx/" + (step == 0 ? model : model + "_f" + step));
  }

  /** The item an item display shows for this model at {@code fade}, tinted {@code tint}; null keeps the texture's own colours. */
  public @Nullable ItemRef item(@Nullable Rgb tint, int fade) {
    ItemRef item = AdaptApi.platform().host().items().create(CARRIER, 1);
    if (item == null || item.isEmpty()) {
      return null;
    }
    item.setItemModel(model(fade));
    if (tint != null) {
      item.setFireworkStarColor(tint);
    }
    return item;
  }

  /** Of three shells tiled for small, medium and large spheres, the one whose tiles come closest to world size at {@code radius}. */
  public static PackLook sized(PackLook small, PackLook medium, PackLook large, double radius) {
    long tiles = Math.round(Math.PI * 2D * radius / TILE_BLOCKS);
    return tiles <= 3 ? small : tiles <= 6 ? medium : large;
  }

  /** Whether {@code viewer}'s client loaded the pack, so it can draw these models. */
  public static boolean loaded(PlayerRef viewer) {
    return viewer != null && Engine.port(PackLookViewers.class, PackLookViewers.NONE).loaded(viewer);
  }

  /** A viewer a pack rig is for: one whose client draws no cues itself and loaded the pack. */
  public static boolean viewer(PlayerRef viewer) {
    return DisplayRig.fallbackViewer(viewer) && loaded(viewer);
  }

  /** A viewer the block rig is for: one whose client draws no cues itself and has no pack. */
  public static boolean plainViewer(PlayerRef viewer) {
    return DisplayRig.fallbackViewer(viewer) && !loaded(viewer);
  }
}
