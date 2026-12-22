package art.arcane.adapt.client.view;

import art.arcane.adapt.client.theme.PageTone;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Everything the client shows about one player. {@code skills} has a line for every registered skill,
 * {@code adaptationLevels} holds learned adaptations only, {@code preferences} holds the resolved value of every
 * skill preference and of the preferences of learned adaptations, and {@code access} is what the chest menus would
 * show this player. {@code masteries} are the ids of the Masteries the player bought and {@code capstones} the ids of
 * the skills whose capstone they bought, each sorted.
 */
public record PlayerView(PlayerHeader header, List<SkillLineView> skills, Map<String, Integer> adaptationLevels,
                         List<PreferenceValue> preferences, PlayerAccess access, List<String> masteries, List<String> capstones) {
  /** The player-wide dark mode preference, whose values are {@link PageTone} names. */
  public static final PreferenceKey DARK_MODE = new PreferenceKey(PreferenceOwner.PLAYER, "", "dark-mode");
  /** The player-wide on/off preference for the resource pack's HUD widgets, which the client mod's own HUD replaces. */
  public static final PreferenceKey PACK_HUD = new PreferenceKey(PreferenceOwner.PLAYER, "", "pack-hud");

  public PlayerView {
    Objects.requireNonNull(header, "header");
    Objects.requireNonNull(access, "access");
    skills = List.copyOf(skills);
    adaptationLevels = Map.copyOf(adaptationLevels);
    preferences = List.copyOf(preferences);
    masteries = masteries.stream().sorted().toList();
    capstones = capstones.stream().sorted().toList();
  }

  /** A player who bought no Mastery. */
  public PlayerView(PlayerHeader header, List<SkillLineView> skills, Map<String, Integer> adaptationLevels,
                    List<PreferenceValue> preferences, PlayerAccess access) {
    this(header, skills, adaptationLevels, preferences, access, List.of(), List.of());
  }

  /** The paper the player reads on: their dark mode preference, light when the view carries none. */
  public PageTone tone() {
    for (PreferenceValue value : preferences) {
      if (value.key().equals(DARK_MODE)) {
        return PageTone.parse(value.value()).orElse(PageTone.LIGHT);
      }
    }
    return PageTone.LIGHT;
  }
}
