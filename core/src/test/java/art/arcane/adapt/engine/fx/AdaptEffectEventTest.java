package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.engine.bridge.FxBridge;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.EntityRef;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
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

/** {@link AdaptEffectEvent} lets a listener cancel or re-skin an owner's effect before any viewer is reached. */
class AdaptEffectEventTest {
  private static final Id CUE = Id.adapt("test_cue");

  private AdaptCore core;
  private FxHost fx;
  private WorldRef world;
  private PlayerRef viewer;
  private ContentComponent owner;
  private Loc at;

  @BeforeEach
  void install() {
    core = TestCores.install();
    fx = core.getPlatform().fx();
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    viewer = mock(PlayerRef.class);
    when(viewer.uuid()).thenReturn(UUID.randomUUID());
    AdaptPlayer runtime = mock(AdaptPlayer.class);
    when(runtime.getData()).thenReturn(new PlayerData());
    when(runtime.getPlayer()).thenReturn(viewer);
    when(runtime.getFxPosition()).thenReturn(new AdaptPlayer.FxPosition(world, 0D, 64D, 0D));
    AdaptServer server = mock(AdaptServer.class);
    TestCores.setField(core, "adaptServer", server);
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(List.of(runtime));
    when(server.getPlayerData(any(UUID.class))).thenReturn(Optional.empty());
    owner = mock(ContentComponent.class);
    when(owner.areParticlesEnabled()).thenReturn(true);
    when(owner.areSoundsEnabled()).thenReturn(true);
    at = new Loc(world, 0D, 64D, 0D);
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
  void withoutListenersNoEventIsBuiltAndTheEmitterDraws() throws Exception {
    assertThat(FxEvents.listening()).isFalse();

    run(() -> draw(Fx.now(owner, at, FxPriority.GAMEPLAY, FxKind.AESTHETIC, null)));

    verifyDrawn(1);
  }

  @Test
  void aCancelledEmitterDrawsNothingAndTheListenerSeesTheEffect() throws Exception {
    List<AdaptEffectEvent> seen = new ArrayList<>();
    core.getBus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      seen.add(event);
      event.setCancelled(true);
    });

    run(() -> draw(Fx.now(owner, at, FxPriority.COMBAT, FxKind.AESTHETIC, viewer)));

    verifyDrawn(0);
    assertThat(seen).hasSize(1);
    assertThat(seen.get(0).type()).isEqualTo(AdaptEffectEvent.Type.EMITTER);
    assertThat(seen.get(0).owner()).isSameAs(owner);
    assertThat(seen.get(0).location()).isEqualTo(at);
    assertThat(seen.get(0).priority()).isEqualTo(FxPriority.COMBAT);
    assertThat(seen.get(0).cause()).isSameAs(viewer);
  }

  @Test
  void aCancelledCueSendsNoCueAndRunsNoFallback() throws Exception {
    core.getBus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> event.setCancelled(true));
    AtomicBoolean fellBack = new AtomicBoolean();

    try (MockedStatic<FidelityChannels> channels = mockStatic(FidelityChannels.class)) {
      channels.when(() -> FidelityChannels.has(any(UUID.class), anyInt())).thenReturn(true);
      run(() -> new FxBridge().cue(owner, at, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, null,
          (FxEmitter emitter) -> {
            fellBack.set(true);
            draw(emitter);
          }));
      channels.verify(() -> FidelityChannels.send(any(UUID.class), any(FxFrame.class), any(FxPriority.class)), never());
    }

    assertThat(fellBack).isFalse();
    verifyDrawn(0);
  }

  @Test
  void aCueSendsTheArgumentsAListenerGaveIt() throws Exception {
    FxArgs replaced = FxArgs.builder().number("size", 3D).build();
    core.getBus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      assertThat(event.cue()).isEqualTo(CUE);
      event.args(replaced);
    });
    ArgumentCaptor<FxFrame> sent = ArgumentCaptor.forClass(FxFrame.class);

    try (MockedStatic<FidelityChannels> channels = mockStatic(FidelityChannels.class)) {
      channels.when(() -> FidelityChannels.has(any(UUID.class), anyInt())).thenReturn(true);
      run(() -> new FxBridge().cue(owner, at, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, null,
          (FxEmitter emitter) -> draw(emitter)));
      channels.verify(() -> FidelityChannels.send(eq(viewer.uuid()), sent.capture(), eq(FxPriority.GAMEPLAY)));
    }

    assertThat(sent.getValue()).isInstanceOf(FxFrame.Cue.class);
    assertThat(((FxFrame.Cue) sent.getValue()).args()).isEqualTo(replaced);
  }

  @Test
  void aCancelledAttachmentStaysActiveSoNoFallbackRuns() {
    core.getBus().register(this, AdaptEffectEvent.class, (AdaptEffectEvent event) -> event.setCancelled(true));
    EntityRef entity = mock(EntityRef.class);
    when(entity.isValid()).thenReturn(true);

    FxAttach attach = new FxBridge().attach(owner, entity, FxCue.of(CUE), FxKind.AESTHETIC, null);

    assertThat(attach.cancelled()).isTrue();
    assertThat(attach.active()).isTrue();
    attach.end();
    assertThat(attach.active()).isFalse();
  }

  private void run(Runnable effect) throws Exception {
    AdaptConfig config = TomlCodec.fromToml("", AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      scheduling.when(() -> Tasks.runEntity(any(PlayerRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      effect.run();
    }
  }

  private void draw(FxEmitter emitter) {
    emitter.particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D).sound(Sounds.UI_BUTTON_CLICK, 0.5F, 1F);
  }

  private void verifyDrawn(int times) {
    verify(fx, times(times)).particle(eq(viewer), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        anyInt(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
    verify(viewer, times(times)).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(),
        anyFloat());
  }
}
