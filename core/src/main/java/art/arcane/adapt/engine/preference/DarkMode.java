package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The player's paper: the book drawn light or dark, in the client mod's screens and HUD and in the resource pack's pages
 * and corner HUD. The server sets its default and whether players may change it under {@code gui.darkModePreference}.
 * Chest menus are the client's own and do not follow it.
 */
public final class DarkMode {
  public static final String ID = PlayerView.DARK_MODE.preferenceId();
  public static final PlayerPreference<PageTone> PREFERENCE = PlayerPreference.of(ID, PageTone.class, PageTone.LIGHT, List.of(
          new PlayerPreference.Choice<>(PageTone.LIGHT, Text.key("adapt.preferences.light"), Id.minecraft("white_stained_glass_pane"), 1),
          new PlayerPreference.Choice<>(PageTone.DARK, Text.key("adapt.preferences.dark"), Id.minecraft("black_stained_glass_pane"), 1)))
      .labelled(Text.key("adapt.preferences.dark_mode"));
  public static final PlayerSetting<PageTone> SETTING = new PlayerSetting<>(PREFERENCE, () -> {
    AdaptConfig.Gui gui = AdaptConfig.get().getGui();
    return gui == null ? null : gui.getDarkModePreference();
  });

  private DarkMode() {
  }

  /** {@code configured} when it is a valid policy for the preference, else the default one. */
  public static PreferencePolicy normalize(@Nullable PreferencePolicy configured) {
    return SETTING.normalize(configured);
  }

  /** The paper the player with {@code playerId} reads on. */
  public static PageTone tone(UUID playerId) {
    return SETTING.resolve(playerId);
  }
}
