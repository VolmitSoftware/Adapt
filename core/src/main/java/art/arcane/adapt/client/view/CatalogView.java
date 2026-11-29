package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * Every skill and adaptation, with text in {@code locale}, and the player-wide preferences. Valid while the registry
 * revision and locale hold.
 */
public record CatalogView(long revision, String locale, List<SkillView> skills, List<PreferenceView> preferences) {
  public CatalogView {
    Objects.requireNonNull(locale, "locale");
    skills = List.copyOf(skills);
    preferences = List.copyOf(preferences);
  }
}
