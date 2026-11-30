package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AshTreasureTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillExcavation.class, "excavation");
    NetherBench.disable(Id.adapt("nether/netherrack_mason"));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void breakingNetherStoneCanTurnUpATreasure() {
    AshTreasure ability = nether.learn(AbilitySlot.SECOND, 1, AshTreasure.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    ability.getConfig().debrisChance = 1D;

    nether.bench.breakBlock(nether.stone("netherrack"));

    assertThat(nether.bench.world.items()).hasSize(1);
    assertThat(nether.bench.world.items().getFirst().item().type()).isEqualTo(Id.minecraft("ancient_debris"));
  }

  @Test
  void eachLevelRollsItsOwnChance() {
    AshTreasure ability = nether.learn(AbilitySlot.SECOND, 2, AshTreasure.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 0D, 1D};

    nether.bench.breakBlock(nether.stone("basalt"));

    assertThat(nether.bench.world.items()).isEmpty();
  }

  @Test
  void otherStoneFindsNothing() {
    AshTreasure ability = nether.learn(AbilitySlot.SECOND, 3, AshTreasure.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    nether.bench.breakBlock(nether.stone("stone"));

    assertThat(nether.bench.world.items()).isEmpty();
  }
}
