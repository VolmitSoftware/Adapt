package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * One skill. {@code name} is the plain localized name (no symbol, no colour codes); {@code color} is 0xRRGGBB.
 * {@code rowGroups} lists adaptation ids per row when the skill lays its adaptations out in groups, and is empty
 * otherwise. {@code masterworkGroups} are the groups a player who masterworked the skill learns as one; a skill with
 * any gives its masterwork no bonus levels.
 */
public record SkillView(
    String id,
    String name,
    String description,
    IconRef icon,
    int color,
    boolean enabled,
    List<List<String>> rowGroups,
    List<PreferenceView> preferences,
    List<AdaptationView> adaptations,
    List<MasterworkGroupView> masterworkGroups
) {
  public SkillView {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(description, "description");
    Objects.requireNonNull(icon, "icon");
    rowGroups = AdaptationView.copyLines(rowGroups);
    preferences = List.copyOf(preferences);
    adaptations = List.copyOf(adaptations);
    masterworkGroups = List.copyOf(masterworkGroups);
  }

  /** A skill without masterwork groups. */
  public SkillView(String id, String name, String description, IconRef icon, int color, boolean enabled,
                   List<List<String>> rowGroups, List<PreferenceView> preferences, List<AdaptationView> adaptations) {
    this(id, name, description, icon, color, enabled, rowGroups, preferences, adaptations, List.of());
  }

  /** The group holding {@code adaptationId}, or null when it is in none. */
  public MasterworkGroupView masterworkGroupOf(String adaptationId) {
    for (MasterworkGroupView group : masterworkGroups) {
      if (group.members().contains(adaptationId)) {
        return group;
      }
    }
    return null;
  }

  /** The names of the masterwork groups, comma separated; empty for a skill without any. */
  public String masterworkGroupNames() {
    return String.join(", ", masterworkGroups.stream().map((MasterworkGroupView group) -> group.entry().name()).toList());
  }
}
