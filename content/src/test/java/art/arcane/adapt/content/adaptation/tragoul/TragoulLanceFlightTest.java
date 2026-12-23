package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TragoulLanceFlightTest {
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  @Test
  void whereNoBoltFliesAClientWithTheModSeesTheSameBoneAsAPlainOne() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Lich", 0.5D, 61D, 0.5D);
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillTragOul.class))) {
      adapt.join(player);
      Adaptation<?> lance = adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(TragoulLance.ID);
      CueClients clients = CueClients.install(adapt, player);
      FakePlayer plain = clients.plain(2.5D, 61D, 2.5D);

      TragoulLance.travelFx(lance, new Loc(platform.world(), 3.5D, 61D, 0.5D), new Loc(platform.world(), 9.5D, 61D, 0.5D), 10,
          player);
      platform.scheduler().advance(2);

      assertThat(clients.shown(player)).containsExactly(BONE);
      assertThat(clients.shown(plain)).containsExactly(BONE);
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }
}
