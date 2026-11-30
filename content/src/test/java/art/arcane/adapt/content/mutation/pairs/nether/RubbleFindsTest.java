package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RubbleFindsTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillDiscovery.class, "discovery");
    NetherBench.disable(Id.adapt("nether/netherrack_mason"));
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void breakingNetherStoneCanTurnUpAFind() {
    RubbleFinds ability = nether.learn(AbilitySlot.SECOND, 1, RubbleFinds.class);
    ability.getConfig().blocksPerFindByLevel = new double[]{1D, 1D, 1D};
    ability.getConfig().rareChance = 0D;

    nether.bench.breakBlock(nether.stone("blackstone"));

    assertThat(nether.bench.world.items()).hasSize(1);
    assertThat(nether.bench.world.items().getFirst().item().type()).isIn(Id.minecraft("gold_nugget"), Id.minecraft("quartz"));
  }

  @Test
  void eachLevelUsesItsOwnOdds() {
    RubbleFinds ability = nether.learn(AbilitySlot.SECOND, 3, RubbleFinds.class);
    ability.getConfig().blocksPerFindByLevel = new double[]{1D, 1D, 1.0E12D};

    nether.bench.breakBlock(nether.stone("netherrack"));

    assertThat(nether.bench.world.items()).isEmpty();
  }

  @Test
  void aPlayerWithoutItFindsNothing() {
    nether.mutateOnly();

    nether.bench.breakBlock(nether.stone("netherrack"));

    assertThat(nether.bench.world.items()).isEmpty();
  }
}
