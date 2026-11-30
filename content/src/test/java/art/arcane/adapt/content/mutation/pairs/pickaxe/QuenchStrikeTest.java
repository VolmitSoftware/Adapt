package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Seaborne, third ability: Quench Strike seals lava a wet miner opens. */
class QuenchStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillSeaborne.class));
    bench.kit.mutate("pickaxe", "seaborne");
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 60, 3, "stone");
    bench.world.set(new BlockPos(1, 60, 3), FakeBlockState.of("lava").with("level", "0"));
    bench.world.set(new BlockPos(-1, 60, 3), FakeBlockState.of("lava").with("level", "3"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWetMinerQuenchesTheSourceToObsidianAndTheFlowToCobblestone() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 2);
    bench.player.setInWater(true);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("obsidian"));
    assertThat(bench.world.blockAt(-1, 60, 3).type()).isEqualTo(Id.minecraft("cobblestone"));
  }

  @Test
  void aDryMinerLeavesTheLava() {
    bench.kit.learn("pickaxe", "seaborne", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(1, 60, 3).type()).isEqualTo(Id.minecraft("lava"));
  }
}
