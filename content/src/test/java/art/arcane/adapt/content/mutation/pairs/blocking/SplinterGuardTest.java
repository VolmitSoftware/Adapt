package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Blocking leading Pickaxe, third ability: Splinter Guard throws stone shards back from a blocked hit. */
class SplinterGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "pickaxe", SkillPickaxes.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aHitBlockedOnStoneThrowsShardsOnceEveryFiveSeconds() {
    shield.ability(AbilitySlot.THIRD, 1, SplinterGuard.class);
    floor("stone");
    FakeLiving attacker = shield.zombie(0.5D, 2D);

    shield.blocked(attacker, 4D);
    shield.blocked(attacker, 4D);

    assertThat(attacker.damageTaken()).isCloseTo(2D, within(0.001D));
  }

  @Test
  void theTopLevelThrowsHarder() {
    shield.ability(AbilitySlot.THIRD, 3, SplinterGuard.class);
    floor("deepslate");
    FakeLiving attacker = shield.zombie(0.5D, 2D);

    shield.blocked(attacker, 4D);

    assertThat(attacker.damageTaken()).isCloseTo(4D, within(0.001D));
  }

  @Test
  void dirtUnderfootOrAnUnblockedHitThrowsNothing() {
    shield.ability(AbilitySlot.THIRD, 3, SplinterGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2D);
    floor("dirt");
    shield.blocked(attacker, 4D);

    floor("stone");
    shield.bench.player.setBlocking(false);
    shield.struck(attacker, 4D);

    assertThat(attacker.damageTaken()).isZero();
  }

  private void floor(String block) {
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(block));
  }
}
