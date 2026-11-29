package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.preference.PreferencePolicy;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DarkModeTest {
  @Test
  void theDefaultPolicyStartsLightAndLetsPlayersChoose() throws Exception {
    PreferencePolicy policy = TomlCodec.fromToml("", AdaptConfig.class).getGui().getDarkModePreference();

    assertThat(policy.playerEditable).isTrue();
    assertThat(policy.defaultValue).isEqualTo("LIGHT");
    assertThat(policy.allowedValues).containsExactly("LIGHT", "DARK");
    assertThat(DarkMode.ID).isEqualTo(PlayerView.DARK_MODE.preferenceId());
  }

  @Test
  void anInvalidPolicyFallsBackToTheDefaultOne() {
    for (PreferencePolicy configured : List.of(policy(true, "DIM", List.of("LIGHT", "DARK")), policy(true, "DARK", List.of("LIGHT")),
        policy(false, "LIGHT", List.of("LIGHT", "DIM")))) {
      PreferencePolicy normalized = DarkMode.normalize(configured);
      assertThat(normalized.playerEditable).isTrue();
      assertThat(normalized.defaultValue).isEqualTo("LIGHT");
      assertThat(normalized.allowedValues).containsExactly("LIGHT", "DARK");
    }
    assertThat(DarkMode.normalize(null).defaultValue).isEqualTo("LIGHT");
    assertThat(DarkMode.normalize(policy(false, "DARK", List.of("DARK"))).playerEditable).isFalse();
  }

  @Test
  void aPlayerChoiceRoundTripsAndResetReturnsToTheServerDefault() throws Exception {
    PlayerData data = new PlayerData();
    AdaptPlayer player = player(data);
    AdaptConfig config = TomlCodec.fromToml("", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(config);

      assertThat(DarkMode.SETTING.set(player, PageTone.DARK)).isTrue();
      assertThat(DarkMode.SETTING.resolve(PlayerData.fromJson(data.toJson(false)))).isEqualTo(PageTone.DARK);
      assertThat(DarkMode.SETTING.reset(player)).isTrue();
      assertThat(DarkMode.SETTING.resolve(data)).isEqualTo(PageTone.LIGHT);
      client.verify(() -> ClientUiService.changed(player), times(2));
    }
  }

  @Test
  void aLockedPolicyHoldsEveryPlayerAtTheServerDefaultAndKeepsSavedChoices() throws Exception {
    PlayerData data = new PlayerData();
    data.getPreferences().setPlayer(DarkMode.ID, "LIGHT");
    AdaptPlayer player = player(data);
    AdaptConfig locked = TomlCodec.fromToml(
        "[gui.darkModePreference]\nplayerEditable = false\ndefaultValue = \"DARK\"\nallowedValues = [\"LIGHT\", \"DARK\"]\n", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(locked);
      assertThat(DarkMode.SETTING.editable()).isFalse();
      assertThat(DarkMode.SETTING.resolve(data)).isEqualTo(PageTone.DARK);
      assertThat(DarkMode.SETTING.set(player, PageTone.LIGHT)).isFalse();
      assertThat(DarkMode.SETTING.reset(player)).isFalse();
      assertThat(data.getPreferences().getPlayer(DarkMode.ID)).isEqualTo("LIGHT");
      verify(player, never()).requestSave();
    }
  }

  @Test
  void aPlayerViewReadsTheToneItCarries() {
    assertThat(view(List.of(new PreferenceValue(PlayerView.DARK_MODE, "DARK"))).tone()).isEqualTo(PageTone.DARK);
    assertThat(view(List.of(new PreferenceValue(PlayerView.DARK_MODE, "DIM"))).tone()).isEqualTo(PageTone.LIGHT);
    assertThat(view(List.of()).tone()).isEqualTo(PageTone.LIGHT);
  }

  private static PlayerView view(List<PreferenceValue> preferences) {
    return new PlayerView(new PlayerHeader(1, 0D, 0, 1, 0L), List.of(), Map.of(), preferences, PlayerAccess.NONE);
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
