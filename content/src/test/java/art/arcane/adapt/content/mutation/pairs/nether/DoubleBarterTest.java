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

class DoubleBarterTest {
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
  void aCreditedBarterPaysEveryItemTwice() {
    DoubleBarter ability = nether.learn(AbilitySlot.SECOND, 1, DoubleBarter.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    assertThat(NetherBench.types(nether.barter("quartz", "string").outcome())).containsExactly(Id.minecraft("quartz"),
        Id.minecraft("string"), Id.minecraft("quartz"), Id.minecraft("string"));
  }

  @Test
  void eachLevelRollsItsOwnChance() {
    DoubleBarter ability = nether.learn(AbilitySlot.SECOND, 2, DoubleBarter.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 0D, 0D};

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }

  @Test
  void aPlayerWithoutItGetsThePlainBarter() {
    nether.mutateOnly();

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }
}
