package art.arcane.adapt.engine.mutation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

import static java.util.Map.entry;

/**
 * A private acknowledgement beside the main hand, useful when the actual effect happens out of view.
 * The lead begins a movement, its partner finishes it. Each mark is emitted just once, all of them by
 * {@link #LAST_TICK}. Coordinates are centimetres relative to the hand point, positive outwards and upwards.
 */
record MutationGesture(Vec3 start, Vec3 bend, Vec3 end, int bendTick, int endTick) {
  /** The tick of the last mark: a gesture is in view for at most four ticks. */
  static final int LAST_TICK = 3;

  // Authored timings run up to six ticks; they keep their order and fold into the four-tick window.
  MutationGesture {
    bendTick = Math.clamp(bendTick, 1, LAST_TICK - 1);
    endTick = Math.clamp(endTick, bendTick + 1, LAST_TICK);
  }

  private record Stroke(Vec3 start, Vec3 bend, int ticks) {}
  private record Hand(Stroke first, Stroke second, Stroke third, Vec3 finish, int delay) {
    Stroke stroke(AbilitySlot slot) {
      return switch (slot) {
        case FIRST -> first;
        case SECOND -> second;
        case THIRD -> third;
      };
    }
  }

  private static Stroke move(int ticks, int x, int y, int toX, int toY) {
    return new Stroke(new Vec3(x, y, 0), new Vec3(toX, toY, 0), ticks);
  }

  private static Hand hand(Stroke first, Stroke second, Stroke third, int x, int y, int delay) {
    return new Hand(first, second, third, new Vec3(x, y, 0), delay);
  }

  // Each line starts with the three signature slots in order, then the motion when this skill answers.
  private static final Map<String, Hand> HANDS = Map.ofEntries(
      // Agility bounds, skims or catches. A second foot lands slightly higher.
      entry("agility", hand(move(1, -10,-4, 0,6), move(2, -12,-3, 1,-5), move(1, 9,-6, 4,4), 7,5,1)),
      // Architect lifts into place, throws or loosens a joint.
      entry("architect", hand(move(3, -5,-8, -5,4), move(1, -8,1, 2,6), move(2, 6,7, 5,0), 8,0,2)),
      // A descending bite, overhand throw or piece of bark closing over a cut.
      entry("axes", hand(move(1, 9,8, -1,-3), move(1, -10,0, 4,7), move(3, 6,-6, 3,2), -6,-7,1)),
      entry("blocking", hand(move(1, -9,6, -3,0), move(1, 8,1, -4,3), move(3, 5,-8, -3,-3), -4,6,2)),
      entry("brewing", hand(move(2, 1,9, 0,-3), move(3, 4,-8, -1,1), move(2, -7,4, -2,7), 2,8,3)),
      // Chronos pauses on borrowed time, doubles back on a recall or slips out of a catch.
      entry("chronos", hand(move(3, -7,6, -1,0), move(2, 3,1, -9,3), move(1, 4,-4, 2,-5), -8,2,3)),
      entry("crafting", hand(move(2, -7,-6, 4,-1), move(1, 1,6, -2,-2), move(2, -10,4, 0,2), 5,-3,2)),
      entry("discovery", hand(move(3, -11,1, -3,5), move(2, 10,3, -1,1), move(3, -6,-3, 3,2), 9,3,3)),
      entry("enchanting", hand(move(3, 0,-8, -4,2), move(2, 8,-3, -2,-5), move(3, -5,2, 3,7), -3,8,3)),
      entry("excavation", hand(move(1, -2,7, -5,-4), move(2, 11,-2, -3,-7), move(1, -9,-6, 2,2), 1,-8,2)),
      entry("golemancy", hand(move(2, -8,-6, -3,3), move(1, 6,5, -2,0), move(3, 8,-6, 6,4), 6,1,3)),
      // Herbalism nips a stem, sows along a furrow or pushes up a new shoot.
      entry("herbalism", hand(move(2, -4,6, 1,1), move(2, -8,0, 2,-3), move(3, 2,-7, -2,4), 4,7,3)),
      entry("hunter", hand(move(1, 10,-6, 3,4), move(2, 9,2, 0,-1), move(2, -9,-4, -2,-1), -7,-2,1)),
      entry("kinetics", hand(move(1, 4,9, 1,-5), move(1, -9,4, 4,-2), move(2, 6,4, 0,-4), 7,-6,1)),
      entry("nether", hand(move(1, -6,-7, 2,0), move(2, 7,-5, 0,4), move(3, -5,8, 3,-2), -1,9,2)),
      entry("pickaxe", hand(move(1, 7,9, -4,-2), move(1, 9,4, -3,1), move(2, -9,-2, 1,3), -3,-6,1)),
      entry("ranged", hand(move(3, -6,2, 5,3), move(1, 5,-3, -7,1), move(1, 9,0, -3,5), -10,4,1)),
      entry("rift", hand(move(1, -11,0, -6,1), move(3, 7,5, 3,-4), move(2, 9,-5, -7,2), 10,-1,3)),
      entry("seaborne", hand(move(2, -6,-6, 0,7), move(3, -10,3, 1,-3), move(1, 5,7, -1,-5), 8,4,2)),
      entry("stealth", hand(move(2, 8,5, 4,0), move(1, -9,2, 1,-1), move(2, -6,7, 5,-2), 3,-7,3)),
      entry("swords", hand(move(1, -8,7, 4,-3), move(1, 10,-4, -3,4), move(2, 0,6, 6,-2), 10,-4,1)),
      entry("taming", hand(move(2, 8,-4, 1,4), move(3, -9,0, 4,1), move(1, -7,1, 2,-4), -5,3,2)),
      entry("tragoul", hand(move(1, -5,7, 2,1), move(3, 2,8, 1,-2), move(2, -8,-4, 0,1), -2,-8,3)),
      entry("unarmed", hand(move(1, 7,-2, -6,2), move(1, -5,-4, 3,6), move(3, 1,-5, 1,4), -9,0,1)));

  static MutationGesture of(MutationSlot slot) {
    MutationGesture response = IndirectGestures.PATHS.get(slot);
    if (response != null) {
      return response;
    }
    Hand lead = find(slot.pair().lead());
    Hand partner = find(slot.pair().partner());
    if (lead == null || partner == null) {
      return null;
    }
    Stroke stroke = lead.stroke(slot.ability());
    return new MutationGesture(stroke.start(), stroke.bend(), stroke.bend().multiply(0.35).add(partner.finish()),
        stroke.ticks(), stroke.ticks() + partner.delay());
  }

  private static Hand find(Id id) {
    return Id.ADAPT.equals(id.namespace()) ? HANDS.get(id.path()) : null;
  }

  Vec3 mark(int tick) {
    if (tick == 0) {
      return start;
    }
    if (tick == bendTick) {
      return bend;
    }
    return tick == endTick ? end : null;
  }
}
