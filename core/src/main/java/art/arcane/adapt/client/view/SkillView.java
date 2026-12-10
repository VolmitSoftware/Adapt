package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * One skill. {@code name} is the plain localized name (no symbol, no colour codes); {@code color} is 0xRRGGBB.
 * {@code rowGroups} lists adaptation ids per row when the skill lays its adaptations out in groups, and is empty
 * otherwise. {@code masteries} are the Masteries a player who masterworked the skill can buy.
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
    List<MasteryView> masteries
) {
  public SkillView {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(description, "description");
    Objects.requireNonNull(icon, "icon");
    rowGroups = AdaptationView.copyLines(rowGroups);
    preferences = List.copyOf(preferences);
    adaptations = List.copyOf(adaptations);
    masteries = List.copyOf(masteries);
  }

  /** A skill without Masteries. */
  public SkillView(String id, String name, String description, IconRef icon, int color, boolean enabled,
                   List<List<String>> rowGroups, List<PreferenceView> preferences, List<AdaptationView> adaptations) {
    this(id, name, description, icon, color, enabled, rowGroups, preferences, adaptations, List.of());
  }

  /** The Mastery binding {@code adaptationId}, or null when none does. */
  public MasteryView masteryOf(String adaptationId) {
    for (MasteryView group : masteries) {
      if (group.members().contains(adaptationId)) {
        return group;
      }
    }
    return null;
  }
}
