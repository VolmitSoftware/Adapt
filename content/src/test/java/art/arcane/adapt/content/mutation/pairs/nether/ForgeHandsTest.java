package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ForgeHandsTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    nether.close();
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
  void withoutFireTheOreStaysRaw() {
    nether.learn(AbilitySlot.FIRST, 3, ForgeHands.class);

    assertThat(NetherBench.dropped(nether.drop("gold_ore", "raw_gold"))).containsExactly(Id.minecraft("raw_gold"));
  }
}
