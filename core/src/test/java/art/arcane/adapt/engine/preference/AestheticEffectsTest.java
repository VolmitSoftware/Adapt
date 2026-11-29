package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AestheticEffectsTest {
  @Test
  void theDefaultPolicyStartsOnAndLetsPlayersChoose() throws Exception {
    PreferencePolicy policy = TomlCodec.fromToml("", AdaptConfig.class).getEffects().getAestheticPreference();

    assertThat(policy.playerEditable).isTrue();
    assertThat(policy.defaultValue).isEqualTo("ON");
    assertThat(policy.allowedValues).containsExactly("ON", "OFF");
  }

  @Test
  void anInvalidPolicyFallsBackToTheDefaultOne() {
    PreferencePolicy unknownDefault = policy(true, "LOUD", List.of("ON", "OFF"));
    PreferencePolicy defaultNotAllowed = policy(true, "OFF", List.of("ON"));
    PreferencePolicy unknownValue = policy(false, "ON", List.of("ON", "SOMETIMES"));

    for (PreferencePolicy configured : List.of(unknownDefault, defaultNotAllowed, unknownValue)) {
      PreferencePolicy normalized = AestheticEffects.normalize(configured);
      assertThat(normalized.playerEditable).isTrue();
      assertThat(normalized.defaultValue).isEqualTo("ON");
    }
    assertThat(AestheticEffects.normalize(null).allowedValues).containsExactly("ON", "OFF");
    assertThat(AestheticEffects.normalize(policy(false, "OFF", List.of("OFF"))).playerEditable).isFalse();
  }

  @Test
  void aPlayerChoiceRoundTripsAndResetReturnsToTheServerDefault() throws Exception {
    PlayerData data = new PlayerData();
    AdaptPlayer player = player(data);
    AdaptConfig config = TomlCodec.fromToml("", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(config);

      assertThat(AestheticEffects.set(player, CommonPreferences.Toggle.OFF)).isTrue();
      assertThat(AestheticEffects.isOn(PlayerData.fromJson(data.toJson(false)))).isFalse();
      assertThat(AestheticEffects.reset(player)).isTrue();
      assertThat(AestheticEffects.isOn(data)).isTrue();
      client.verify(() -> ClientUiService.changed(player), times(2));
    }
  }

  @Test
  void aLockedOrRestrictedPolicyRefusesChoicesAndKeepsSavedOnes() throws Exception {
    PlayerData data = new PlayerData();
    data.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "OFF");
    AdaptPlayer player = player(data);
    AdaptConfig locked = TomlCodec.fromToml(
        "[effects.aestheticPreference]\nplayerEditable = false\ndefaultValue = \"ON\"\nallowedValues = [\"ON\", \"OFF\"]\n",
        AdaptConfig.class);
    AdaptConfig restricted = TomlCodec.fromToml(
        "[effects.aestheticPreference]\ndefaultValue = \"ON\"\nallowedValues = [\"ON\"]\n", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(locked);
      assertThat(AestheticEffects.editable()).isFalse();
      assertThat(AestheticEffects.isOn(data)).isTrue();
      assertThat(AestheticEffects.set(player, CommonPreferences.Toggle.OFF)).isFalse();
      assertThat(AestheticEffects.reset(player)).isFalse();

      configuration.when(AdaptConfig::get).thenReturn(restricted);
      assertThat(AestheticEffects.editable()).isFalse();
      assertThat(AestheticEffects.isOn(data)).isTrue();
      assertThat(AestheticEffects.set(player, CommonPreferences.Toggle.OFF)).isFalse();

      assertThat(data.getPreferences().getPlayer(AestheticEffects.PREFERENCE.id())).isEqualTo("OFF");
      verify(player, never()).requestSave();
    }
  }

  private static AdaptPlayer player(PlayerData data) {
    AdaptPlayer player = mock(AdaptPlayer.class);
    when(player.getData()).thenReturn(data);
    return player;
  }

  private static PreferencePolicy policy(boolean editable, String defaultValue, List<String> allowed) {
    PreferencePolicy policy = new PreferencePolicy();
    policy.playerEditable = editable;
    policy.defaultValue = defaultValue;
    policy.allowedValues = allowed;
    return policy;
  }
}
