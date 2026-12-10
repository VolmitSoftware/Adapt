package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Map;

/**
 * Changes between two {@link PlayerView}s. {@code header} and {@code access} are null when unchanged. An adaptation
 * level of 0 means it was unlearned; {@code clearedPreferences} lists values that no longer apply.
 * {@code masteries} and {@code capstones} are the whole new lists, null when unchanged.
 */
public record PlayerDelta(PlayerHeader header, List<SkillLineView> skills, Map<String, Integer> adaptationLevels,
                          List<PreferenceValue> preferences, List<PreferenceKey> clearedPreferences,
                          PlayerAccess access, List<String> masteries, List<String> capstones) {
  public PlayerDelta {
    skills = List.copyOf(skills);
    adaptationLevels = Map.copyOf(adaptationLevels);
    preferences = List.copyOf(preferences);
    clearedPreferences = List.copyOf(clearedPreferences);
    masteries = masteries == null ? null : List.copyOf(masteries);
    capstones = capstones == null ? null : List.copyOf(capstones);
  }

  /** A delta that changes no bought Mastery or capstone. */
  public PlayerDelta(PlayerHeader header, List<SkillLineView> skills, Map<String, Integer> adaptationLevels,
                     List<PreferenceValue> preferences, List<PreferenceKey> clearedPreferences, PlayerAccess access) {
    this(header, skills, adaptationLevels, preferences, clearedPreferences, access, null, null);
  }

  public boolean isEmpty() {
    return header == null && skills.isEmpty() && adaptationLevels.isEmpty() && preferences.isEmpty()
        && clearedPreferences.isEmpty() && access == null && masteries == null && capstones == null;
  }
}
