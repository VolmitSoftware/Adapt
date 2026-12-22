package art.arcane.adapt.content.adaptation.axe.upgraded;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The durability one Worldsplitter throw costs, as other abilities read it. */
class WorldsplitterDurabilityCostTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theCostFollowsTheConfiguredThrowCost() {
    Worldsplitter worldsplitter = bench.upgrade("axes", Worldsplitter.class, 1);
    int configured = worldsplitter.getDurabilityCost();
    worldsplitter.getConfig().durabilityCost = 7;

    assertThat(configured).isEqualTo(3);
    assertThat(worldsplitter.getDurabilityCost()).isEqualTo(7);
  }
}
