package art.arcane.adapt.content.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Looks without a cue round them: a cue of their own for clients with the mod, the display's stand-in in a reduced effects mode. */
class LooksUncuedTest {
  private static final Rgb RED = new Rgb(230, 60, 90);

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private CueClients clients;
  private Adaptation<?> owner;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Modded", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTragOul.class));
    adapt.join(player);
    clients = CueClients.install(adapt, player);
    owner = adapt.core().getAdaptServer().getSkillRegistry().getSkill("tragoul").getAdaptations().get(0);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aClientWithTheModIsSentTheLook() {
    Loc at = player.location();

    Looks.gatherUncued(owner, at, 1.2D, 1.4D, 8, RED, FxKind.AESTHETIC, player);
    TradeLooks.frameUncued(owner, at, Vec3.UP, TradeLooks.Frame.STRAP, 0.8D, 0.15D, 0D, 10, null, FxKind.AESTHETIC, player);

    assertThat(clients.cues(player)).containsExactly(Looks.GATHER, TradeLooks.FRAME);
    assertThat(clients.shown(player)).isEmpty();
  }

  @Test
  void aReducedEffectsModeKeepsTheDisplaysOwnStandIn() throws Exception {
    Loc at = player.location();

    assertThat(reduced(() -> Looks.gatherUncued(owner, at, 1.2D, 1.4D, 8, RED, FxKind.AESTHETIC, player)))
        .isNotEmpty()
        .isEqualTo(reduced(() -> Looks.gatherRig(owner, at, 1.2D, 1.4D, 8, RED, FxKind.AESTHETIC, player)));
    assertThat(reduced(() -> Looks.shellUncued(owner, at, 1.5D, true, 14, RED, FxKind.AESTHETIC, player)))
        .isNotEmpty()
        .isEqualTo(reduced(() -> Looks.shellRig(owner, at, 1.5D, true, 14, RED, FxKind.AESTHETIC, player)));
    assertThat(clients.cues(player)).isEmpty();
  }

  /** The particles {@code look} draws under {@code effects.mode = "SIMPLE"}. */
  private List<RecordingFx.Particle> reduced(Runnable look) throws Exception {
    AdaptConfig simple = TomlCodec.fromToml("[effects]\nmode = \"SIMPLE\"\n", AdaptConfig.class);
    adapt.core().getFxDirector().onTick();
    platform.fx().clear();
    try (MockedStatic<AdaptConfig> config = mockStatic(AdaptConfig.class, CALLS_REAL_METHODS)) {
      config.when(AdaptConfig::get).thenReturn(simple);
      look.run();
    }
    return platform.fx().particles();
  }
}
