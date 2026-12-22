package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class BrickMasonTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillCrafting.class, "crafting");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void sneakingLetsTheBuilderKeepRawStone() {
    nether.learn(AbilitySlot.FIRST, 3, BrickMason.class);
    nether.bench.player.setSneaking(true);
    assertThat(NetherBench.dropped(nether.drop("blackstone", "blackstone"))).containsExactly(Id.minecraft("blackstone"));
  }

  @Test
  void netherrackDropsAsNetherBricksAtTheFirstLevel() {
    nether.learn(AbilitySlot.FIRST, 1, BrickMason.class);

    assertThat(NetherBench.dropped(nether.drop("netherrack", "netherrack"))).containsExactly(Id.minecraft("nether_brick"));
    assertThat(NetherBench.dropped(nether.drop("basalt", "basalt"))).containsExactly(Id.minecraft("basalt"));
  }

  @Test
  void higherLevelsWorkBasaltAndBlackstone() {
    nether.learn(AbilitySlot.FIRST, 3, BrickMason.class);

    assertThat(NetherBench.dropped(nether.drop("basalt", "basalt"))).containsExactly(Id.minecraft("polished_basalt"));
    assertThat(NetherBench.dropped(nether.drop("blackstone", "blackstone")))
        .containsExactly(Id.minecraft("polished_blackstone"));
  }

  @Test
  void otherBlocksKeepTheirDrops() {
    nether.learn(AbilitySlot.FIRST, 3, BrickMason.class);

    assertThat(NetherBench.dropped(nether.drop("stone", "cobblestone"))).containsExactly(Id.minecraft("cobblestone"));
  }
}
