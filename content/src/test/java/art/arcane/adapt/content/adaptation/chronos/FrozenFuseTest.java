package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeMob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FrozenFuseTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void setUp() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
  }

  @AfterEach
  void tearDown() {
    bench.close();
  }

  /** A field freezes what is inside again every few ticks, long before the last hold runs out. */
  @Test
  void overlappingHoldsNeitherBurnNorUnwindTheFuse() {
    BurningCreeper creeper = BurningCreeper.at(bench.world, 0.5D, SignatureBench.Y, 3.5D, 14);

    for (int pulse = 0; pulse < 24; pulse++) {
      FrozenFuse.hold(creeper.mob(), 20);
      creeper.burn(() -> bench.advance(1), 5);
    }

    assertThat(creeper.mob().swell()).isEqualTo(14);
  }

  @Test
  void theFuseBurnsOnTheTickTheHoldRunsOut() {
    BurningCreeper creeper = BurningCreeper.at(bench.world, 0.5D, SignatureBench.Y, 3.5D, 14);

    FrozenFuse.hold(creeper.mob(), 20);
    creeper.burn(() -> bench.advance(1), 19);
    assertThat(creeper.mob().swell()).isEqualTo(14);
    creeper.burn(() -> bench.advance(1), 10);

    assertThat(creeper.mob().swell()).isEqualTo(24);
  }

  @Test
  void otherMobsKeepTheirAttackTimers() {
    FakeMob zombie = FakeMob.at(bench.world, Id.minecraft("zombie"), 0.5D, SignatureBench.Y, 3.5D);

    FrozenFuse.hold(zombie, 20);
    bench.advance(20);

    assertThat(zombie.attackDelay()).isZero();
  }
}
