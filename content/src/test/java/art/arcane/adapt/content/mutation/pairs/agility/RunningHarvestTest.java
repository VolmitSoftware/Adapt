package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Herbalism, first ability: Running Harvest reaps ripe crops on a sprint. */
class RunningHarvestTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingThroughRipeWheatReapsAndReplantsIt() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.world.drops(Id.minecraft("wheat"), List.of(FakeItem.of("wheat"), FakeItem.of("wheat_seeds")));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("wheat").with("age", "7"));

    sprintInto();

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).state().age()).isZero();
    assertThat(bench.count(Id.minecraft("wheat"))).isOne();
    assertThat(bench.count(Id.minecraft("wheat_seeds"))).isZero();
  }

  @Test
  void replantedCarrotStaysInTheField() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.world.drops(Id.minecraft("carrots"), List.of(new FakeItem(Id.minecraft("carrot"), 4)));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("carrots").with("age", "7"));

    sprintInto();

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).state().age()).isZero();
    assertThat(bench.count(Id.minecraft("carrot"))).isEqualTo(3);
  }

  @Test
  void runningPastAnOldVineDoesNotHarvestOrResetIt() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("twisting_vines").with("age", "7"));

    sprintInto();

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).state().age()).isEqualTo(7);
    assertThat(bench.count(Id.minecraft("twisting_vines"))).isZero();
  }

  @Test
  void sprintingWithoutAHoeLeavesTheCrop() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("wheat").with("age", "7"));

    sprintInto();

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 1).state().age()).isEqualTo(7);
  }

  private void sprintInto() {
    bench.player.setSprinting(true);
    Loc from = bench.player.location();
    Loc to = from.add(0D, 0D, 1D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void learn(int level) {
    bench.ability("agility", "herbalism", AbilitySlot.FIRST, level);
  }
}
