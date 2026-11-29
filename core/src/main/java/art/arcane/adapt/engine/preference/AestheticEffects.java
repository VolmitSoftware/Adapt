package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * The player's one effects preference. Off means the aesthetic particles and sounds of that player's own skills and
 * adaptations, level-ups and learning included, are not sent to anyone; functional effects are untouched. The server
 * sets its default and whether players may change it under {@code effects.aestheticPreference}.
 */
public final class AestheticEffects {
  public static final PlayerPreference<CommonPreferences.Toggle> PREFERENCE = CommonPreferences.toggle(
      "aesthetic-effects", Text.key("adapt.preferences.aesthetic_effects"));
  public static final PlayerSetting<CommonPreferences.Toggle> SETTING = new PlayerSetting<>(PREFERENCE, () -> {
    AdaptConfig.Effects effects = AdaptConfig.get().getEffects();
    return effects == null ? null : effects.getAestheticPreference();
  });

  private AestheticEffects() {
  }

  public static PreferencePolicy defaultPolicy() {
    return SETTING.defaultPolicy();
  }

  /** {@code configured} when it is a valid policy for the preference, else the default one. */
  public static PreferencePolicy normalize(@Nullable PreferencePolicy configured) {
    return SETTING.normalize(configured);
  }

  public static PreferencePolicy policy() {
    return SETTING.policy();
  }

  /** Whether players may change the preference. */
  public static boolean editable() {
    return SETTING.editable();
  }

  /** The value the player's preference resolves to; the server default when their data is not loaded. */
  public static CommonPreferences.Toggle resolve(@Nullable PlayerData data) {
    return SETTING.resolve(data);
  }

  public static boolean isOn(@Nullable PlayerData data) {
    return resolve(data) == CommonPreferences.Toggle.ON;
  }

  /** Whether aesthetic effects caused by {@code cause} may be sent; true for no cause. */
  public static boolean allows(@Nullable PlayerRef cause) {
    return cause == null || allows(cause.uuid());
  }

  /** Whether aesthetic effects caused by the player with {@code playerId} may be sent. */
  public static boolean allows(UUID playerId) {
    return SETTING.resolve(playerId) == CommonPreferences.Toggle.ON;
  }

  /** Saves {@code value} for the player; false when the server holds the preference or does not permit the value. */
  public static boolean set(AdaptPlayer player, CommonPreferences.Toggle value) {
    return SETTING.set(player, value);
  }

  /** Forgets the player's choice so the server default applies; false when the server holds the preference. */
  public static boolean reset(AdaptPlayer player) {
    return SETTING.reset(player);
  }
}
