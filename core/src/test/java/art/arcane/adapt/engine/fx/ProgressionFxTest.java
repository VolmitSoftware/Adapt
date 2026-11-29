package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The level-up burst: one small burst, no sound of its own, off with its switch or the player's preference. */
class ProgressionFxTest {
  private FxHost fx;
  private WorldRef world;
  private PlayerRef player;
  private PlayerData data;
  private ContentComponent skill;

  @BeforeEach
  void install() {
    AdaptCore core = TestCores.install();
    fx = core.getPlatform().fx();
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    data = new PlayerData();
    AdaptPlayer runtime = mock(AdaptPlayer.class);
    when(runtime.getData()).thenReturn(data);
    when(runtime.getPlayer()).thenReturn(player);
    when(runtime.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, 0D, 64D, 0D));
    AdaptServer server = mock(AdaptServer.class);
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of(runtime));
    when(server.getPlayerData(player.uuid())).thenReturn(Optional.of(data));
    skill = mock(ContentComponent.class);
    when(skill.areParticlesEnabled()).thenReturn(true);
    when(skill.areSoundsEnabled()).thenReturn(true);
    FxViewers.reset();
    FxViewers.bumpTick();
    FxBudget.resetTick();
  }

  @AfterEach
  void clear() {
    FxViewers.reset();
    FxBudget.resetTick();
    TestCores.clear();
  }

  @Test
  void aLevelUpDrawsOneSmallBurstAndNoSound() throws Exception {
    burst("");

    ArgumentCaptor<Integer> counts = ArgumentCaptor.forClass(Integer.class);
    verify(fx, atLeastOnce()).particle(eq(player), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        counts.capture(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
    assertThat(counts.getAllValues().stream().mapToInt(Integer::intValue).sum()).isBetween(1, 12);
    verify(player, never()).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
  }

  @Test
  void theProgressionParticlesSwitchTurnsTheBurstOff() throws Exception {
    burst("progressionParticlesEnabled = false\n");

    verifyNoParticles();
  }

  @Test
  void aPlayerWithAestheticEffectsOffGetsNoBurst() throws Exception {
    data.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "OFF");

    burst("");

    verifyNoParticles();
  }

  private void burst(String toml) throws Exception {
    AdaptConfig config = TomlCodec.fromToml(toml, AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      scheduling.when(() -> Tasks.runEntity(any(PlayerRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      FxPresets.levelUpBurst(skill, player, 30);
    }
  }

  private void verifyNoParticles() {
    verify(fx, never()).particle(eq(player), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        any(Integer.class), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
  }
}
