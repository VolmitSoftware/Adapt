package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

/** Axes leading Discovery, first ability: Clearing Sight lights the chests near a felled stump. */
class ClearingSightTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillDiscovery.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -10; x <= 20; x++) {
      for (int z = -10; z <= 20; z++) {
        axes.bench.world.set(x, 60, z, "dirt");
      }
    }
  }

  private void fellLighting(int blocks) {
    try (MockedStatic<KeenEyeScan> scan = mockStatic(KeenEyeScan.class, CALLS_REAL_METHODS)) {
      axes.fell(3, 3);
      scan.verify(() -> KeenEyeScan.glimmer(any(), any(), any(), any(), anyInt()), times(blocks));
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFellNearAChestLightsIt() {
    axes.bench.ability("axes", "discovery", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.world.set(6, 61, 0, "chest");

    fellLighting(1);
  }

  @Test
  void aChestPastTheFirstLevelRangeNeedsAHigherLevel() {
    axes.bench.ability("axes", "discovery", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.world.set(3, 61, 23, "chest");

    fellLighting(0);
  }

  @Test
  void aFellWithNothingAroundStaysQuiet() {
    axes.bench.ability("axes", "discovery", AbilitySlot.FIRST, 3);
    axes.bench.upgrade("axes", Timberfall.class, 1);

    fellLighting(0);
  }
}
