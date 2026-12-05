package art.arcane.adapt.api.content;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.Objects;

/**
 * Adaptations a player who masterworked the skill learns as one: the group has one level, each member acts at the
 * lower of that level and its own max level, and a level costs what the dearest member charges for it. A skill that
 * declares groups gives its masterwork no bonus levels.
 *
 * @param id      the group's id, distinct from every adaptation id
 * @param label   the group's name
 * @param members the adaptations in the group, in order; the first one's icon stands for the group
 * @param voice   what the group sounds like when it gains a level
 */
@ApiStatus.AvailableSince("1.0.0")
public record MasterworkGroup(Id id, Text label, List<Id> members, Voice voice) {
  public MasterworkGroup {
    ContentIds.require(id, "masterwork group");
    Objects.requireNonNull(label, "label");
    Objects.requireNonNull(voice, "voice");
    members = List.copyOf(members);
    if (members.size() < 2) {
      throw new IllegalArgumentException("Masterwork group " + id + " needs at least two members");
    }
  }

  /**
   * A group's sound: a vanilla sound that says what the group does, under a short phrase of chimes rising from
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
        throw new IllegalArgumentException("A masterwork group's key must be from 0.5 to 1.33, not " + key);
      }
    }
  }
}
