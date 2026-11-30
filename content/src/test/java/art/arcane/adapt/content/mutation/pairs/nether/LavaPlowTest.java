package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LavaPlowTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aRaisedShieldOnLavaPushesABurningWave() {
    nether.learn(AbilitySlot.FIRST, 1, LavaPlow.class);
    nether.lavaUnderfoot();
    nether.bench.player.setBlocking(true);
    FakeLiving zombie = nether.zombie(0.5D, 2D);

    nether.step(nether.bench.player);
    nether.bench.advance(1);

    assertThat(zombie.fireTicks()).isPositive();
    assertThat(zombie.velocity().z()).isPositive();
  }

  @Test
  void theFirstLevelWaveIsShort() {
    nether.learn(AbilitySlot.FIRST, 1, LavaPlow.class);
    nether.lavaUnderfoot();
    nether.bench.player.setBlocking(true);
    FakeLiving zombie = nether.zombie(0.5D, 4D);

    nether.step(nether.bench.player);
    nether.bench.advance(1);

    assertThat(zombie.fireTicks()).isZero();
  }

  @Test
  void aLoweredShieldPushesNothing() {
    nether.learn(AbilitySlot.FIRST, 3, LavaPlow.class);
    nether.lavaUnderfoot();
    FakeLiving zombie = nether.zombie(0.5D, 2D);

    nether.step(nether.bench.player);
    nether.bench.advance(1);

    assertThat(zombie.fireTicks()).isZero();
  }
}
