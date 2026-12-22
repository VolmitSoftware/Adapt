package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Herbalism, third ability: Snaring Finish webs a finished mob on grass. */
class SnaringFinishTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillHerbalism.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SnaringFinish learn(int level) {
    bench.ability("unarmed", "herbalism", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "herbalism", AbilitySlot.THIRD, SnaringFinish.class);
  }

  private BlockRef feet() {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of("grass_block"));
    return bench.world.blockAt(0, SignatureBench.Y, 2);
  }

  @Test
  void aFinisherOnGrassWebsTheMobForASecondAtTheFirstLevel() {
    learn(1);
    BlockRef feet = feet();

    moves.finish(zombie, 1);

    assertThat(feet.type()).isEqualTo(Id.minecraft("cobweb"));
    bench.advance(20);
    assertThat(feet.isAir()).isTrue();
  }

  @Test
  void theTopLevelHoldsItForTwoSeconds() {
    learn(3);
    BlockRef feet = feet();

    moves.finish(zombie, 1);
    bench.advance(30);

    assertThat(feet.type()).isEqualTo(Id.minecraft("cobweb"));
  }

  @Test
  void aMobOnStoneIsNotWebbed() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of("stone"));

    moves.finish(zombie, 1);

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 2).isAir()).isTrue();
  }

  @Test
  void cuttingTheSnareDropsNothing() {
    learn(1);
    BlockRef feet = feet();
    moves.finish(zombie, 1);
    assertThat(feet.type()).isEqualTo(Id.minecraft("cobweb"));

    BlockBreakEvent cut = bench.breakBlock(feet);

    assertThat(cut.dropItems()).isFalse();
    assertThat(cut.experience()).isZero();
  }

  @Test
  void theSnareSproutsOnceWhenPlacedAndLetsGoOnceWhenItExpires() {
    learn(1);
    BlockRef feet = feet();
    try (UnarmedCueSpy spy = new UnarmedCueSpy()) {
      moves.finish(zombie, 1);

      assertThat(spy.named("snare_sprout")).singleElement()
          .satisfies((UnarmedCueSpy.Sent sprout) -> assertThat(sprout.at().position()).isEqualTo(feet.center().position()));
      assertThat(spy.sent("snare_release")).isFalse();

      bench.advance(20);

      assertThat(bench.player.heardSounds()).filteredOn(Sounds.BLOCK_GRASS_BREAK::equals).hasSize(1);
    }
  }
}
