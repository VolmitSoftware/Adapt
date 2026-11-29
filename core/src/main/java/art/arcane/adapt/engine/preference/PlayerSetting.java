package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * A player-wide preference, such as the aesthetic effects or dark mode one: its saved value per player, held to the
 * server's {@link PreferencePolicy} from the config. Personal like the language, so {@code playerSettingsEnabled} does
 * not lock it; the policy's {@code playerEditable} does.
 */
public final class PlayerSetting<E extends Enum<E>> {
  private final PlayerPreference<E> preference;
  private final Supplier<PreferencePolicy> configured;

  /** {@code configured} reads the policy from the live config, null when the config has none yet. */
  public PlayerSetting(PlayerPreference<E> preference, Supplier<PreferencePolicy> configured) {
    this.preference = Objects.requireNonNull(preference, "preference");
    this.configured = Objects.requireNonNull(configured, "configured");
  }

  public PlayerPreference<E> preference() {
    return preference;
  }

  /** The policy until an admin edits it: the preference's own default, every choice permitted. */
  public PreferencePolicy defaultPolicy() {
    return PreferencePolicy.defaults(preference);
  }

  /** {@code policy} when it is a valid policy for the preference, else the default one. */
  public PreferencePolicy normalize(@Nullable PreferencePolicy policy) {
    if (policy == null || policy.allowedValues == null || policy.allowedValues.isEmpty()
        || preference.parse(policy.defaultValue).isEmpty() || !policy.allowedValues.contains(policy.defaultValue)) {
      return defaultPolicy();
    }
    for (String value : policy.allowedValues) {
      if (preference.parse(value).isEmpty()) {
        return defaultPolicy();
      }
    }
    PreferencePolicy snapshot = new PreferencePolicy();
    snapshot.playerEditable = policy.playerEditable;
    snapshot.defaultValue = policy.defaultValue;
    snapshot.allowedValues = List.copyOf(policy.allowedValues);
    return snapshot;
  }

  public PreferencePolicy policy() {
    PreferencePolicy policy = configured.get();
    return policy == null ? defaultPolicy() : policy;
  }

  /** Whether players may change the preference. */
  public boolean editable() {
    PreferencePolicy policy = policy();
    return policy.playerEditable && policy.allowedValues.size() > 1;
  }

  /** The server's default value. */
  public E serverDefault() {
    return preference.parse(policy().defaultValue).orElse(preference.defaultValue());
  }

  /** The value the player's preference resolves to; the server default when their data is not loaded. */
  public E resolve(@Nullable PlayerData data) {
    PreferencePolicy policy = policy();
    E serverDefault = preference.parse(policy.defaultValue).orElse(preference.defaultValue());
    if (!policy.playerEditable || data == null) {
      return serverDefault;
    }
    String stored = data.getPreferences().getPlayer(preference.id());
    E saved = stored == null ? null : preference.parse(stored).orElse(null);
    return saved != null && policy.allowedValues.contains(saved.name()) ? saved : serverDefault;
  }

  /** The value the preference resolves to for the player with {@code playerId}, loaded or not. */
  public E resolve(UUID playerId) {
    if (!policy().playerEditable) {
      return serverDefault();
    }
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    PlayerData data = server == null || playerId == null ? null : server.getPlayerData(playerId).orElse(null);
    return resolve(data);
  }

  /** Saves {@code value} for the player; false when the server holds the preference or does not permit the value. */
  public boolean set(AdaptPlayer player, E value) {
    PreferencePolicy policy = policy();
    if (player == null || value == null || !policy.playerEditable || !policy.allowedValues.contains(value.name())) {
      return false;
    }
    player.getData().getPreferences().setPlayer(preference.id(), value.name());
    player.requestSave();
    ClientUiService.changed(player);
    return true;
  }

  /** Forgets the player's choice so the server default applies; false when the server holds the preference. */
  public boolean reset(AdaptPlayer player) {
    if (player == null || !policy().playerEditable) {
      return false;
    }
    if (player.getData().getPreferences().removePlayer(preference.id())) {
      player.requestSave();
    }
    ClientUiService.changed(player);
    return true;
  }
}
