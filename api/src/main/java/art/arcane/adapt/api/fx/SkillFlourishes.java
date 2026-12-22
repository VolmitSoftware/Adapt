package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.fx.ProgressMagic.Flight;
import art.arcane.adapt.api.fx.ProgressMagic.Wake;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static java.util.Map.entry;

/**
 * Choreography at the player's feet. Coordinates are in tenths of a block, in x,y,z order.
 * Each line is one continuous gesture. Repeated positions give a catch or pause before release.
 * Level-ups finish within 28 ticks and Masterworks within 56, including their fading tails.
 */
final class SkillFlourishes {
  /** How much wider a rank's strokes draw than the score's widths, so a level-up reads from eight blocks away. */
  static final double RANK_WIDTH = 1.8;

  private SkillFlourishes() {}

  private record Score(PackLook brush, List<Flight> level, List<Flight> master) {}

  static Flight ink(int start, int end, int width, int... points) {
    return stroke(false, start, end, width, points);
  }

  private static Flight gold(int start, int end, int width, int... points) {
    return stroke(true, start, end, width, points);
  }

  private static Flight stroke(boolean gold, int start, int end, int width, int[] points) {
    List<Vec3> knots = new ArrayList<>();
    for (int i = 0; i < points.length; i += 3) {
      knots.add(new Vec3(points[i], points[i + 1], points[i + 2]).multiply(0.1));
    }
    return new Flight(start, end, width * 0.01, gold, knots);
  }

  private static Score score(PackLook brush, Wake wake, Flight a, Flight b,
                             Flight first, Flight second, Flight third, Flight last) {
    return new Score(brush, List.of(withWake(a, wake), withWake(b, wake)),
        List.of(withWake(first, wake), withWake(second, wake), withWake(third, wake), withWake(last, wake)));
  }

  static Flight withWake(Flight f, Wake wake) {
    return new Flight(f.start(), f.end(), f.width(), f.gold(), f.path(), wake);
  }

  private static final Map<String, Score> SKILLS = Map.ofEntries(
      // Two skipping footfalls. The master vaults between walls and slips back under the last leap.
      entry("agility", score(PackLook.FLIGHT_AGILITY, Wake.LEAF,
          ink(0, 10, 11, -13,5,-2, -8,1,4, -3,3,6, 5,13,4),
          gold(6, 17, 8, 3,3,-3, 9,1,1, 13,6,4, 12,17,2),
          ink(0, 13, 15, -21,2,-9, -9,8,4, 1,6,7, 12,2,3, 18,12,-2),
          gold(12, 25, 11, 18,12,-2, 9,24,-6, -6,29,-4, -17,22,3),
          ink(23, 40, 14, -17,22,3, -13,32,8, -1,38,4, 9,36,-4, 14,29,-9),
          gold(31, 45, 7, -18,15,2, -11,10,7, 2,13,6, 17,25,1))),
      // A chalk line climbs a step. Two uneven corbels carry a pitched roof and its crooked chimney.
      entry("architect", score(PackLook.FLIGHT_ARCHITECT, Wake.GLINT,
          ink(0, 15, 10, -13,2,5, -8,2,4, -8,9,4, -3,9,2, -3,16,-4),
          gold(10, 18, 7, -4,16,-4, 3,17,-3, 11,16,3),
          ink(0, 21, 14, -19,1,6, -16,4,4, -16,17,4, -12,19,3, -12,25,2),
          ink(6, 23, 12, 17,1,-7, 14,4,-5, 14,20,-4, 10,24,-2),
          gold(17, 37, 14, -21,21,6, -12,25,2, -3,34,0, 10,24,-2, 18,22,-5),
          gold(34, 46, 8, 7,27,-2, 7,35,-2, 10,38,-1, 8,42,3))),
      // A bite sends a chip spinning. A leaning tree splits at the notch and sheds a last leaf.
      entry("axes", score(PackLook.FLIGHT_AXES, Wake.CHIP,
          ink(0, 9, 17, -9,22,-5, -14,15,3, -11,8,6, -5,5,5),
          gold(8, 18, 9, -5,5,5, -11,10,9, -16,8,6, -18,3,4),
          ink(0, 21, 15, 10,1,-2, 11,13,-4, 10,23,-6, 4,30,-6, 6,36,-5),
          gold(10, 20, 19, -19,19,4, -12,13,9, 1,10,8, 11,13,-4),
          ink(19, 37, 16, 6,36,-5, 15,34,-2, 23,28,4, 27,16,6, 28,2,7),
          gold(21, 46, 7, 5,33,-4, -4,30,1, -2,24,5, -12,20,6, -9,15,4, -14,8,3))),
      // A deflection changes the incoming line. The raised guard catches a blow and buckles outwards.
      entry("blocking", score(PackLook.FLIGHT_BLOCKING, Wake.THORN,
          gold(0, 7, 8, 20,17,4, 13,13,5, 7,11,7),
          ink(6, 16, 15, 7,11,7, 9,15,8, 15,21,6, 18,22,2),
          ink(0, 18, 18, -14,2,4, -14,13,8, -8,22,9, 1,24,8, 9,21,6),
          gold(8, 19, 10, 23,31,10, 16,26,8, 9,21,6),
          ink(18, 34, 19, 9,21,6, 7,17,5, 13,12,7, 15,5,5, 13,2,3),
          gold(20, 43, 11, 9,21,6, 12,28,4, 18,34,-1, 26,36,-7))),
      // A drop sinks into a bubbling draught. Two reagents boil over and lift a twisting plume.
      entry("brewing", score(PackLook.FLIGHT_BREWING, Wake.ASH,
          gold(0, 8, 8, -7,16,5, -6,12,6, -6,5,6),
          ink(7, 18, 13, -6,5,6, -10,9,4, -8,14,1, -12,17,2, -9,21,5),
          gold(0, 15, 8, 13,24,3, 8,20,5, 7,14,7, 4,6,8),
          ink(3, 15, 10, -18,12,0, -11,13,3, -4,8,6, 4,6,8),
          ink(14, 44, 18, 4,6,8, 13,12,6, 9,19,4, -5,23,2, -6,30,-3, 3,35,-6, 1,41,-4),
          gold(21, 39, 8, 11,15,6, 16,20,8, 14,23,10, 17,29,7))),
      // An interrupted stroke rewinds. The same fall arrests in midair and runs backwards in gold.
      entry("chronos", score(PackLook.FLIGHT_CHRONOS, Wake.ECHO,
          ink(0, 9, 12, -11,20,3, -7,16,6, -8,10,7, -4,5,6),
          gold(10, 18, 8, -4,5,6, -8,10,7, -7,16,6, -11,20,3),
          ink(0, 24, 14, -18,33,0, -9,28,6, -10,20,8, -5,14,9, -5,14,9, -5,14,9),
          gold(4, 24, 9, 20,27,-6, 16,18,-1, 10,14,4, 10,14,4, 10,14,4),
          gold(25, 45, 13, -5,14,9, -10,20,8, -9,28,6, -18,33,0),
          ink(26, 39, 10, 10,14,4, 16,18,-1, 20,27,-6))),
      // Thread pulls through a stitch. A shuttle weaves across two loose strands, then cinches them.
      entry("crafting", score(PackLook.FLIGHT_CRAFTING, Wake.THREAD,
          ink(0, 13, 9, -13,9,4, -7,12,7, 1,8,6, 9,11,3),
          gold(5, 17, 8, -5,6,8, -2,13,4, 3,14,6, 4,8,8, 12,7,6),
          ink(0, 23, 10, -18,4,5, -13,12,8, -8,18,4, -7,28,7),
          ink(2, 23, 10, 17,5,2, 11,13,6, 8,19,8, 9,26,4),
          gold(8, 34, 11, -22,8,6, -13,12,4, 0,14,9, 11,13,4, 15,18,7, 8,19,10, -8,18,2, -14,24,6),
          gold(31, 45, 8, -14,24,6, -7,28,7, 0,25,5, 9,26,4, 18,32,0))),
      // A searching mote doubles back. Scouting lights flush a hidden spark out of the grass.
      entry("discovery", score(PackLook.FLIGHT_DISCOVERY, Wake.EMBER,
          ink(0, 12, 8, -14,3,4, -7,5,7, 6,4,6, 11,6,1, 7,7,3),
          gold(11, 18, 11, 7,7,3, 7,14,3, 10,19,2),
          ink(0, 21, 9, -23,8,-5, -13,3,3, -9,6,9, 3,3,11, 10,5,7),
          ink(6, 21, 9, 21,4,4, 14,9,-2, 8,5,-6, 10,5,7),
          gold(20, 35, 13, 10,5,7, 13,14,3, 11,22,0, 4,25,-2, 2,31,0),
          gold(31, 46, 7, 4,25,-2, -7,24,2, -15,28,5, -19,36,6))),
      // A page turns from its corner. The next three lift in a loose fan and ink escapes the spine.
      entry("enchanting", score(PackLook.FLIGHT_ENCHANTING, Wake.THREAD,
          ink(0, 14, 11, 13,9,4, 10,15,6, 1,18,7, -8,15,6, -11,10,3),
          gold(7, 18, 6, 1,11,8, 4,17,5, 1,21,3, -6,23,2),
          ink(0, 21, 14, 18,9,2, 15,18,6, 1,24,8, -12,18,6, -18,12,1),
          gold(6, 24, 9, 16,11,-1, 14,21,3, 0,27,5, -12,23,3, -16,16,-1),
          ink(12, 29, 12, 15,13,-5, 12,24,0, 1,30,2, -9,27,-1, -13,20,-4),
          gold(21, 46, 8, 1,11,8, -4,18,7, 5,26,6, 3,34,3, -7,37,2, -9,34,0))),
      // A shallow scoop tosses dirt. Two furrows peel apart to expose a buried glimmer.
      entry("excavation", score(PackLook.FLIGHT_EXCAVATION, Wake.DUST,
          ink(0, 11, 14, -14,6,3, -9,1,6, -1,1,8, 9,7,6),
          gold(8, 18, 7, 3,3,7, 10,10,8, 15,8,7, 18,1,4),
          ink(0, 17, 17, -6,5,-15, -8,1,-6, -7,1,7, -12,4,13, -21,10,12),
          ink(4, 22, 14, 4,3,-18, 6,1,-3, 5,1,8, 15,7,12, 21,6,9, 23,1,5),
          gold(16, 35, 10, 0,1,8, -4,5,11, -2,15,10, 6,19,8),
          gold(30, 43, 6, 3,18,9, 11,20,3, 16,16,0, 18,8,-1))),
      // A little companion stands up. Feet plant, shoulders lock and a heart jumps into place.
      entry("golemancy", score(PackLook.FLIGHT_GOLEMANCY, Wake.GLINT,
          ink(0, 13, 16, 6,1,1, 10,2,3, 10,9,3, 8,13,3),
          gold(9, 17, 10, 15,6,4, 14,11,6, 10,9,3),
          ink(0, 15, 19, -24,10,1, -17,1,5, -15,3,5, -14,17,5),
          ink(6, 20, 18, 24,8,-5, 18,1,2, 16,4,3, 14,16,4),
          gold(17, 33, 14, -14,17,5, -12,23,4, 1,24,3, 13,22,4, 14,16,4),
          gold(29, 45, 13, -17,3,11, -7,15,13, 3,19,9, 0,12,6, 0,15,5))),
      // A cotyledon unfolds. A vine forks twice and the seed at its tip sails off.
      entry("herbalism", score(PackLook.FLIGHT_HERBALISM, Wake.LEAF,
          ink(0, 17, 9, -6,1,2, -9,6,4, -7,11,3, -10,16,1, -14,15,0),
          gold(8, 16, 6, -7,10,3, -4,13,6, 1,13,7, 3,11,7),
          ink(0, 32, 13, -8,1,3, -13,8,5, -8,16,4, -11,23,-1, -4,31,-4, 3,32,-2),
          ink(9, 24, 10, -10,12,5, -17,17,4, -23,16,1, -22,13,-2),
          gold(17, 34, 10, -11,23,-1, -1,21,5, 9,25,8, 15,24,6, 14,20,4),
          gold(31, 46, 7, 3,32,-2, 9,38,2, 16,37,6, 21,30,4))),
      // Broken tracks become a pounce. A stalking trail changes direction and three claws rake down.
      entry("hunter", score(PackLook.FLIGHT_HUNTER, Wake.THORN,
          ink(0, 9, 9, -12,2,-8, -9,1,-2, -11,2,3, -7,1,7),
          gold(9, 18, 11, -7,1,7, 1,9,10, 10,8,11, 14,2,8),
          ink(0, 24, 10, -19,1,-13, -13,2,-6, -14,1,5, -7,3,11, 3,18,12, 13,24,5),
          gold(22, 35, 12, 10,23,5, 8,19,9, 1,13,11, -4,5,12),
          ink(25, 39, 14, 15,24,4, 13,18,8, 6,11,11, 2,3,11),
          gold(29, 42, 9, 19,22,3, 17,17,7, 12,12,10, 9,6,9))),
      // A bouncing impulse trades axes. The master throws the weight of a fall into a sideways rush.
      entry("kinetics", score(PackLook.FLIGHT_KINETICS, Wake.CHIP,
          ink(0, 9, 14, 8,21,0, 8,17,1, 7,10,3, 7,1,6),
          gold(8, 17, 9, 7,1,6, 1,6,9, -8,7,8, -16,4,6),
          ink(0, 13, 20, -12,38,-3, -11,35,-2, -10,26,0, -9,14,2, -8,1,5),
          gold(12, 26, 14, -8,1,5, -6,11,8, 4,17,10, 16,13,6, 22,3,0),
          ink(25, 38, 17, 22,3,0, 21,12,-6, 14,21,-8, 5,27,-4, -9,28,3),
          gold(35, 45, 9, -4,28,1, -10,27,2, -17,26,3, -28,26,6))),
      // A coal catches. A seam of fire opens, spits and draws two crooked tongues of flame.
      entry("nether", score(PackLook.FLIGHT_NETHER, Wake.ASH,
          ink(0, 17, 15, -9,1,4, -5,7,6, -10,11,4, -8,15,2, -9,20,5),
          gold(4, 13, 8, -7,2,5, -12,5,6, -15,11,2),
          ink(0, 17, 16, -21,1,-5, -10,2,4, -7,1,1, 7,1,7, 16,2,4),
          gold(6, 29, 11, -10,2,4, -16,13,6, -12,18,4, -17,24,-1, -15,30,2),
          ink(15, 44, 21, 7,1,7, 14,11,5, 8,18,6, 11,25,1, 2,33,-4, 5,41,0),
          gold(22, 39, 8, 10,10,6, 17,17,8, 22,16,9, 25,10,8))),
      // A tap opens a vein. A heavy strike runs into two forks and a sliver kicks free.
      entry("pickaxe", score(PackLook.FLIGHT_PICKAXE, Wake.CHIP,
          ink(0, 8, 13, 16,18,-2, 11,11,3, 8,5,5),
          gold(7, 17, 8, 8,5,5, 12,7,6, 11,11,5, 16,14,2),
          ink(0, 14, 19, -10,32,-3, -6,29,4, 3,20,9, 7,6,8),
          gold(13, 30, 9, 7,6,8, 13,9,5, 11,14,3, 18,16,2, 17,21,0, 24,24,-4),
          ink(14, 34, 12, 7,6,8, 1,3,11, -4,7,9, -10,6,6, -12,13,4, -20,17,1),
          gold(29, 44, 8, -12,13,4, -9,21,7, -4,24,11, 1,22,13, 5,15,14))),
      // A taut pull and a loose shot. The master lets the string snap back and splits the shot.
      entry("ranged", score(PackLook.FLIGHT_RANGED, Wake.THORN,
          ink(0, 11, 8, 1,12,6, -6,13,6, -10,13,5, -10,13,5, 1,12,6),
          gold(10, 16, 10, 1,12,6, 10,16,4, 21,19,-1),
          ink(0, 20, 9, 3,19,6, -8,18,6, -15,17,5, -16,17,5, -16,17,5, 4,19,6),
          gold(18, 29, 14, -12,17,5, 0,19,6, 10,21,6, 18,22,5),
          ink(25, 41, 8, 10,21,6, 16,27,4, 21,29,-1, 28,28,-6),
          gold(27, 40, 9, 14,22,6, 18,17,9, 24,12,8, 29,6,5))),
      // A seam tears, then slips sideways. The two lips peel away and a thread sews them shut.
      entry("rift", score(PackLook.FLIGHT_RIFT, Wake.VEIL,
          ink(0, 12, 14, 8,2,3, 6,11,5, 10,13,3, 7,22,2),
          gold(9, 18, 7, 9,16,3, 14,15,1, 12,10,-4, 17,8,-7),
          ink(0, 14, 15, 3,1,7, -3,12,8, 2,17,6, -2,26,5, 4,36,1),
          ink(12, 29, 17, 4,36,1, -11,28,2, -15,16,2, -7,9,6, 3,1,7),
          gold(13, 30, 12, 4,36,1, 11,29,-3, 9,23,-4, 15,12,-1, 3,1,7),
          gold(27, 46, 8, 3,1,7, -7,9,6, 9,11,2, -10,18,3, 9,23,-4, -6,28,3, 4,36,1))),
      // Whitewater curls and collapses. A swell lifts, breaks forward and leaves a low undertow.
      entry("seaborne", score(PackLook.FLIGHT_SEABORNE, Wake.SPRAY,
          ink(0, 15, 13, -16,2,4, -8,4,6, 1,11,8, 10,12,7, 12,7,6, 8,6,5),
          gold(9, 18, 6, 6,12,7, 13,15,9, 17,11,11, 19,3,10),
          ink(0, 26, 20, -26,1,-4, -16,4,0, -11,14,3, -3,22,5, 10,24,7, 17,16,11, 12,11,12),
          gold(12, 29, 11, -10,17,4, -3,26,6, 9,27,10, 21,20,13, 23,4,12),
          ink(21, 35, 14, 15,17,10, 10,9,14, 17,3,15, 26,2,11),
          gold(29, 46, 8, 23,4,12, 11,2,10, 1,4,7, -12,2,4, -22,1,-3))),
      // A step is swept away. Two low decoys part while the true trail vanishes behind the shoulder.
      entry("stealth", score(PackLook.FLIGHT_STEALTH, Wake.VEIL,
          gold(0, 6, 5, 9,2,-3, 7,1,1, 8,1,4),
          ink(4, 17, 8, 13,3,6, 8,2,4, 4,3,1, 1,4,-6, -4,6,-9),
          ink(0, 14, 9, 1,2,8, -8,1,6, -14,4,2, -21,2,-5),
          ink(3, 19, 7, 1,2,8, 9,2,9, 14,5,3, 18,3,-7),
          gold(12, 25, 6, -21,2,-5, -16,8,-4, -9,12,-6, -5,17,-7),
          ink(21, 42, 9, -9,12,-6, -5,17,-7, 3,19,-8, 6,14,-12, 2,9,-16))),
      // A cut reverses along the tip. A low feint leads into a rising cut and a long follow-through.
      entry("swords", score(PackLook.FLIGHT_SWORDS, Wake.GLINT,
          ink(0, 8, 15, -15,5,2, -9,9,7, 4,16,9, 13,20,2),
          gold(8, 15, 7, 13,20,2, 10,16,7, 2,12,10),
          ink(0, 11, 12, -18,10,-3, -10,6,7, 6,4,11, 15,7,8),
          gold(10, 20, 16, 15,7,8, 10,16,11, -4,24,8, -16,28,-2),
          ink(20, 33, 19, -16,28,-2, -19,22,6, -8,15,12, 9,13,11, 21,18,3),
          gold(28, 43, 7, 8,13,11, 17,15,8, 24,22,0, 21,26,-5))),
      // A small hop answers a call. Two playful chases meet and a tail wags.
      entry("taming", score(PackLook.FLIGHT_TAMING, Wake.THREAD,
          gold(0, 8, 7, -3,12,4, -9,8,6, -12,4,5),
          ink(7, 18, 11, -17,2,1, -12,4,5, -9,9,6, -6,8,6, -5,2,4),
          ink(0, 22, 12, -24,3,0, -17,10,5, -11,2,8, -4,9,9, 3,2,8, 9,6,4),
          gold(3, 23, 8, -20,1,-6, -14,5,1, -9,1,3, -2,5,6, 5,2,5, 9,6,4),
          ink(21, 36, 10, 9,6,4, 14,14,3, 11,10,6, 17,13,5, 13,9,6, 18,11,4),
          gold(30, 45, 8, 3,15,4, 9,13,4, 10,7,5, 7,5,5))),
      // A pulse draws a droplet home. A pair of veins feeds two uneven beats.
      entry("tragoul", score(PackLook.FLIGHT_TRAGOUL, Wake.INK,
          ink(0, 12, 12, -16,5,3, -9,4,6, -6,10,7, -2,13,5),
          gold(11, 18, 8, -2,13,5, -4,16,7, -2,12,6),
          ink(0, 20, 13, -24,4,0, -13,8,2, -17,14,4, -9,20,6, -2,13,6),
          ink(4, 20, 10, 20,1,5, 12,10,2, 15,16,-1, 8,19,6, -2,13,6),
          gold(19, 31, 17, -2,13,6, -6,18,8, -5,21,7, -2,13,6),
          ink(32, 44, 12, -2,13,6, 2,19,8, 3,17,6, -2,13,6))),
      // Two short jabs. A heavy uppercut lifts the last fleck free.
      entry("unarmed", score(PackLook.FLIGHT_UNARMED, Wake.DUST,
          ink(0, 6, 13, -5,10,-3, -7,13,2, -6,13,11),
          gold(9, 15, 11, 6,8,-4, 8,10,1, 5,11,13),
          ink(0, 8, 15, -7,9,-4, -8,12,4, -4,14,14),
          gold(9, 16, 12, 7,11,-5, 9,14,4, 4,15,16),
          ink(17, 31, 20, -6,12,-3, -11,5,2, -10,9,8, -6,19,13, 1,27,9),
          gold(29, 44, 9, -2,24,11, 5,31,7, 12,33,4, 17,30,2))));

  static PackLook brush(Id skill) {
    Score score = find(skill);
    return score == null ? PackLook.STAR : score.brush();
  }

  private static Score find(Id skill) {
    return skill != null && Id.ADAPT.equals(skill.namespace()) ? SKILLS.get(skill.path()) : null;
  }

  static List<Flight> resolve(ProgressMagic event, Id skill, int level) {
    Score score = find(skill);
    if (score == null) {
      return event.flights();
    }
    return switch (event) {
      case MASTERWORK -> score.master();
      case LEVEL_UP -> grow(score, level);
      default -> event.flights();
    };
  }

  // Each stroke has a skill-specific bend. Across groups of five, the entry and release
  // change independently. Eight depth and height variations keep the joins fixed through rank 1,000.
  private static List<Flight> grow(Score score, int level) {
    if (level < 1) {
      return score.level().stream().map((Flight f) -> new Flight(f.start(), f.end(), f.width() * RANK_WIDTH, f.gold(), f.path(), f.wake())).toList();
    }
    double reach = 1 + .38 * (level - 1D) / (level + 24D);
    double emphasis = switch (level % 5) {
      case 1 -> -.65;
      case 2 -> .4;
      case 3 -> -.35;
      case 4 -> 1;
      default -> 0;
    };
    int phrase = (level - 1) / 5;
    return score.level().stream().map(f -> {
      List<Vec3> path = new ArrayList<>();
      int last = f.path().size() - 1;
      boolean rewind = score.brush() == PackLook.FLIGHT_CHRONOS && f.gold();
      for (int i = 0; i <= last; i++) {
        Vec3 knot = f.path().get(i);
        if (i != 0 && i != last) {
          double u = (rewind ? last - i : i) / (double) last;
          Vec3 bend = accent(score.brush(), f.gold(), u);
          knot = aboveGround(knot.add(bend.multiply(4 * u * (1 - u) * emphasis)));
        }
        path.add(knot.multiply(reach));
      }
      // Keep the unembellished two-stroke signature at level fifteen.
      if (level != 15) {
        if (rewind) {
          Collections.reverse(path);
        }
        Vec3 flick = flick(score.brush());
        if (f.gold() && !rewind) {
          flick = new Vec3(-flick.x(), flick.y(), -flick.z());
        }
        Vec3 start = path.get(0);
        Vec3 end = path.get(last);
        Vec3 entry = start.add(path.get(1)).multiply(.5);
        Vec3 exit = end.add(path.get(last - 1)).multiply(.5);
        double pull = turn(phrase % 5);
        double release = turn((phrase / 5) % 5);
        int beat = (phrase / 25) % 8;
        double drift = (beat % 4 - 1.5) * .14;
        Vec3 lead = flick.multiply(pull).add(0, (beat < 4 ? .18 : -.18), drift);
        Vec3 follow = flick.multiply(release).add(drift, beat < 4 ? -.08 : .18, 0);
        path.add(last, aboveGround(exit.add(follow.multiply(reach))));
        path.add(1, aboveGround(entry.add(lead.multiply(reach))));
        if (rewind) {
          Collections.reverse(path);
        }
      }
      return new Flight(f.start(), f.end(), f.width() * RANK_WIDTH, f.gold(), path, f.wake());
    }).toList();
  }

  private static Vec3 aboveGround(Vec3 knot) {
    return new Vec3(knot.x(), Math.max(.06, knot.y()), knot.z());
  }

  private static double turn(int step) {
    return switch (step) {
      case 0 -> 0;
      case 1 -> .65;
      case 2 -> -.5;
      case 3 -> 1.15;
      default -> -1;
    };
  }

  /** Direction of the secondary motion, from the spring of a footfall to the recoil of a jab. */
  private static Vec3 flick(PackLook brush) {
    return switch (brush) {
      case FLIGHT_AGILITY -> new Vec3(.26, .42, -.13);
      case FLIGHT_ARCHITECT -> new Vec3(-.4, 0, .07);
      case FLIGHT_AXES -> new Vec3(-.37, .13, .27);
      case FLIGHT_BLOCKING -> new Vec3(.26, -.18, -.37);
      case FLIGHT_BREWING -> new Vec3(-.32, .22, .13);
      case FLIGHT_CHRONOS -> new Vec3(-.43, .19, -.08);
      case FLIGHT_CRAFTING -> new Vec3(.23, -.28, .31);
      case FLIGHT_DISCOVERY -> new Vec3(.42, .23, -.18);
      case FLIGHT_ENCHANTING -> new Vec3(.26, .36, .23);
      case FLIGHT_EXCAVATION -> new Vec3(-.32, .26, -.08);
      case FLIGHT_GOLEMANCY -> new Vec3(.38, .11, -.21);
      case FLIGHT_HERBALISM -> new Vec3(-.38, .28, .12);
      case FLIGHT_HUNTER -> new Vec3(.31, .08, -.34);
      case FLIGHT_KINETICS -> new Vec3(-.42, -.08, .17);
      case FLIGHT_NETHER -> new Vec3(.36, .24, -.16);
      case FLIGHT_PICKAXE -> new Vec3(.28, -.32, .18);
      case FLIGHT_RANGED -> new Vec3(-.38, .17, .09);
      case FLIGHT_RIFT -> new Vec3(.29, -.16, -.38);
      case FLIGHT_SEABORNE -> new Vec3(.33, .36, .05);
      case FLIGHT_STEALTH -> new Vec3(-.27, .07, .36);
      case FLIGHT_SWORDS -> new Vec3(.38, -.23, .17);
      case FLIGHT_TAMING -> new Vec3(-.26, .36, -.12);
      case FLIGHT_TRAGOUL -> new Vec3(-.33, -.28, .17);
      case FLIGHT_UNARMED -> new Vec3(.24, .19, -.39);
      default -> throw new IllegalArgumentException("Missing level gesture for " + brush);
    };
  }

  private static Vec3 accent(PackLook brush, boolean answer, double u) {
    double side = answer ? -1 : 1;
    double swing = u * 2 - 1;
    return switch (brush) {
      case FLIGHT_AGILITY -> new Vec3(.27 * side, .42 * u, -.19);
      case FLIGHT_ARCHITECT -> new Vec3(answer ? 0 : -.31, answer ? .34 : 0, .08);
      case FLIGHT_AXES -> new Vec3(-.24, -.28 * side, .44 * swing);
      case FLIGHT_BLOCKING -> new Vec3(.32 * swing, .12, -.47 * side);
      case FLIGHT_BREWING -> new Vec3(.45 * swing, -.4 * side, .17);
      case FLIGHT_CHRONOS -> new Vec3(-.38 * swing, .22, -.23);
      case FLIGHT_CRAFTING -> new Vec3(.2 * side, -.16, .46 * side);
      case FLIGHT_DISCOVERY -> new Vec3(.39 * side, .38 * swing, -.36 * u);
      case FLIGHT_ENCHANTING -> new Vec3(-.28 * u, .45 * u, .34 * side);
      case FLIGHT_EXCAVATION -> new Vec3(.35, answer ? .4 : -.17, -.23 * swing);
      case FLIGHT_GOLEMANCY -> new Vec3(.28 * side, answer ? .4 : -.12, .16);
      case FLIGHT_HERBALISM -> new Vec3(-.43 * side * u, .23, .15 * swing);
      case FLIGHT_HUNTER -> new Vec3(.46 * swing, .13, .32 * side);
      case FLIGHT_KINETICS -> new Vec3(.35 * side, .45 * swing, -.08);
      case FLIGHT_NETHER -> new Vec3(.37 * swing, .31 * u, -.21 * side);
      case FLIGHT_PICKAXE -> new Vec3(.32 * u, -.42 * side, -.14);
      case FLIGHT_RANGED -> new Vec3(answer ? .38 : -.47, .21 * u, .17 * side);
      case FLIGHT_RIFT -> new Vec3(-.27 * side, .14 * swing, .5 * side);
      case FLIGHT_SEABORNE -> new Vec3(-.24 * u, .34 * side, .49 * swing);
      case FLIGHT_STEALTH -> new Vec3(-.41 * swing, -.22, -.32);
      case FLIGHT_SWORDS -> new Vec3(.49 * u * side, .28 * side, .26);
      case FLIGHT_TAMING -> new Vec3(.31 * side, .44 * (1 - u), .12);
      case FLIGHT_TRAGOUL -> new Vec3(-.27 * swing, .35 * side, .19 * u);
      case FLIGHT_UNARMED -> new Vec3(.24 * side, -.11, .48 * u);
      default -> throw new IllegalArgumentException("Missing level gesture for " + brush);
    };
  }
}
