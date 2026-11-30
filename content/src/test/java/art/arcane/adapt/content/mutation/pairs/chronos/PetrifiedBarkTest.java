package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Axes, third ability: Petrified Bark hardens bark on a save. */
class PetrifiedBarkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveGivesTwoBarkStacksOfAbsorptionAtTheFirstLevel() {
    bench.ability("chronos", "axes", AbilitySlot.THIRD, 1);
    GuardBench.learnGuard(bench);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.absorption()).isEqualTo(8D);
  }

  @Test
  void theTopLevelGivesFourStacks() {
    bench.ability("chronos", "axes", AbilitySlot.THIRD, 3);
    GuardBench.learnGuard(bench);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.absorption()).isEqualTo(16D);
  }

  @Test
  void aHitThatIsNotSavedGivesNoBark() {
    bench.ability("chronos", "axes", AbilitySlot.THIRD, 3);

    GuardBench.lethalHit(bench, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D));

    assertThat(bench.player.absorption()).isZero();
  }
}
