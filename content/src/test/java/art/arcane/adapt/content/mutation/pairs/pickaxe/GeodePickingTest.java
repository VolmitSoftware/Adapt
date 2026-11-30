package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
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

/** Pickaxes leading Herbalism, first ability: Geode Picking replants cave plants mined with a pickaxe. */
class GeodePickingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillHerbalism.class));
    bench.kit.mutate("pickaxe", "herbalism");
    PickaxeKit.pickaxe(bench);
    bench.world.set(new BlockPos(2, 60, 2), FakeBlockState.of("amethyst_cluster").with("facing", "up"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMinedClusterRegrowsAsASmallBudFacingTheSameWay() {
    bench.kit.learn("pickaxe", "herbalism", AbilitySlot.FIRST, 3);

    PickaxeKit.mine(bench, bench.world.blockAt(2, 60, 2));

    assertThat(bench.world.blockAt(2, 60, 2).type()).isEqualTo(Id.minecraft("small_amethyst_bud"));
    assertThat(bench.world.blockAt(2, 60, 2).state().property("facing")).isEqualTo("up");
  }

  @Test
  void withoutTheAbilityTheSpotStaysEmpty() {
    PickaxeKit.mine(bench, bench.world.blockAt(2, 60, 2));

    assertThat(bench.world.blockAt(2, 60, 2).isAir()).isTrue();
  }
}
