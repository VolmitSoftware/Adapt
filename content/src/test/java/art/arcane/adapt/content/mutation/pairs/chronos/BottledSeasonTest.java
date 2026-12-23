package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Herbalism, second ability: Bottled Season fills composters and hives. */
class BottledSeasonTest {
  @TempDir
  Path data;

  @Test
  void theBlockUseThatFollowsABottleClickOnACalfFillsNothing() {
    bench.ability("chronos", "herbalism", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef composter = place(FakeBlockState.of("composter").with("level", "2"));
    AuraBench.bottle(bench, 100D);

    AuraBench.clickCalf(bench);
    double afterCalf = AuraBench.stored(bench);
    bench.advance(1);
    // The bottle refills by the real clock, so a slow run gains time between the two clicks.
    double beforeUse = AuraBench.stored(bench);
    AuraBench.use(bench, composter);

    assertThat(afterCalf).isLessThan(100D);
    assertThat(composter.state().property("level")).isEqualTo("2");
    assertThat(AuraBench.stored(bench)).isEqualTo(beforeUse);
  }

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBottleFillsAComposter() {
    bench.ability("chronos", "herbalism", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef composter = place(FakeBlockState.of("composter").with("level", "2"));
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, composter);

    assertThat(composter.state().property("level")).isEqualTo("8");
    assertThat(AuraBench.stored(bench)).isEqualTo(80D);
  }

  @Test
  void aBeehiveWaitsForTheSecondLevel() {
    bench.ability("chronos", "herbalism", AbilitySlot.SECOND, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef hive = place(FakeBlockState.of("beehive").with("honey_level", "0"));
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, hive);

    assertThat(hive.state().property("honey_level")).isEqualTo("0");
  }

  @Test
  void theSecondLevelFillsABeehiveForASixthOfACharge() {
    bench.ability("chronos", "herbalism", AbilitySlot.SECOND, 2);
    WatchBench.learnTimeLord(bench);
    BlockRef hive = place(FakeBlockState.of("beehive").with("honey_level", "0"));
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, hive);

    assertThat(hive.state().property("honey_level")).isEqualTo("5");
    assertThat(AuraBench.stored(bench)).isEqualTo(90D);
  }

  private BlockRef place(BlockStateRef state) {
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), state);
    return bench.world.blockAt(1, SignatureBench.Y, 0);
  }
}
