package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * Every skill and adaptation, with text in {@code locale}, the player-wide preferences and the Masterwork rules. Valid
 * while the registry revision and locale hold.
 */
public record CatalogView(long revision, String locale, List<SkillView> skills, List<PreferenceView> preferences,
                          MasterworkView masterwork) {
  public CatalogView {
    Objects.requireNonNull(locale, "locale");
    Objects.requireNonNull(masterwork, "masterwork");
    skills = List.copyOf(skills);
    preferences = List.copyOf(preferences);
  }
}
