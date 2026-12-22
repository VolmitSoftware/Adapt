package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.fx.ProgressMagic.Flight;
import art.arcane.adapt.api.fx.ProgressMagic.Wake;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;

import static java.util.Map.entry;

/**
 * One unbroken stroke for each bundle of adaptations. The path acts out the shared motion,
 * such as the returning throw of Hurler or the interrupted fall of Borrowed Hours.
 * Points use the same tenths of a block as the rank and Masterwork gestures.
 */
final class MasteryFlourishes {
  private MasteryFlourishes() {}

  private static Flight path(Wake wake, int end, int... points) {
    return SkillFlourishes.withWake(SkillFlourishes.ink(0, end, 14, points), wake);
  }

  static final Map<String, Flight> PATHS = Map.ofEntries(
      entry("agility/freerunner", path(Wake.LEAF, 18, -14,4,-4, -8,14,4, -10,19,5, 6,24,2, 15,18,-4, 11,10,-6)),
      entry("agility/long_stride", path(Wake.DUST, 16, -18,4,-9, -10,1,3, -5,4,7, 9,2,4, 19,9,-4)),
      entry("agility/momentum_line", path(Wake.THREAD, 12, 11,8,-8, 8,2,2, -5,2,7, -18,10,9)),
      entry("architect/high_steel", path(Wake.CHIP, 21, -9,1,3, -12,12,4, -11,22,-1, -4,26,-3, 11,25,0)),
      entry("architect/site_stores", path(Wake.THREAD, 17, -16,10,5, -12,16,4, -4,13,-6, 9,9,4, 8,6,6, 5,7,6)),
      entry("axes/armor_breaker", path(Wake.CHIP, 10, -14,24,-3, -8,15,5, 5,9,8, 5,9,8, 13,4,-5)),
      entry("axes/hurler", path(Wake.ECHO, 22, 7,12,7, 17,21,3, 11,27,-3, -9,20,-7, -16,11,2, -6,13,6)),
      entry("axes/ironbark", path(Wake.THORN, 20, 13,1,-5, 9,6,0, 11,12,3, 6,18,2, 7,23,0, 3,26,4)),
      entry("axes/woodsman", path(Wake.LEAF, 20, -13,27,-3, -11,20,0, -16,14,3, -11,10,5, -9,3,4, 4,1,-3)),
      entry("blocking/armorer", path(Wake.CHIP, 18, -10,4,3, -8,12,7, -11,15,4, -4,19,-4, 8,15,4, 9,9,7)),
      entry("blocking/shield_line", path(Wake.THREAD, 15, -15,3,2, -12,11,6, -7,16,9, 6,16,8, 16,11,2)),
      entry("blocking/shieldsmith", path(Wake.EMBER, 16, 8,22,-4, 12,13,5, 10,7,6, 10,7,6, 5,12,9, -4,14,10)),
      entry("blocking/turnabout", path(Wake.GLINT, 13, -18,9,-5, -5,13,7, -5,13,7, -12,18,4, -19,20,-5)),
      entry("brewing/poisoners_rack", path(Wake.INK, 22, 11,23,0, 6,19,5, 12,14,4, 9,9,3, 12,2,-3, 5,1,2)),
      entry("brewing/tonic_rack", path(Wake.SPRAY, 20, -8,2,4, -15,8,0, -8,13,-3, -12,19,3, -6,24,5, 2,26,1)),
      entry("chronos/backstep", path(Wake.ECHO, 19, -12,4,3, -5,8,7, 10,13,4, 10,13,4, -5,8,7, -12,4,3, -16,10,-6)),
      entry("chronos/borrowed_hours", path(Wake.DUST, 23, -10,23,-4, -5,19,2, 7,7,6, 9,5,5, 9,5,5, 14,14,1, 11,20,-3)),
      entry("chronos/still_point", path(Wake.ASH, 21, -17,16,0, -11,12,6, -5,14,8, -5,14,8, -5,14,8, -5,14,8, 2,21,6, 8,24,0)),
      entry("crafting/field_kit", path(Wake.THREAD, 20, 12,3,1, 15,9,2, 10,14,-4, -6,14,-7, -11,18,1, -9,15,6)),
      entry("crafting/production_line", path(Wake.CHIP, 18, -17,9,-4, -12,7,4, -5,11,5, 0,8,8, 7,12,4, 14,10,2, 17,16,-3)),
      entry("discovery/field_guide", path(Wake.LEAF, 21, 1,14,9, -9,19,5, -14,16,2, -11,10,4, 1,13,8, 10,19,4, 14,18,0)),
      entry("discovery/long_road", path(Wake.DUST, 22, -15,1,10, -5,2,7, 2,1,6, 11,2,-1, 14,6,-8, 9,12,-13)),
      entry("discovery/scholar", path(Wake.INK, 18, -12,12,0, -13,16,6, -5,14,9, 3,18,9, 7,17,8, 16,24,2)),
      entry("discovery/survivor", path(Wake.THORN, 18, -14,19,5, -9,11,4, -11,5,3, -4,1,5, 7,3,5, 9,11,1)),
      entry("enchanting/grinders_art", path(Wake.GLINT, 14, 10,20,3, 8,11,6, 14,8,4, 8,11,6, 11,6,4, 17,3,-1)),
      entry("enchanting/soulwright", path(Wake.VEIL, 22, 14,4,-2, 5,11,6, -8,14,6, -11,18,0, -6,23,-4, 6,26,0, 9,23,4)),
      entry("excavation/dowser", path(Wake.THREAD, 18, -14,17,-3, -9,14,2, -10,9,3, -4,7,6, 4,8,7, 8,1,4)),
      entry("excavation/earthshaper", path(Wake.DUST, 19, -17,1,1, -11,2,2, -7,7,4, -3,9,6, 5,4,7, 15,1,-3)),
      entry("excavation/gravediggers_lot", path(Wake.ASH, 20, 12,8,6, 9,1,3, 4,1,4, 7,9,5, 14,16,2, 12,22,-3)),
      entry("excavation/groundbreaker", path(Wake.CHIP, 15, 2,21,7, -7,9,5, -9,1,4, -9,1,4, -14,3,1, -18,1,-6)),
      entry("golemancy/wardens", path(Wake.CHIP, 21, -15,1,0, -14,9,4, -13,18,4, -9,22,-4, 9,21,-5, 14,15,4, 15,2,1)),
      entry("herbalism/field_hand", path(Wake.LEAF, 18, -17,3,-2, -10,7,3, -4,1,5, 3,6,6, 9,1,4, 14,5,2)),
      entry("herbalism/foragers_table", path(Wake.LEAF, 17, 15,15,1, 10,10,3, 12,5,5, 3,6,7, -7,10,6, -9,14,1)),
      entry("herbalism/tended_ground", path(Wake.THORN, 23, -13,1,-5, -5,1,3, 9,1,4, 13,8,1, 9,14,4, 14,19,3, 16,17,0)),
      entry("hunter/cornered", path(Wake.THORN, 13, 15,18,-5, 10,8,1, 8,4,5, 5,6,7, -9,19,9)),
      entry("hunter/stalker", path(Wake.DUST, 18, -17,2,-6, -11,3,0, -9,2,4, -3,4,6, 6,4,7, 14,13,6)),
      entry("hunter/trophy_hunter", path(Wake.THORN, 22, -14,24,0, -14,19,3, -9,20,4, -11,15,4, -5,13,6, 4,17,6, 10,25,3)),
      entry("kinetics/charger", path(Wake.THREAD, 12, -9,4,-12, -8,6,-2, -6,10,7, -2,11,16)),
      entry("kinetics/pikeman", path(Wake.GLINT, 15, 11,3,-4, 8,15,1, 6,26,8, 6,26,8, 8,15,1)),
      entry("kinetics/skyfall", path(Wake.DUST, 16, -11,29,-5, -9,20,1, -6,1,5, -1,2,7, 11,4,6, 15,10,1)),
      entry("nether/fireproof", path(Wake.EMBER, 21, 14,1,1, 7,8,4, 9,13,6, 12,9,3, 16,15,-3, 12,22,1)),
      entry("nether/witherbound", path(Wake.ASH, 21, -7,2,6, -15,11,2, -9,17,-4, -11,22,-2, -7,21,2, -4,28,5)),
      entry("pickaxes/borer", path(Wake.CHIP, 15, -12,12,9, -7,9,5, -10,6,1, -12,9,-3, -9,8,-8, -9,7,-16)),
      entry("pickaxes/ore_reader", path(Wake.GLINT, 22, 15,3,-2, 9,2,4, 7,8,4, 11,10,5, 9,15,4, 12,17,0, 16,22,-4)),
      entry("pickaxes/veinbreaker", path(Wake.CHIP, 13, -16,17,-1, -8,11,1, -12,9,4, -2,7,6, 3,3,6, 14,1,2)),
      entry("ranged/hobbling_shots", path(Wake.THORN, 14, -16,11,-8, -8,6,4, 8,2,4, 10,4,3, 6,4,4)),
      entry("ranged/long_draw", path(Wake.THREAD, 22, 14,12,-5, 10,17,5, 4,17,10, -8,14,5, -10,13,2, -10,13,2, 1,13,18)),
      entry("ranged/skirmisher", path(Wake.DUST, 15, 14,2,8, 7,5,4, -3,8,7, -12,6,3, -14,13,-8)),
      entry("ranged/trickshot", path(Wake.GLINT, 12, -13,3,1, 13,17,5, 13,17,5, 9,21,2, -9,26,-5)),
      entry("rift/blinkstrider", path(Wake.VEIL, 14, -16,4,1, -11,10,5, -10,10,5, 11,14,-4, 10,14,-4, 15,21,3)),
      entry("rift/last_door", path(Wake.INK, 23, -12,1,4, -11,14,3, -8,23,1, 3,26,-4, 12,20,-2, 9,11,4, 4,9,6)),
      entry("seaborne/deepdiver", path(Wake.SPRAY, 22, 15,20,-4, 11,10,-2, 8,3,3, -3,1,6, -12,4,1, -14,9,-2, -10,13,3)),
      entry("seaborne/stormlord", path(Wake.STORM, 16, -13,24,3, -4,19,7, -6,14,8, 6,12,9, 9,3,4, 16,6,-3)),
      entry("seaborne/tideguard", path(Wake.SPRAY, 20, -16,2,2, -10,4,5, -4,11,8, 6,15,7, 13,12,3, 11,8,4, 6,10,5)),
      entry("stealth/knife_work", path(Wake.GLINT, 10, 8,6,-5, 11,8,0, 9,13,6, -8,18,8)),
      entry("stealth/nightcloak", path(Wake.VEIL, 24, -12,1,-6, -15,14,-3, -8,19,2, 1,22,4, 9,17,5, 13,9,1, 11,2,-3)),
      entry("stealth/second_self", path(Wake.ECHO, 18, -7,2,4, -9,12,4, -5,18,2, 4,17,-5, 13,19,-4, 17,11,1)),
      entry("swords/bladedance", path(Wake.GLINT, 19, -15,18,-3, -8,10,6, 7,5,6, 16,13,-1, 9,21,-6, -7,23,3, -14,12,7)),
      entry("swords/single_combat", path(Wake.THREAD, 14, -15,12,4, -8,11,7, -6,15,6, -6,15,6, 12,13,9)),
      entry("swords/venomed_edge", path(Wake.INK, 18, 14,23,-5, 11,18,0, -7,12,9, -11,8,7, -10,2,5, -6,1,4)),
      entry("taming/oathbound", path(Wake.THREAD, 21, -13,6,0, -9,12,6, 3,10,7, 8,15,5, 13,14,1, 8,9,4, 3,10,7)),
      entry("taming/pack_strength", path(Wake.LEAF, 18, -18,2,-4, -11,7,1, -7,5,5, 1,12,8, 7,10,4, 12,17,-1)),
      entry("taming/whistle_call", path(Wake.ECHO, 19, 3,15,5, 8,16,8, 12,21,4, 16,20,1, 18,23,-5, 13,27,-9)),
      entry("tragoul/blood_reserve", path(Wake.INK, 19, -15,3,-2, -11,12,3, -5,14,7, -4,10,8, -6,12,7, -4,15,6)),
      entry("tragoul/bonecaller", path(Wake.ASH, 20, -11,1,3, -9,7,4, -11,9,2, -8,17,6, -9,19,4, -6,26,1)),
      entry("tragoul/charnel", path(Wake.INK, 16, 9,2,-1, 11,5,3, 8,10,4, 8,10,4, 15,22,5, 18,18,2)),
      entry("tragoul/hexed_hide", path(Wake.THORN, 21, 13,4,-1, 8,6,3, 15,12,4, 10,11,6, 13,18,3, 8,15,4, 10,24,1)),
      entry("unarmed/heavy_hands", path(Wake.CHIP, 13, -9,19,0, -14,17,2, -10,8,5, -9,2,6, -9,2,6, -13,4,8)),
      entry("unarmed/rushdown", path(Wake.DUST, 14, 7,8,1, 5,13,9, 9,11,4, 7,13,12, 10,10,6, 3,15,16)),
      entry("unarmed/wrestler", path(Wake.THREAD, 17, -15,7,1, -8,13,5, 7,10,6, 12,14,1, 5,22,-5, -8,17,-6, -14,3,2)));

  static List<Flight> resolve(Id skill, Id mastery) {
    Flight stroke = mastery == null || !Id.ADAPT.equals(mastery.namespace()) ? null : PATHS.get(mastery.path());
    return stroke == null ? ProgressMagic.LEVEL_UP.flights(skill, 1) : List.of(stroke);
  }
}
