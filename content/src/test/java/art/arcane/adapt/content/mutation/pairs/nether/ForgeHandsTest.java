package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class ForgeHandsTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillPickaxes.class, "pickaxe");
    nether.bench.world.environment(Environment.NORMAL, 0L);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void theNetherItselfIsHotEnoughToRefineOre() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);
    nether.bench.world.environment(Environment.NETHER, 0L);
    assertThat(NetherBench.dropped(nether.drop("iron_ore", "raw_iron"))).containsExactly(Id.minecraft("iron_ingot"));
    assertThat(nether.bench.player.fireTicks()).isNotPositive();
  }

  @Test
  void rawOreComesOutSmeltedWhileYouBurn() {
    ForgeHands ability = nether.learn(AbilitySlot.FIRST, 1, ForgeHands.class);
    ability.getConfig().smeltedByLevel = new double[]{1D, 1D, 1D};
    nether.bench.player.setFireTicks(100);

    assertThat(NetherBench.dropped(nether.drop("iron_ore", "raw_iron"))).containsExactly(Id.minecraft("iron_ingot"));
  }

  @Test
  void ancientDebrisBecomesScrapOnlyAtTheTopLevel() {
    nether.learn(AbilitySlot.FIRST, 1, ForgeHands.class);
    nether.bench.player.setFireTicks(100);
    assertThat(NetherBench.dropped(nether.drop("ancient_debris", "ancient_debris")))
        .containsExactly(Id.minecraft("ancient_debris"));

    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);
    assertThat(NetherBench.dropped(nether.drop("ancient_debris", "ancient_debris")))
        .containsExactly(Id.minecraft("netherite_scrap"));
  }

  @Test
  void oreBesideLavaComesOutSmelted() {
    ForgeHands ability = nether.learn(AbilitySlot.FIRST, 1, ForgeHands.class);
    ability.getConfig().smeltedByLevel = new double[]{1D, 1D, 1D};
    beside("lava", 4, 0);

    assertThat(NetherBench.dropped(nether.drop("iron_ore", "raw_iron"))).containsExactly(Id.minecraft("iron_ingot"));
  }

  @Test
  void oreBelowAMagmaBlockComesOutSmelted() {
    ForgeHands ability = nether.learn(AbilitySlot.FIRST, 1, ForgeHands.class);
    ability.getConfig().smeltedByLevel = new double[]{1D, 1D, 1D};
    nether.bench.world.set(new BlockPos(2, SignatureBench.Y + 2, 1), FakeBlockState.of("magma_block"));

    assertThat(NetherBench.dropped(nether.drop("copper_ore", "raw_copper"))).containsExactly(Id.minecraft("copper_ingot"));
  }

  @Test
  void debrisBesideLavaBecomesScrapAtTheTopLevel() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);
    beside("lava", 2, -2);

    assertThat(NetherBench.dropped(nether.drop("ancient_debris", "ancient_debris")))
        .containsExactly(Id.minecraft("netherite_scrap"));
  }

  @Test
  void awayFromHeatTheOreStaysRaw() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);
    beside("lava", 5, 0);

    assertThat(NetherBench.dropped(nether.drop("gold_ore", "raw_gold"))).containsExactly(Id.minecraft("raw_gold"));
  }

  @Test
  void aPlacedOreStaysRaw() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);
    beside("lava", 3, 0);
    PlacedBlocks placed = PlacedBlocks.install();
    BlockDropItemEvent drop;
    try {
      XpProvenance.recordPlacement(nether.bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 0)), null);
      drop = nether.drop("iron_ore", "raw_iron");
    } finally {
      placed.uninstall();
    }

    assertThat(NetherBench.dropped(drop)).containsExactly(Id.minecraft("raw_iron"));
  }

  @Test
  void netherrackBesideLavaStaysNetherrack() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);
    beside("lava", 3, 0);

    assertThat(NetherBench.dropped(nether.drop("netherrack", "netherrack"))).containsExactly(Id.minecraft("netherrack"));
  }

  @Test
  void withoutFireTheOreStaysRaw() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);

    assertThat(NetherBench.dropped(nether.drop("gold_ore", "raw_gold"))).containsExactly(Id.minecraft("raw_gold"));
  }

  private void beside(String type, int x, int z) {
    nether.bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of(type));
  }
}
