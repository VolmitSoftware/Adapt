package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HerbalismWorldWorkBudgetTest {
  @Test
  void beeShepherdWorkNeverExceedsItsBudget() {
    assertThat(HerbalismBeeShepherd.workFor(1000, 32)).isEqualTo(32);
    assertThat(HerbalismBeeShepherd.workFor(1000, 96)).isEqualTo(96);
    assertThat(HerbalismBeeShepherd.workFor(1000, 8)).isEqualTo(8);
    assertThat(HerbalismBeeShepherd.workFor(1000, 16)).isEqualTo(16);
  }

  @Test
  void growthAuraWorkNeverExceedsItsBudget() {
    assertThat(HerbalismGrowthPulses.workFor(1000, 32)).isEqualTo(32);
    assertThat(HerbalismGrowthPulses.workFor(1000, 16)).isEqualTo(16);
  }

  @Test
  void compostCascadeScanNeverExceedsItsBudget() {
    assertThat(HerbalismField.workFor(42875, 24576)).isEqualTo(24576);
    assertThat(HerbalismField.workFor(1_000_000, 24576)).isEqualTo(24576);
    assertThat(HerbalismField.workFor(1331, 24576)).isEqualTo(1331);
  }

  @Test
  void compostCascadeScanClampsNonsenseInput() {
    assertThat(HerbalismField.workFor(-500, 24576)).isZero();
    assertThat(HerbalismField.workFor(42875, -1)).isZero();
    assertThat(HerbalismField.workFor(0, 24576)).isZero();
  }

  @Test
  void fieldPreservesTheSphereAndOriginalOrderAcrossChunkBoundaries(@TempDir Path data) {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt ignored = TestAdapt.start(platform, List.of(SkillHerbalism.class))) {
      Loc center = new Loc(platform.world(), -1.5D, 63.5D, 15.5D);
      List<BlockPos> visited = new ArrayList<>();
      HerbalismField.scan(platform.world(), center, 17, 24576, block -> visited.add(block.pos()));
      assertThat(visited).hasSize(20479);

      platform.scheduler().regionized(true);
      platform.world().unloadChunk(-1, 1);
      visited.clear();
      HerbalismField.scan(platform.world(), center, 2.5D, 24576, block -> visited.add(block.pos()));
      List<BlockPos> expected = new ArrayList<>();
      for (int x = -2; x <= 2; x++) {
        for (int y = -2; y <= 2; y++) {
          for (int z = -2; z <= 2; z++) {
            if (x * x + y * y + z * z <= 6.25D && !(x < 2 && z > 0)) {
              expected.add(new BlockPos(x - 2, y + 63, z + 15));
            }
          }
        }
      }
      assertThat(visited).containsExactlyElementsOf(expected);
    }
  }

  @Test
  void aSweepStopsAtItsBudgetOrWhenBothPhasesHaveEnoughTargets(@TempDir Path data) {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt ignored = TestAdapt.start(platform, List.of(SkillHerbalism.class))) {
      Loc center = new Loc(platform.world(), 0, 65, 0);
      List<BlockPos> visited = new ArrayList<>();
      HerbalismField.scan(platform.world(), center, 21, 24576, block -> visited.add(block.pos()));
      assertThat(visited).hasSize(24576);
      visited.clear();
      HerbalismField.scanUntil(platform.world(), center, 21, 24576, () -> visited.size() == 3,
          block -> visited.add(block.pos()));
      assertThat(visited).hasSize(3);
    }
  }
}
