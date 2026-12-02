package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.internal.PackLookViewers;
import art.arcane.adapt.engine.preference.AestheticEffects;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.FxHost;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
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
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The level-up cue's fallback: a rune ring and rising band of glass block displays with no item displays, particles or
 * sound, off with its switch or the player's preference; outside FULL a small dust stand-in instead of any display.
 * A viewer whose client loaded the pack gets the pack's models in place of the glass.
 */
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
    ItemRef icon = mock(ItemRef.class);
    when(icon.copyWithAmount(anyInt())).thenReturn(icon);
    ItemOps items = mock(ItemOps.class);
    when(items.create(any(Id.class), anyInt())).thenReturn(icon);
    when(items.blockState(any(Id.class))).thenReturn(mock(BlockStateRef.class));
    when(core.getPlatform().host().items()).thenReturn(items);
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    when(player.world()).thenReturn(world);
    when(world.isLoaded()).thenReturn(true);
    when(world.players()).thenReturn(List.of(player));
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
    AdaptPorts.uninstall(PackLookViewers.class);
    TestCores.clear();
  }

  @Test
  void aLevelUpDrawsARuneRingAndBandOfGlassWithNoItemsParticlesOrSound() throws Exception {
    burst("");

    verify(world, times(28)).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
    verify(world, never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verifyNoParticles();
    verify(player, never()).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
  }

  @Test
  void aPackViewerGetsThePackModelsAndNoGlass() throws Exception {
    packLoaded(true);

    burst("");

    verify(world, times(4)).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, never()).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
    verifyNoParticles();
  }

  @Test
  void aPackViewerOutsideFullGetsOnlyTheDust() throws Exception {
    packLoaded(true);

    burst("[effects]\nmode = \"SIMPLE\"\n");

    verify(world, never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, never()).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
  }

  @Test
  void outsideFullALevelUpDrawsDustInsteadOfDisplays() throws Exception {
    burst("[effects]\nmode = \"SIMPLE\"\n");

    verify(world, never()).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
    verify(world, never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(fx, atLeastOnce()).particle(eq(player), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        any(Integer.class), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
  }

  @Test
  void theProgressionParticlesSwitchTurnsTheBurstOff() throws Exception {
    burst("progressionParticlesEnabled = false\n");

    verifyNothingDrawn();
  }

  @Test
  void aPlayerWithAestheticEffectsOffGetsNoBurst() throws Exception {
    data.getPreferences().setPlayer(AestheticEffects.PREFERENCE.id(), "OFF");

    burst("");

    verifyNothingDrawn();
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
      scheduling.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class), anyInt())).thenReturn(true);
      FxPresets.levelUpBurst(skill, player, 30);
    }
  }

  private static void packLoaded(boolean loaded) {
    AdaptPorts.install(PackLookViewers.class, new PackLookViewers() {
      @Override
      public boolean loaded(PlayerRef viewer) {
        return loaded;
      }
    });
  }

  private void verifyNothingDrawn() {
    verifyNoParticles();
    verify(world, never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, never()).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
  }

  private void verifyNoParticles() {
    verify(fx, never()).particle(eq(player), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        any(Integer.class), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
  }
}
