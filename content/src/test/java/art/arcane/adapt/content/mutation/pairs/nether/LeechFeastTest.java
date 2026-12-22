package art.arcane.adapt.content.mutation.pairs.nether;


import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

  @Test
  void aFullStomachStillSearsNearbyHostilesAndSpareLivestockAreSafe() {
    LeechFeast ability = nether.learn(AbilitySlot.THIRD, 3, LeechFeast.class);
    ability.getConfig().leechChance = 1D;
    nether.bench.player.setFoodLevel(20);
    FakeLiving close = nether.zombie(2D, 0.5D);
    FakeLiving distant = nether.zombie(12D, 0.5D);
    FakeLiving cow = nether.mob("cow", 1D, 0.5D);

    nether.burn(1D);

    assertThat(close.health()).isLessThan(close.maxHealth());
    assertThat(distant.health()).isEqualTo(distant.maxHealth());
    assertThat(cow.health()).isEqualTo(cow.maxHealth());
    assertThat(nether.bench.player.foodLevel()).isEqualTo(20);
  }
}
