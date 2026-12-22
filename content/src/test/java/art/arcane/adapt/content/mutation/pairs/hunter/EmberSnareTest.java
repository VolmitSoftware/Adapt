package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.world.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Nether, third ability: Ember Snare sets snared mobs alight in the Nether. */
class EmberSnareTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aNetherCatchBurnsForFourSeconds() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.world.environment(Environment.NETHER, 0L);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.snared(zombie);
    hunter.bench.advance(1);

    assertThat(zombie.fireTicks()).isEqualTo(80);
  }

  @Test
  void theTopLevelBurnsForNine() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.world.environment(Environment.NETHER, 0L);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.snared(zombie);
    hunter.bench.advance(1);

    assertThat(zombie.fireTicks()).isEqualTo(180);
  }

  @Test
  void anOverworldCatchBurnsToo() {
    hunter.learn(AbilitySlot.THIRD, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.snared(zombie);
    hunter.bench.advance(1);

    assertThat(zombie.fireTicks()).isEqualTo(80);
  }
}
