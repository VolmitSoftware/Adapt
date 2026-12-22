package art.arcane.adapt.engine.preference;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.pack.hud.HudPlacement;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class HudLinesTest {
  private static AdaptPlayer player(PlayerData data) {
    AdaptPlayer player = mock(AdaptPlayer.class);
    when(player.getData()).thenReturn(data);
    return player;
  }

  @Test
  void theServerKeysSetWhereEachPlayerStarts() throws Exception {
    AdaptConfig config = TomlCodec.fromToml("actionbarNotifyXp = false\n[pack]\nhud = \"off\"\n", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class)) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      PlayerData data = new PlayerData();

      assertThat(HudLines.Line.XP.setting().resolve(data)).isEqualTo(CommonPreferences.Toggle.OFF);
      assertThat(HudLines.Line.LEVEL.setting().resolve(data)).isEqualTo(CommonPreferences.Toggle.ON);
      assertThat(HudLines.Line.WIDGETS.setting().resolve(data)).isEqualTo(CommonPreferences.Toggle.OFF);
      assertThat(HudLines.settings()).allSatisfy((PlayerSetting<CommonPreferences.Toggle> setting) -> assertThat(setting.editable()).isTrue());
    }
  }

  @Test
  void eachPlayerChoosesTheirOwnLinesOverTheServerDefault() throws Exception {
    AdaptConfig config = TomlCodec.fromToml("actionbarNotifyXp = false\n", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      PlayerData chooser = new PlayerData();
      PlayerData other = new PlayerData();

      assertThat(HudLines.Line.XP.setting().set(player(chooser), CommonPreferences.Toggle.ON)).isTrue();
      assertThat(HudLines.Line.LEVEL.setting().set(player(chooser), CommonPreferences.Toggle.OFF)).isTrue();

      PlayerData reloaded = PlayerData.fromJson(chooser.toJson(false));
      assertThat(HudLines.Line.XP.setting().resolve(reloaded)).isEqualTo(CommonPreferences.Toggle.ON);
      assertThat(HudLines.Line.LEVEL.setting().resolve(reloaded)).isEqualTo(CommonPreferences.Toggle.OFF);
      assertThat(HudLines.Line.XP.setting().resolve(other)).isEqualTo(CommonPreferences.Toggle.OFF);
      assertThat(HudLines.Line.LEVEL.setting().resolve(other)).isEqualTo(CommonPreferences.Toggle.ON);
    }
  }

  @Test
  void theWidgetsStartWhereServerPackHudPutsThem() throws Exception {
    AdaptConfig hotbar = TomlCodec.fromToml("[pack]\nhud = \"hotbar\"\n", AdaptConfig.class);
    AdaptConfig off = TomlCodec.fromToml("[pack]\nhud = \"off\"\n", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(hotbar);
      assertThat(HudLines.placement(null)).isEqualTo(HudPlacement.HOTBAR);
      configuration.when(AdaptConfig::get).thenReturn(off);
      assertThat(HudLines.placement(null)).isEqualTo(HudPlacement.OFF);
    }
  }

  @Test
  void theCommandNamesEachLine() {
    assertThat(HudLines.Line.of("XP")).isEqualTo(HudLines.Line.XP);
    assertThat(HudLines.Line.of(" level ")).isEqualTo(HudLines.Line.LEVEL);
    assertThat(HudLines.Line.of("widgets")).isEqualTo(HudLines.Line.WIDGETS);
    assertThat(HudLines.Line.of("bossbar")).isNull();
  }
}
