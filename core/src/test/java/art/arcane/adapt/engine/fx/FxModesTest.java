package art.arcane.adapt.engine.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.content.ContentComponent;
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
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@code effects.mode}: FULL sends cues and shapes as before, SIMPLE draws small dust to everyone nearby instead,
 * PER_PLAYER draws it for the causing player alone, and functional effects ignore the mode.
 */
class FxModesTest {
  private static final Id CUE = Id.adapt("test_cue");
  private static final Id DUST = Id.minecraft("dust");

  private FxHost fx;
  private WorldRef world;
  private PlayerRef bystander;
  private PlayerRef cause;
  private ContentComponent owner;
  private Loc at;

  @BeforeEach
  void install() {
    AdaptCore core = TestCores.install();
    fx = core.getPlatform().fx();
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    bystander = player();
    cause = player();
    AdaptServer server = mock(AdaptServer.class);
    TestCores.setField(core, "adaptServer", server);
    List<AdaptPlayer> online = List.of(runtime(bystander, 1D), runtime(cause, 0D));
    when(server.getOnlineAdaptPlayerSnapshot()).thenReturn(online);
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
  void fullSendsTheCueToCapableClientsAndDrawsNoStandIn() throws Exception {
    AtomicBoolean fellBack = new AtomicBoolean();

    try (MockedStatic<FidelityChannels> channels = capableClients()) {
      run("FULL", () -> new FxBridge().cue(owner, at, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
          (FxEmitter emitter) -> fellBack.set(true)));
      channels.verify(() -> FidelityChannels.send(eq(cause.uuid()), any(FxFrame.Cue.class), any(FxPriority.class)));
      channels.verify(() -> FidelityChannels.send(eq(bystander.uuid()), any(FxFrame.Cue.class), any(FxPriority.class)));
    }

    assertThat(fellBack).isTrue();
    verifyNoParticles(cause);
    verifyNoParticles(bystander);
  }

  @Test
  void aCueAtAPlaceCarriesTheLookOfItsCause() throws Exception {
    Loc looking = new Loc(world, 0D, 64D, 0D, 90F, 0F);
    when(cause.location()).thenReturn(looking);
    ArgumentCaptor<FxFrame> sent = ArgumentCaptor.forClass(FxFrame.class);

    try (MockedStatic<FidelityChannels> channels = capableClients()) {
      run("FULL", () -> new FxBridge().cue(owner, at, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
          (FxEmitter emitter) -> { }));
      channels.verify(() -> FidelityChannels.send(eq(bystander.uuid()), sent.capture(), any(FxPriority.class)));
    }

    assertThat(((FxFrame.Cue) sent.getValue()).args().vector(FxFrame.CAUSE_LOOK, null)).isEqualTo(looking.direction());
  }

  @Test
  void simpleSendsNoCueAndDrawsSmallDustForEveryoneWithTheFallbacksSounds() throws Exception {
    try (MockedStatic<FidelityChannels> channels = capableClients()) {
      run("SIMPLE", () -> new FxBridge().cue(owner, at, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
          this::draw));
      channels.verify(() -> FidelityChannels.send(any(UUID.class), any(FxFrame.class), any(FxPriority.class)), never());
    }

    for (PlayerRef viewer : List.of(cause, bystander)) {
      assertThat(particlesSeenBy(viewer)).isNotEmpty().allSatisfy((ParticleSpec spec) -> assertThat(spec.type()).isEqualTo(DUST));
      verify(viewer).playSound(any(Loc.class), eq(Sounds.UI_BUTTON_CLICK), any(SoundCategory.class), anyFloat(), anyFloat());
    }
  }

  @Test
  void simpleEmittersDrawAFewDustParticlesFlatInsteadOfShapes() throws Exception {
    try (MockedStatic<FidelityChannels> channels = capableClients()) {
      run("SIMPLE", () -> Fx.now(owner, at, FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause)
          .ring(Particles.FLAME, 1.5D, 32, 0D));
      channels.verify(() -> FidelityChannels.send(any(UUID.class), any(FxFrame.class), any(FxPriority.class)), never());
    }

    assertThat(particlesSeenBy(bystander)).hasSize(8).allSatisfy((ParticleSpec spec) -> assertThat(spec.type()).isEqualTo(DUST));
  }

  @Test
  void perPlayerReachesOnlyTheCausingPlayer() throws Exception {
    run("PER_PLAYER", () -> new FxBridge().cue(owner, at, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
        this::draw));

    assertThat(particlesSeenBy(cause)).isNotEmpty();
    verify(cause).playSound(any(Loc.class), eq(Sounds.UI_BUTTON_CLICK), any(SoundCategory.class), anyFloat(), anyFloat());
    verifyNoParticles(bystander);
    verify(bystander, never()).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
  }

  @Test
  void perPlayerShowsAnEffectWithNoCauseToNobody() throws Exception {
    run("PER_PLAYER", () -> draw(Fx.now(owner, at, FxPriority.GAMEPLAY, FxKind.AESTHETIC, null)));

    for (PlayerRef viewer : List.of(cause, bystander)) {
      verifyNoParticles(viewer);
      verify(viewer, never()).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
    }
  }

  @Test
  void functionalEffectsKeepTheirLookAndAudienceInEveryMode() throws Exception {
    for (String mode : List.of("SIMPLE", "PER_PLAYER")) {
      FxViewers.bumpTick();
      FxBudget.resetTick();
      run(mode, () -> draw(Fx.now(owner, at, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, null)));
    }

    for (PlayerRef viewer : List.of(cause, bystander)) {
      assertThat(particlesSeenBy(viewer)).hasSize(2).allSatisfy((ParticleSpec spec) -> assertThat(spec).isEqualTo(Particles.FLAME));
    }
  }

  @Test
  void attachmentsAreInactiveOutsideFullSoTheCallerRunsItsTimeline() throws Exception {
    EntityRef entity = mock(EntityRef.class);
    when(entity.isValid()).thenReturn(true);
    when(entity.world()).thenReturn(world);
    FxAttach[] attached = new FxAttach[1];

    run("SIMPLE", () -> attached[0] = new FxBridge().attach(owner, entity, FxCue.of(CUE), FxKind.AESTHETIC, cause));

    assertThat(attached[0].active()).isFalse();
  }

  @Test
  void aCueOnAnInvisibleSourceReachesOnlyTheSourceItself() throws Exception {
    when(cause.isInvisible()).thenReturn(true);
    when(cause.world()).thenReturn(world);
    when(cause.location()).thenReturn(at);
    when(cause.entityId()).thenReturn(41);

    try (MockedStatic<FidelityChannels> channels = capableClients()) {
      channels.when(() -> FidelityChannels.has(eq(bystander.uuid()), anyInt())).thenReturn(false);
      run("FULL", () -> new FxBridge().cue(owner, cause, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
          this::draw));
      channels.verify(() -> FidelityChannels.send(eq(cause.uuid()), any(FxFrame.Cue.class), any(FxPriority.class)));
      channels.verify(() -> FidelityChannels.send(eq(bystander.uuid()), any(FxFrame.class), any(FxPriority.class)), never());
    }

    verifyNoParticles(bystander);
    verify(bystander, never()).playSound(any(Loc.class), any(Id.class), any(SoundCategory.class), anyFloat(), anyFloat());
  }

  @Test
  void aCueOnAVisibleSourceReachesEveryone() throws Exception {
    when(cause.world()).thenReturn(world);
    when(cause.location()).thenReturn(at);
    when(cause.entityId()).thenReturn(41);

    try (MockedStatic<FidelityChannels> channels = capableClients()) {
      run("FULL", () -> new FxBridge().cue(owner, cause, FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, cause,
          this::draw));
      channels.verify(() -> FidelityChannels.send(eq(bystander.uuid()), any(FxFrame.Cue.class), any(FxPriority.class)));
    }
  }

  private void draw(FxEmitter emitter) {
    emitter.particle(Particles.FLAME, 1, 0D, 0D, 0D, 0D, 0D).sound(Sounds.UI_BUTTON_CLICK, 0.5F, 1F);
  }

  private void run(String mode, Runnable effect) throws Exception {
    AdaptConfig config = TomlCodec.fromToml("[effects]\nmode = \"" + mode + "\"\n", AdaptConfig.class);
    assertThat(config.getEffects().getMode().name()).isEqualTo(mode);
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

  private static MockedStatic<FidelityChannels> capableClients() {
    MockedStatic<FidelityChannels> channels = mockStatic(FidelityChannels.class);
    channels.when(() -> FidelityChannels.has(any(UUID.class), anyInt())).thenReturn(true);
    return channels;
  }

  private List<ParticleSpec> particlesSeenBy(PlayerRef viewer) {
    ArgumentCaptor<ParticleSpec> specs = ArgumentCaptor.forClass(ParticleSpec.class);
    verify(fx, atLeastOnce()).particle(eq(viewer), specs.capture(), anyDouble(), anyDouble(), anyDouble(),
        anyInt(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
    return specs.getAllValues();
  }

  private void verifyNoParticles(PlayerRef viewer) {
    verify(fx, never()).particle(eq(viewer), any(ParticleSpec.class), anyDouble(), anyDouble(), anyDouble(),
        anyInt(), anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
  }

  private AdaptPlayer runtime(PlayerRef player, double x) {
    AdaptPlayer runtime = mock(AdaptPlayer.class);
    when(runtime.getData()).thenReturn(new PlayerData());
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
