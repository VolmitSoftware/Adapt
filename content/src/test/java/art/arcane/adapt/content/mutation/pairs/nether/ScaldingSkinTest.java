package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ScaldingSkinTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillSeaborne.class, "seaborne");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aWetHitDealsMagmaSkinsBonusAndScalds() {
    nether.learn(AbilitySlot.SECOND, 3, ScaldingSkin.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.setInWater(true);

    double damage = nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage();

    assertThat(damage).isGreaterThan(4D);
    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(60);
  }

  @Test
  void theFirstLevelScaldsBriefly() {
    nether.learn(AbilitySlot.SECOND, 1, ScaldingSkin.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.player.setInWater(true);

    nether.bench.kit.hit(nether.bench.player, zombie, 4D, false);

    assertThat(zombie.fireTicks()).isBetween(1, 20);
  }

  @Test
  void aDryHitIsPlain() {
    nether.learn(AbilitySlot.SECOND, 3, ScaldingSkin.class);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    assertThat(nether.bench.kit.hit(nether.bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
    assertThat(zombie.fireTicks()).isZero();
  }
}
