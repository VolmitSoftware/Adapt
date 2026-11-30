package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PiglinApothecaryTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBrewing.class, "brewing");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aCreditedBarterAddsABrewingIngredient() {
    PiglinApothecary ability = nether.learn(AbilitySlot.THIRD, 1, PiglinApothecary.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    List<Id> paid = NetherBench.types(nether.barter("quartz").outcome());

    assertThat(paid).hasSize(2);
    assertThat(PiglinApothecary.INGREDIENTS).contains(paid.get(1));
  }

  @Test
  void eachLevelRollsItsOwnChance() {
    PiglinApothecary ability = nether.learn(AbilitySlot.THIRD, 3, PiglinApothecary.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 0D};

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }

  @Test
  void aPlayerWithoutItGetsThePlainBarter() {
    nether.mutateOnly();

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }
}
