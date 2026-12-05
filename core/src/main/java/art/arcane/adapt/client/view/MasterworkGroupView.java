package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * A group of adaptations a player who masterworked the skill learns as one. {@code entry} is how the skill page shows
 * the group: its description says what the group is and names its perk when it has one, its costs are the group's, one
 * power slot, and each level's stat lines are a heading per member (its name and the level it moves from and to) over
 * that member's stats at the level. {@code members} are the adaptation ids in the group, in order; {@code perk} is the
 * passive the group gives on its own, empty for none.
 */
public record MasterworkGroupView(AdaptationView entry, List<String> members, String perk) {
  public MasterworkGroupView {
    Objects.requireNonNull(entry, "entry");
    Objects.requireNonNull(perk, "perk");
    members = List.copyOf(members);
  }

  /** A group without a perk of its own. */
  public MasterworkGroupView(AdaptationView entry, List<String> members) {
    this(entry, members, "");
  }

  /**
   * Whether the stat line {@code line} of a group's entry is a member's heading: every stat under it leads with a sign
   * or a note mark, after any colour codes.
   */
  public static boolean heading(String line) {
    int at = 0;
    while (at < line.length() && (line.charAt(at) == ' ' || (line.charAt(at) == '\u00a7' && at + 1 < line.length()))) {
      at += line.charAt(at) == ' ' ? 1 : 2;
    }
    return at >= line.length() || "+-*\u2013".indexOf(line.charAt(at)) < 0;
  }
}
