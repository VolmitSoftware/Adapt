package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LeechFeastTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aLeechMomentFeedsYouHippoStyle() {
    LeechFeast ability = nether.learn(AbilitySlot.THIRD, 3, LeechFeast.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.setFoodLevel(10);

    nether.burn(1D);

    assertThat(nether.bench.player.foodLevel()).isGreaterThanOrEqualTo(12);
  }

  @Test
  void theFirstLevelGivesHalf() {
    LeechFeast ability = nether.learn(AbilitySlot.THIRD, 1, LeechFeast.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.setFoodLevel(10);

    nether.burn(1D);

    assertThat(nether.bench.player.foodLevel()).isEqualTo(11);
  }

  @Test
  void aMissedRollFeedsNothing() {
    LeechFeast ability = nether.learn(AbilitySlot.THIRD, 3, LeechFeast.class);
    ability.getConfig().leechChance = 0D;
    nether.bench.player.setFoodLevel(10);

    nether.burn(1D);

    assertThat(nether.bench.player.foodLevel()).isEqualTo(10);
  }
}
