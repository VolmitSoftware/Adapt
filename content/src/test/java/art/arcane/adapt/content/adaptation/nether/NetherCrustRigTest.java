package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Who sees the basalt on the lava: a footprint has a cue of its own, a held plate has one only while it is attached. */
class NetherCrustRigTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private Adaptation<?> owner;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    adapt.join(player);
    owner = adapt.core().getAdaptServer().getSkillRegistry().getSkill("nether").getAdaptations().stream()
        .filter(NetherLavaWalker.class::isInstance).findFirst().orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPlateWithoutAnAttachedCueIsShownToClientsWithTheModToo() {
    CueClients clients = CueClients.install(adapt, player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

    NetherCrustRig.plate(owner, player, player.location(), 1D);

    assertThat(clients.shown(player)).containsExactly(NetherCrustRig.BASALT);
    assertThat(clients.shown(plain)).containsExactly(NetherCrustRig.BASALT);
  }

  @Test
  void aFootprintIsOnlyForPlayersWhoAreSentNoCrustCue() {
    CueClients clients = CueClients.install(adapt, player);
    FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

    NetherCrustRig.step(owner, player, 0.8D, 20);

    assertThat(clients.shown(player)).isEmpty();
    assertThat(clients.shown(plain)).containsExactly(NetherCrustRig.BASALT);
  }
}
