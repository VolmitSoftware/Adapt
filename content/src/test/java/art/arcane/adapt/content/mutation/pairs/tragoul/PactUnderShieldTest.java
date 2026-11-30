package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Blocking, third ability: Pact Under Shield lets blocked hits set off Blood Pact. */
class PactUnderShieldTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;
  private double speed;
  private double jump;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillBlocking.class, "blocking");
    speed = hits.bench.player.attributeValue(Attributes.MOVEMENT_SPEED);
    jump = hits.bench.player.attributeValue(Attributes.JUMP_STRENGTH);
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  /** Blood Pact grants potion effects, or speed and jump through attributes. */
  private boolean buffed() {
    return !hits.bench.player.effects().isEmpty()
        || hits.bench.player.attributeValue(Attributes.MOVEMENT_SPEED) > speed
        || hits.bench.player.attributeValue(Attributes.JUMP_STRENGTH) > jump;
  }

  @Test
  void aHeavyBlockedHitGrantsBloodPactBuffs() {
    hits.learn(AbilitySlot.THIRD, 1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 8D, 8D);

    assertThat(buffed()).isTrue();
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theTopLevelCountsTheWholeBlockedHit() {
    hits.learn(AbilitySlot.THIRD, 3);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 5D, 5D);

    assertThat(buffed()).isTrue();
  }

  @Test
  void aLightBlockedHitCountsTooLittle() {
    hits.learn(AbilitySlot.THIRD, 1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 5D, 5D);

    assertThat(buffed()).isFalse();
    assertThat(hits.cued()).isFalse();
  }
}
