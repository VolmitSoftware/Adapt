package art.arcane.adapt.engine.preference;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.mockito.Mockito.lenient;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlayerSettingsLockTest {
  @Test
  void globalLockForcesConfiguredDefaultsAndRestoresDormantChoices() throws Exception {
    Adaptation<?> adaptation = mock(Adaptation.class);
    Skill<?> skill = mock(Skill.class);
    AdaptationConfig adaptationConfig = new AdaptationConfig();
    SkillConfig skillConfig = new SkillConfig();
    lenient().when(adaptation.getId()).thenReturn(Id.adapt("agility/air_dash"));
    when(adaptation.getPlayerPreferences()).thenReturn(List.of(CommonPreferences.ENABLED));
    lenient().when(skill.getId()).thenReturn(Id.adapt("agility"));
    doReturn(adaptationConfig).when(adaptation).getConfig();
    doReturn(skillConfig).when(skill).getConfig();
    doReturn(skill).when(adaptation).getSkill();
    PlayerPreferences.validate(adaptation, adaptationConfig);
    PlayerPreferences.validate(skill, skillConfig);
    PlayerData data = new PlayerData();
    data.getPreferences().set(adaptation.getId().toString(), "enabled", "OFF");
    data.getPreferences().setSkill(SkillHost.lineKey(skill), "enabled", "OFF");
    AdaptConfig locked = TomlCodec.fromToml("playerSettingsEnabled = false\n", AdaptConfig.class);
    AdaptConfig unlocked = new AdaptConfig();
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class)) {
      configuration.when(AdaptConfig::get).thenReturn(locked);
      assertThat(PlayerPreferences.isEnabled(adaptation, data, 3)).isTrue();
      adaptationConfig.playerPreferences.get("enabled").defaultValue = "OFF";
      assertThat(PlayerPreferences.isEnabled(adaptation, data, 3)).isFalse();
      adaptationConfig.playerPreferences.get("enabled").defaultValue = "ON";
      skillConfig.playerPreferences.get("enabled").defaultValue = "OFF";
      assertThat(PlayerPreferences.isEnabled(adaptation, data, 3)).isFalse();
      skillConfig.playerPreferences.get("enabled").defaultValue = "ON";
      assertThat(data.getPreferences().get(adaptation.getId().toString(), "enabled")).isEqualTo("OFF");
      assertThat(data.getPreferences().getSkill(SkillHost.lineKey(skill), "enabled")).isEqualTo("OFF");
      configuration.when(AdaptConfig::get).thenReturn(unlocked);
      assertThat(PlayerPreferences.isEnabled(adaptation, data, 3)).isFalse();
    }
  }

  @Test
  void globalLockRejectsWritesAndResetsWithoutSavingOrReconciling() throws Exception {
    AdaptConfig locked = TomlCodec.fromToml("playerSettingsEnabled = false\n", AdaptConfig.class);
    Adaptation<?> adaptation = mock(Adaptation.class);
    Skill<?> skill = mock(Skill.class);
    AdaptPlayer player = mock(AdaptPlayer.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class)) {
      configuration.when(AdaptConfig::get).thenReturn(locked);
      assertThat(PlayerPreferences.set(adaptation, player, CommonPreferences.ENABLED, CommonPreferences.Toggle.OFF)).isFalse();
      assertThat(PlayerPreferences.reset(adaptation, player)).isFalse();
      assertThat(PlayerPreferences.setSkillEnabled(skill, player, CommonPreferences.Toggle.OFF)).isFalse();
      assertThat(PlayerPreferences.resetSkill(skill, player)).isFalse();
    }
    verify(player, never()).getData();
    verify(player, never()).requestSave();
    verify(adaptation, never()).onPlayerPreferencesChanged(any());
  }

  @Test
  void personalEffectsRemainEditableWhenSkillSettingsAreLocked() throws Exception {
    AdaptConfig locked = TomlCodec.fromToml("playerSettingsEnabled = false\n", AdaptConfig.class);
    PlayerData data = new PlayerData();
    AdaptPlayer player = mock(AdaptPlayer.class);
    when(player.getData()).thenReturn(data);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<ClientUiService> client = mockStatic(ClientUiService.class)) {
      configuration.when(AdaptConfig::get).thenReturn(locked);
      assertThat(AestheticEffects.set(player, CommonPreferences.Toggle.OFF)).isTrue();
      assertThat(AestheticEffects.isOn(data)).isFalse();
      PlayerData restored = PlayerData.fromJson(data.toJson(false));
      assertThat(AestheticEffects.isOn(restored)).isFalse();
    }
  }
}
