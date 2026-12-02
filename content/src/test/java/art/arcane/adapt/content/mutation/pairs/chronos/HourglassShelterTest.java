package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Architect, second ability: Hourglass Shelter rings you with your last blocks on a save. */
class HourglassShelterTest {
  @TempDir
  Path data;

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
  void aSavePullsPlacedBlocksIntoARingThenPutsThemBack() {
    bench.ability("chronos", "architect", AbilitySlot.SECOND, 1);
    GuardBench.learnGuard(bench);
    BlockRef first = place(6, 0);
    BlockRef second = place(7, 0);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(first.isAir()).isTrue();
    assertThat(second.isAir()).isTrue();
    assertThat(bench.world.blockAt(2, SignatureBench.Y, 0).type().path()).isEqualTo("stone");
    bench.advance(61);
    assertThat(first.type().path()).isEqualTo("stone");
    assertThat(second.type().path()).isEqualTo("stone");
    assertThat(bench.world.blockAt(2, SignatureBench.Y, 0).isAir()).isTrue();
  }

  @Test
  void withoutASaveTheBlocksStay() {
    bench.ability("chronos", "architect", AbilitySlot.SECOND, 3);
    BlockRef first = place(6, 0);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(first.type().path()).isEqualTo("stone");
  }

  @Test
  void aBlockHoldingABlockEntityStaysWhereItIs() {
    bench.ability("chronos", "architect", AbilitySlot.SECOND, 1);
    GuardBench.learnGuard(bench);
    bench.world.blockEntity(new BlockPos(6, SignatureBench.Y, 0));
    BlockRef chest = place(6, 0);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(chest.type().path()).isEqualTo("stone");
    assertThat(chest.blockEntityData()).isNotNull();
  }

  @Test
  void aBlockThatGainedABlockEntityAfterPlacingStays() {
    bench.ability("chronos", "architect", AbilitySlot.SECOND, 1);
    GuardBench.learnGuard(bench);
    BlockRef chest = place(6, 0);
    bench.world.blockEntity(new BlockPos(6, SignatureBench.Y, 0));

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(chest.type().path()).isEqualTo("stone");
  }

  private BlockRef place(int x, int z) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("stone"));
    BlockRef block = bench.world.blockAt(x, SignatureBench.Y, z);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), block,
        FakeItem.of("stone"), Hand.MAIN_HAND));
    return block;
  }
}
