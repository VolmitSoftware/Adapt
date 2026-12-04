package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * A group of adaptations a player who masterworked the skill learns as one. {@code entry} is how the skill page shows
 * the group: its costs are the group's, one power slot, and each level's stat lines list the members at that level.
 * {@code members} are the adaptation ids in the group, in order.
 */
public record MasterworkGroupView(AdaptationView entry, List<String> members) {
  public MasterworkGroupView {
    Objects.requireNonNull(entry, "entry");
    members = List.copyOf(members);
  }
}
