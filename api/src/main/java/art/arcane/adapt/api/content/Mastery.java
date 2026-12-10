package art.arcane.adapt.api.content;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Objects;

/**
 * A Mastery of a skill: adaptations of it that a player who masterworked the skill binds together with one purchase.
 * The bound adaptations stay learned, levelled and configured one by one, take one power slot between them and gain
 * the Mastery's joint effect, which content gates on {@link Skill#mastery} or {@link Adaptation#mastery}.
 *
 * @param id      the Mastery's id, distinct from every adaptation id
 * @param label   the Mastery's name
 * @param members the adaptations it binds, in order; the first one's icon stands for the Mastery
 * @param carriers the members the joint effect runs through, a subset of {@code members}; empty when it needs none
 *     in particular. A server offers the Mastery while two of its members are registered and, unless empty, one of
 *     these
 * @param voice   what the Mastery sounds like when it is bought
 * @param inherited whether a player who masterworked the skill before Masteries were bought holds it at no cost
 */
@ApiStatus.AvailableSince("1.0.0")
public record Mastery(Id id, Text label, List<Id> members, List<Id> carriers, Voice voice, boolean inherited) {
  public Mastery {
    ContentIds.require(id, "Mastery");
    Objects.requireNonNull(label, "label");
    Objects.requireNonNull(voice, "voice");
    members = List.copyOf(members);
    if (members.size() < 2) {
      throw new IllegalArgumentException("Mastery " + id + " needs at least two members");
    }
    carriers = List.copyOf(carriers);
    if (!members.containsAll(carriers)) {
      throw new IllegalArgumentException("Mastery " + id + " names a carrier that is not a member");
    }
  }

  /**
   * A Mastery's sound: a vanilla sound that says what it does, under a short phrase of chimes rising from
   * {@code key}.
   *
   * @param sound the vanilla sound played under the phrase
   * @param key   the pitch of the phrase's first note, from 0.5 to 1.33 so the phrase stays inside vanilla pitch
   */
  @ApiStatus.AvailableSince("1.0.0")
  public record Voice(Id sound, float key) {
    public Voice {
      Objects.requireNonNull(sound, "sound");
      if (key < 0.5F || key > 1.33F) {
        throw new IllegalArgumentException("A Mastery's key must be from 0.5 to 1.33, not " + key);
      }
    }
  }
}
