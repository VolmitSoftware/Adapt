package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectReachHooksTest {
  private static final Id SOURCE = Id.adapt("test/reach");

  @TempDir
  Path data;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    ArchitectReach.withdraw(SOURCE);
    ArchitectReach.bonus(bench.player, SOURCE, 0D, 0);
    bench.close();
  }

  @Test
  void withNothingAddedAnAimKeepsItsOwnReach() {
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void theLargestContributionWinsOverTheAimsOwnReachUntilWithdrawn() {
    ArchitectReach.contribute(SOURCE, (PlayerRef player) -> 12D);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(12D);
    assertThat(ArchitectReach.reach(bench.player, 20D)).isEqualTo(20D);

    ArchitectReach.withdraw(SOURCE);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void aBonusAddsReachAndAZeroBonusEndsIt() {
    ArchitectReach.bonus(bench.player, SOURCE, 3D, 200);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(8D);

    ArchitectReach.bonus(bench.player, SOURCE, 0D, 0);
    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }
}
