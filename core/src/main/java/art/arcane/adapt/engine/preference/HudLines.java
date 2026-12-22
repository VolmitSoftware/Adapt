package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.pack.hud.HudPlacement;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Each player's own choice of Adapt's HUD lines: skill XP gains, level-up notices, and the resource pack's HUD widgets.
 * The server keys {@code actionbarNotifyXp}, {@code actionbarNotifyLevel} and {@code pack.hud} set the default a player
 * starts with; every player may change it for themselves.
 */
public final class HudLines {
  /** One HUD line a player can show or hide, by the name the {@code hud} command takes. */
  public enum Line {
    XP("xp", HudLines.toggle("xp-line", "adapt.preferences.xp_line", () -> AdaptConfig.get().isActionbarNotifyXp())),
    LEVEL("level", HudLines.toggle("level-line", "adapt.preferences.level_line", () -> AdaptConfig.get().isActionbarNotifyLevel())),
    WIDGETS("widgets", HudLines.toggle(PlayerView.PACK_HUD.preferenceId(), "adapt.preferences.pack_hud",
        () -> serverPlacement() != HudPlacement.OFF));

    private final String key;
    private final PlayerSetting<CommonPreferences.Toggle> setting;

    Line(String key, PlayerSetting<CommonPreferences.Toggle> setting) {
      this.key = key;
      this.setting = setting;
    }

    public String key() {
      return key;
    }

    public PlayerSetting<CommonPreferences.Toggle> setting() {
      return setting;
    }

    /** The line named {@code key}, ignoring case, or null. */
    public static @Nullable Line of(String key) {
      for (Line line : values()) {
        if (line.key.equalsIgnoreCase(key == null ? "" : key.trim())) {
          return line;
        }
      }
      return null;
    }
  }

  private static final PreferencePolicy SHOWN = policy(CommonPreferences.Toggle.ON);
  private static final PreferencePolicy HIDDEN = policy(CommonPreferences.Toggle.OFF);

  private HudLines() {
  }

  /** Every line's setting, in the order the settings menus list them. */
  public static List<PlayerSetting<CommonPreferences.Toggle>> settings() {
    return List.of(Line.XP.setting, Line.LEVEL.setting, Line.WIDGETS.setting);
  }

  /** Whether the player with {@code playerId} sees {@code line}. */
  public static boolean shows(Line line, @Nullable UUID playerId) {
    return line.setting.resolve(playerId) == CommonPreferences.Toggle.ON;
  }

  /** Where the player with {@code playerId} sees the pack HUD: {@code pack.hud}, corner when that is off, or off when they hide it. */
  public static HudPlacement placement(@Nullable UUID playerId) {
    if (!shows(Line.WIDGETS, playerId)) {
      return HudPlacement.OFF;
    }
    HudPlacement server = serverPlacement();
    return server == HudPlacement.OFF ? HudPlacement.CORNER : server;
  }

  private static HudPlacement serverPlacement() {
    // Modded servers omit the Bukkit pack section but still send widget preferences during login.
    AdaptConfig.Pack pack = AdaptConfig.get().getPack();
    return pack == null ? HudPlacement.CORNER : pack.hudPlacement();
  }

  private static PlayerSetting<CommonPreferences.Toggle> toggle(String id, String label, BooleanSupplier serverDefault) {
    PlayerPreference<CommonPreferences.Toggle> preference = CommonPreferences.toggle(id, Text.key(label));
    return new PlayerSetting<>(preference, () -> serverDefault.getAsBoolean() ? SHOWN : HIDDEN);
  }

  private static PreferencePolicy policy(CommonPreferences.Toggle defaultValue) {
    PreferencePolicy policy = new PreferencePolicy();
    policy.playerEditable = true;
    policy.defaultValue = defaultValue.name();
    policy.allowedValues = List.of(CommonPreferences.Toggle.ON.name(), CommonPreferences.Toggle.OFF.name());
    return policy;
  }
}
