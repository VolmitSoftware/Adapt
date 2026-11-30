package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.DamageCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Seaborne, second ability: Shark Burst throws you forward when hit while swimming. */
class SharkBurstTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "seaborne", SkillSeaborne.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitInWaterThrowsYouForwardAtOneAndAHalfTimesSwimSpeed() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.player.setInWater(true);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.velocity().length()).isCloseTo(0.6D, within(1.0E-6D));
  }

  @Test
  void theTopLevelBurstsAtTwoAndAHalf() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.player.setInWater(true);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.velocity().length()).isCloseTo(1D, within(1.0E-6D));
  }

  @Test
  void aHitOnLandThrowsNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.bench.player.velocity().lengthSquared()).isZero();
  }
}
