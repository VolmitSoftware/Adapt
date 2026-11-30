package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Pickaxes leading Nether, first ability: Molten Bore bores nether stone and cools the lava it opens. */
class MoltenBoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    bench.player.setSneaking(true);
    bench.world.set(0, 60, 1, "netherrack").set(0, 61, 1, "netherrack");
    bench.world.set(new BlockPos(0, 62, 1), FakeBlockState.of("lava").with("level", "0"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void netherrackIsBoredAndTheOpenedLavaCoolsFromTheSecondLevel() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 2);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(bench.world.blockAt(0, 61, 1).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 62, 1).type()).isEqualTo(Id.minecraft("obsidian"));
  }

  @Test
  void theFirstLevelBoresButLeavesTheLava() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(bench.world.blockAt(0, 61, 1).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 62, 1).type()).isEqualTo(Id.minecraft("lava"));
  }

  @Test
  void withoutTheAbilityNetherrackIsNotBored() {
    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(bench.world.blockAt(0, 61, 1).type()).isEqualTo(Id.minecraft("netherrack"));
  }
}
