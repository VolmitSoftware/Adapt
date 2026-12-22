package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Herbalism, first ability: Fertile Death grows the crops around a corpse. */
class FertileDeathTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void oneWildKillAwayFromCropsFundsOneFieldPulse() {
    bench.ability("tragoul", "herbalism", AbilitySlot.FIRST, 2);
    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 5.5D, Y, 2.5D));
    wheat(1, Y, 1);
    bench.player.setSneaking(true);
    BlockRef crop = bench.world.blockAt(1, SignatureBench.Y, 1);
    for (int i = 0; i < 2; i++) {
      bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
          bench.player.inventory().mainHand(), crop, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
      assertThat(crop.state().age()).isEqualTo(2);
    }
  }

  @Test
  void aKillGrowsNearbyCropsOneStageAtTheFirstLevel() {
    bench.ability("tragoul", "herbalism", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "herbalism", AbilitySlot.FIRST, FertileDeath.class)).isNotNull();
    wheat(7, Y, 2);
    wheat(12, Y, 2);
    grass(5, Y - 1, 2);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 5.5D, Y, 2.5D));

    assertThat(bench.world.blockAt(7, Y, 2).state().age()).isEqualTo(1);
    assertThat(bench.world.blockAt(12, Y, 2).state().age()).isZero();
    assertThat(bench.world.blockAt(5, Y - 1, 2).type()).isEqualTo(Id.minecraft("grass_block"));
  }

  @Test
  void theTopLevelGrowsThreeStagesFurtherOutAndLeavesPodzol() {
    bench.ability("tragoul", "herbalism", AbilitySlot.FIRST, 3);
    wheat(11, Y, 2);
    grass(5, Y - 1, 2);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 5.5D, Y, 2.5D));

    assertThat(bench.world.blockAt(11, Y, 2).state().age()).isEqualTo(3);
    assertThat(bench.world.blockAt(5, Y - 1, 2).type()).isEqualTo(Id.minecraft("podzol"));
    assertThat(bench.world.blockAt(5, Y, 2).type()).isEqualTo(Id.minecraft("brown_mushroom"));
  }

  @Test
  void aPlayerWithoutItGrowsNothing() {
    bench.kit.mutate("tragoul", "herbalism");
    wheat(7, Y, 2);

    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 5.5D, Y, 2.5D));

    assertThat(bench.world.blockAt(7, Y, 2).state().age()).isZero();
  }

  private void wheat(int x, int y, int z) {
    bench.world.set(new BlockPos(x, y, z), new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));
  }

  private void grass(int x, int y, int z) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("grass_block"));
  }
}
