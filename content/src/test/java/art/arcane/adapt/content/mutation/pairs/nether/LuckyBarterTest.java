package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LuckyBarterTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aCreditedBarterAddsOneMoreOfAnItemItPaid() {
    LuckyBarter ability = nether.learn(AbilitySlot.SECOND, 1, LuckyBarter.class);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    assertThat(NetherBench.types(nether.barter("quartz").outcome()))
        .containsExactly(Id.minecraft("quartz"), Id.minecraft("quartz"));
    assertThat(nether.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void eachLevelRollsItsOwnChance() {
    LuckyBarter ability = nether.learn(AbilitySlot.SECOND, 1, LuckyBarter.class);
    ability.getConfig().chanceByLevel = new double[]{0D, 0D, 1D};
    assertThat(nether.barter("quartz").outcome()).hasSize(1);

    nether.learn(AbilitySlot.SECOND, 3, LuckyBarter.class);
    assertThat(nether.barter("quartz").outcome()).hasSize(2);
  }

  @Test
  void aPlayerWithoutItGetsThePlainBarter() {
    nether.mutateOnly();

    assertThat(nether.barter("quartz").outcome()).hasSize(1);
  }
}
