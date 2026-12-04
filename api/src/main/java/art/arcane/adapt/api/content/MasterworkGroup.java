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
 */
@ApiStatus.AvailableSince("1.0.0")
public record MasterworkGroup(Id id, Text label, List<Id> members) {
  public MasterworkGroup {
    ContentIds.require(id, "masterwork group");
    Objects.requireNonNull(label, "label");
    members = List.copyOf(members);
    if (members.size() < 2) {
      throw new IllegalArgumentException("Masterwork group " + id + " needs at least two members");
    }
  }
}
