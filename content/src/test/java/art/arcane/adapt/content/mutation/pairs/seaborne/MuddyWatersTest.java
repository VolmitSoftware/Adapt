package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Excavation, second ability: Muddy Waters hooks treasure over soft bottoms. */
class MuddyWatersTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSureRollOverSandTurnsTheCatchToTreasure() {
    MuddyWaters ability = sea.ability(AbilitySlot.SECOND, 1, MuddyWaters.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    bottom("sand");

    sea.catchFish("cod", 3.5D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("cod")).isZero();
  }

  @Test
  void aStoneBottomKeepsTheFish() {
    MuddyWaters ability = sea.ability(AbilitySlot.SECOND, 3, MuddyWaters.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    bottom("stone");

    sea.catchFish("cod", 3.5D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("cod")).isEqualTo(1);
  }

  @Test
  void seagrassOverSandStillReadsTheSandBottom() {
    MuddyWaters ability = sea.ability(AbilitySlot.SECOND, 1, MuddyWaters.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y, 0), FakeBlockState.of("water"));
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y - 1, 0), FakeBlockState.of("seagrass"));
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y - 2, 0), FakeBlockState.of("sand"));

    sea.catchFish("cod", 3.5D, SignatureBench.Y, 0.5D);

    assertThat(sea.dropped("cod")).isZero();
  }

  private void bottom(String type) {
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y, 0), FakeBlockState.of("water"));
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y - 1, 0), FakeBlockState.of("water"));
    sea.bench.world.set(new BlockPos(3, SignatureBench.Y - 2, 0), FakeBlockState.of(type));
  }
}
