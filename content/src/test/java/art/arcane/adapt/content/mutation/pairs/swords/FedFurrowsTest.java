package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Herbalism, third ability: Fed Furrows grows the crops around a sword kill on grass. */
class FedFurrowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillHerbalism.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void oneWildKillAwayFromCropsFundsOneFieldPulse() {
    learn(2);
    ground("stone");
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    wheat(1, 1);
    bench.player.setSneaking(true);
    BlockRef crop = bench.world.blockAt(1, SignatureBench.Y, 1);
    for (int i = 0; i < 2; i++) {
      bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
          bench.player.inventory().mainHand(), crop, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
      assertThat(crop.state().age()).isEqualTo(2);
    }
  }

  @Test
  void aKillOnGrassGrowsTheCropsAroundTheBody() {
    learn(1);
    ground("grass_block");
    BlockPos crop = wheat(4, 0);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(age(crop)).isEqualTo(1);
  }

  @Test
  void theRadiusGrowsWithLevel() {
    learn(1);
    ground("grass_block");
    BlockPos edge = wheat(7, 0);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    assertThat(age(edge)).isZero();

    bench.kit.learn("swords", "herbalism", AbilitySlot.THIRD, 3);
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    assertThat(age(edge)).isEqualTo(1);
  }

  @Test
  void aKillOnStoneGrowsNothing() {
    learn(3);
    ground("stone");
    BlockPos crop = wheat(3, 0);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(age(crop)).isZero();
  }

  private void learn(int level) {
    bench.ability("swords", "herbalism", AbilitySlot.THIRD, level);
    assertThat(bench.handler("swords", "herbalism", AbilitySlot.THIRD, FedFurrows.class)).isNotNull();
  }

  private void ground(String type) {
    bench.world.set(new BlockPos(2, SignatureBench.Y - 1, 0), FakeBlockState.of(type));
  }

  private BlockPos wheat(int x, int z) {
    BlockPos pos = new BlockPos(x, SignatureBench.Y, z);
    bench.world.set(pos, new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));
    return pos;
  }

  private int age(BlockPos pos) {
    return bench.world.blockAt(pos.x(), pos.y(), pos.z()).state().age();
  }
}
