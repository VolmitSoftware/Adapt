package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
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
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Aesthetic effects are dropped for everyone when the causing player turned them off, when the server's aesthetic
 * switches are off, or when the owner's own settings are off; functional effects ignore all three, and a locked
 * policy holds every player at the server default.
 */
class FxKindGatingTest {
  private AdaptCore core;
  private FxHost fx;
  private WorldRef world;
  private PlayerRef viewer;
  private PlayerRef cause;
  private PlayerData causeData;
  private ContentComponent owner;

  @BeforeEach
  void install() {
    core = TestCores.install();
    fx = core.getPlatform().fx();
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    viewer = player();
    cause = player();
    causeData = new PlayerData();
    AdaptServer server = mock(AdaptServer.class);
    AdaptPlayer viewerRuntime = runtime(viewer, new PlayerData(), 1D);
    AdaptPlayer causeRuntime = runtime(cause, causeData, 0D);
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of(viewerRuntime, causeRuntime));
    when(server.getPlayerData(cause.uuid())).thenReturn(Optional.of(causeData));
    owner = mock(ContentComponent.class);
    when(owner.areParticlesEnabled()).thenReturn(true);
    when(owner.areSoundsEnabled()).thenReturn(true);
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
  void aestheticEffectsDrawWhileEverythingAllowsThem() throws Exception {
    emit(config(""), FxKind.AESTHETIC);

    verifyDrawn(1, 1);
  }

  @Test
  void aestheticEffectsAreNotSentWhenTheCausingPlayerTurnedThemOff() throws Exception {
    causeData.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "OFF");

    emit(config(""), FxKind.AESTHETIC);

    verifyDrawn(0, 0);
  }

  @Test
  void aestheticParticlesAndSoundsFollowTheirServerSwitches() throws Exception {
    emit(config("[effects]\naestheticParticles = false\n"), FxKind.AESTHETIC);
    verifyDrawn(0, 1);

    FxViewers.bumpTick();
    FxBudget.resetTick();
    emit(config("[effects]\naestheticSounds = false\n"), FxKind.AESTHETIC);
    verifyDrawn(1, 1);
  }

  @Test
  void aestheticEffectsFollowTheOwnersOwnSettings() throws Exception {
    when(owner.areParticlesEnabled()).thenReturn(false);
    when(owner.areSoundsEnabled()).thenReturn(false);

    emit(config(""), FxKind.AESTHETIC);

    verifyDrawn(0, 0);
  }

  @Test
  void functionalEffectsIgnoreThePreferenceTheServerSwitchesAndTheOwnersSettings() throws Exception {
    causeData.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "OFF");
    when(owner.areParticlesEnabled()).thenReturn(false);
    when(owner.areSoundsEnabled()).thenReturn(false);

    emit(config("[effects]\naestheticParticles = false\naestheticSounds = false\n"), FxKind.FUNCTIONAL);

    verifyDrawn(1, 1);
  }

  @Test
  void aLockedPolicyHoldsEveryPlayerAtTheServerDefault() throws Exception {
    String lockedOff = "[effects.aestheticPreference]\nplayerEditable = false\ndefaultValue = \"OFF\"\nallowedValues = [\"ON\", \"OFF\"]\n";
    causeData.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "ON");
    emit(config(lockedOff), FxKind.AESTHETIC);
    verifyDrawn(0, 0);

    String lockedOn = "[effects.aestheticPreference]\nplayerEditable = false\ndefaultValue = \"ON\"\nallowedValues = [\"ON\", \"OFF\"]\n";
    causeData.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "OFF");
    FxViewers.bumpTick();
    FxBudget.resetTick();
    emit(config(lockedOn), FxKind.AESTHETIC);
    verifyDrawn(1, 1);
  }

  @Test
  void aServerDefaultOfOffAppliesToPlayersWhoNeverChose() throws Exception {
    emit(config("[effects.aestheticPreference]\ndefaultValue = \"OFF\"\nallowedValues = [\"ON\", \"OFF\"]\n"), FxKind.AESTHETIC);

    verifyDrawn(0, 0);
  }

  private void emit(AdaptConfig config, FxKind kind) {
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      scheduling.when(() -> Tasks.runEntity(any(PlayerRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      Fx.now(owner, new Loc(world, 0D, 64D, 0D), FxPriority.GAMEPLAY, kind, cause)
          .only(viewer)
          .particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D)
          .sound(Sounds.UI_BUTTON_CLICK, 0.5F, 1F);
    }
  }

  /** {@code particles} and {@code sounds} are the totals the viewer has received so far. */
  private void verifyDrawn(int particles, int sounds) {
    verify(fx, times(particles)).particle(eq(viewer), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        anyInt(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
    if (sounds == 0) {
      verify(viewer, never()).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
    } else {
      verify(viewer, times(sounds)).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
    }
  }

  private static AdaptConfig config(String toml) throws Exception {
    return TomlCodec.fromToml(toml, AdaptConfig.class);
  }

  private AdaptPlayer runtime(PlayerRef player, PlayerData data, double x) {
    AdaptPlayer runtime = mock(AdaptPlayer.class);
    when(runtime.getData()).thenReturn(data);
    when(runtime.getPlayer()).thenReturn(player);
    when(runtime.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, x, 64D, 0D));
    return runtime;
  }

  private static PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    return player;
  }
}
