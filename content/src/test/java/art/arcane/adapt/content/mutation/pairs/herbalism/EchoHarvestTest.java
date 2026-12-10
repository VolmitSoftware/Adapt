package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Chronos, second ability: Echo Harvest repeats Harvest &amp; Replant down the row. */
class EchoHarvestTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    FakeBreakWaves.uninstall();
    bench.close();
  }

  @Test
  void theHarvestEchoesTwoCropsPastTheSweepAtTheFirstLevel() {
    bench.ability("herbalism", "chronos", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("herbalism", "chronos", AbilitySlot.SECOND, EchoHarvest.class)).isNotNull();
    HerbalismG2Tests.learnReplant(bench);
    List<BlockRef> row = row(14);

    HerbalismG2Tests.click(bench, row.get(0));
    int swept = harvested(row);
    bench.advance(60);

    assertThat(swept).isPositive().isLessThan(12);
    assertThat(harvested(row)).isEqualTo(swept + 2);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theHarvestEchoesPastASweepBrokenAsAWave() {
    FakeBreakWaves waves = FakeBreakWaves.install();
    bench.ability("herbalism", "chronos", AbilitySlot.SECOND, 1);
    HerbalismG2Tests.learnReplant(bench);
    List<BlockRef> row = row(14);

    HerbalismG2Tests.click(bench, row.get(0));
    while (waves.running()) {
      bench.advance(1);
    }
    int swept = harvested(row);
    bench.advance(60);

    assertThat(swept).isPositive().isLessThan(12);
    assertThat(harvested(row)).isEqualTo(swept + 2);
  }

  @Test
  void theTopLevelEchoesSixCrops() {
    bench.ability("herbalism", "chronos", AbilitySlot.SECOND, 3);
    HerbalismG2Tests.learnReplant(bench);
    List<BlockRef> row = row(20);

    HerbalismG2Tests.click(bench, row.get(0));
    int swept = harvested(row);
    bench.advance(100);

    assertThat(harvested(row)).isEqualTo(swept + 6);
  }

  @Test
  void theEchoStopsWhereTheRowEnds() {
    bench.ability("herbalism", "chronos", AbilitySlot.SECOND, 3);
    HerbalismG2Tests.learnReplant(bench);
    List<BlockRef> row = row(20);
    HerbalismG2Tests.click(bench, row.get(0));
    int swept = harvested(row);
    bench.world.set(new BlockPos(2 + swept, SignatureBench.Y, 0), FakeBlockState.of("air"));
    bench.advance(100);

    assertThat(harvested(row)).isEqualTo(swept);
  }

  private List<BlockRef> row(int length) {
    List<BlockRef> row = new ArrayList<>();
    for (int i = 0; i < length; i++) {
      row.add(HerbalismG2Tests.crop(bench, 2 + i, 0, 7));
    }
    return row;
  }

  private static int harvested(List<BlockRef> row) {
    int harvested = 0;
    for (BlockRef crop : row) {
      harvested += crop.state().age() == 0 ? 1 : 0;
    }
    return harvested;
  }
}
