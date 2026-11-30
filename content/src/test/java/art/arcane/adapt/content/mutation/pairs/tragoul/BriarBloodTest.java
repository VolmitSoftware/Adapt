package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Herbalism, third ability: Briar Blood raises Thorns while you stand in crops. */
class BriarBloodTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    hits.close();
  }


  @Test
  void inWheatThornsHitsHalfAgainAsHard() {
    hits.learn(AbilitySlot.THIRD, 1);
    hits.tide(1);
    stand("wheat");
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + 1.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelInABerryBushAddsOneAndAHalfThorns() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    stand("sweet_berry_bush");
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + 4.5D, within(1.0E-9D));
  }

  @Test
  void onBareGroundThornsStaysAsItIs() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.tide(1);
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  private void stand(String crop) {
    hits.bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of(crop));
  }
}
