package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Architect, third ability: Patina Clock ages copper. */
class PatinaClockTest {
  @TempDir
  Path data;

  @Test
  void theBlockUseThatFollowsABottleClickOnACalfAgesNoCopper() {
    bench.ability("chronos", "architect", AbilitySlot.THIRD, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef copper = copper("copper_block");
    AuraBench.bottle(bench, 100D);

    AuraBench.clickCalf(bench);
    double afterCalf = AuraBench.stored(bench);
    bench.advance(1);
    AuraBench.use(bench, copper);

    assertThat(afterCalf).isLessThan(100D);
    assertThat(copper.type().path()).isEqualTo("copper_block");
    assertThat(AuraBench.stored(bench)).isEqualTo(afterCalf);
  }

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBottleUsedOnCopperAgesItOneStage() {
    bench.ability("chronos", "architect", AbilitySlot.THIRD, 1);
    WatchBench.learnTimeLord(bench);
    BlockRef copper = copper("copper_block");
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, copper);

    assertThat(copper.type().path()).isEqualTo("exposed_copper");
    assertThat(AuraBench.stored(bench)).isEqualTo(80D);
  }

  @Test
  void itNamesTimeInABottleAsItsRequirement() {
    bench.ability("chronos", "architect", AbilitySlot.THIRD, 1);

    assertThat(bench.handler("chronos", "architect", AbilitySlot.THIRD, PatinaClock.class).getRequired())
        .containsExactly(ChronosTimeInABottle.ID);
  }

  @Test
  void waxedCopperDoesNotAge() {
    bench.ability("chronos", "architect", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);
    BlockRef copper = copper("waxed_copper_block");
    AuraBench.bottle(bench, 100D);

    AuraBench.use(bench, copper);

    assertThat(copper.type().path()).isEqualTo("waxed_copper_block");
  }

  @Test
  void theNextStageNamesFollowVanilla() {
    assertThat(AuraKit.nextCopperStage(art.arcane.adapt.platform.value.Id.minecraft("exposed_cut_copper")).path())
        .isEqualTo("weathered_cut_copper");
    assertThat(AuraKit.nextCopperStage(art.arcane.adapt.platform.value.Id.minecraft("oxidized_copper"))).isNull();
  }

  private BlockRef copper(String type) {
    BlockPos pos = new BlockPos(1, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of(type));
    return bench.world.blockAt(1, SignatureBench.Y, 0);
  }
}
