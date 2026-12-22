package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Jet listeners pair abilities register on Hydro Jet. */
class SeaborneHydroJetHooksTest {
  private static final String KEY = "test.hydro_jet_hooks";

  @TempDir
  Path data;

  @Test
  void aKeyedJetListenerHearsTheHeadingAndTheSameKeyReplacesIt() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Jetter", 0.5D, 60D, 0.5D);
    List<Vec3> first = new ArrayList<>();
    List<Vec3> second = new ArrayList<>();
    Vec3 heading = new Vec3(1D, 0D, 0D);

    SeaborneHydroJet.onJet(KEY, (PlayerRef p, Vec3 h) -> first.add(h));
    SeaborneHydroJet.jetted(player, heading);
    SeaborneHydroJet.onJet(KEY, (PlayerRef p, Vec3 h) -> second.add(h));
    SeaborneHydroJet.jetted(player, heading);
    SeaborneHydroJet.onJet(KEY, (PlayerRef p, Vec3 h) -> { });

    assertThat(first).containsExactly(heading);
    assertThat(second).containsExactly(heading);
  }
}
