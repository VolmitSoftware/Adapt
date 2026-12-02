package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BrickfiredQuarryTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillArchitect.class, "architect");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void netherStoneDropsDressed() {
    BrickfiredQuarry ability = nether.learn(AbilitySlot.FIRST, 3, BrickfiredQuarry.class);

    assertThat(NetherBench.dropped(nether.drop("netherrack", "netherrack"))).containsExactly(Id.minecraft("nether_bricks"));
    assertThat(NetherBench.dropped(nether.drop("blackstone", "blackstone")))
        .containsExactly(Id.minecraft("polished_blackstone_bricks"));
    assertThat(ability.getConfig().chanceByLevel[2]).isEqualTo(1D);
  }

  @Test
  void eachLevelRollsItsOwnShare() {
    BrickfiredQuarry ability = nether.learn(AbilitySlot.FIRST, 1, BrickfiredQuarry.class);
    ability.getConfig().chanceByLevel = new double[]{0D, 1D, 1D};

    assertThat(NetherBench.dropped(nether.drop("basalt", "basalt"))).containsExactly(Id.minecraft("basalt"));
  }

  @Test
  void netherStoneDropsDressedOutsideTheNether() {
    nether.learn(AbilitySlot.FIRST, 3, BrickfiredQuarry.class);
    nether.bench.world.environment(Environment.NORMAL, 1L);

    assertThat(NetherBench.dropped(nether.drop("netherrack", "netherrack"))).containsExactly(Id.minecraft("nether_bricks"));
  }
}
