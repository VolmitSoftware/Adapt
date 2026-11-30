package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Discovery, first ability: Charted Catch reels up charts to unvisited structures. */
class ChartedCatchTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillDiscovery.class, "discovery");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aCatchWithoutAStructureNearbyBringsNoChart() {
    ChartedCatch ability = sea.ability(AbilitySlot.FIRST, 3, ChartedCatch.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("paper")).isZero();
  }

  @Test
  void withoutTheAbilityNoChartComes() {
    sea.mutateOnly();

    sea.catchFish("cod", 3D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("paper")).isZero();
  }
}
